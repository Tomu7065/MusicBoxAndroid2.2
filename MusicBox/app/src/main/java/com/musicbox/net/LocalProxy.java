package com.musicbox.net;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.HashMap;
import java.util.Map;

/**
 * 本机回环 HTTP 代理。
 *
 * <p>Android 2.x 的 MediaPlayer 不能直接播放 https 地址，所以播放/下载时把真实地址
 * 注册到这个代理，交给 MediaPlayer 一个 http://127.0.0.1:port/p/token 的本地地址。
 * 代理内部再用 wolfSSL 去上游取数据，并原样转发 Range 请求与 206 响应，
 * 保证拖动进度条可用。</p>
 */
public final class LocalProxy {

    private static LocalProxy instance;

    private ServerSocket serverSocket;
    private int port;
    private final Map<String, String> targets = new HashMap<String, String>();
    private int counter;

    private LocalProxy() {
    }

    public static synchronized LocalProxy get() throws IOException {
        if (instance == null) {
            LocalProxy proxy = new LocalProxy();
            proxy.start();
            instance = proxy;
        }
        return instance;
    }

    /** 注册一个上游地址，返回可直接交给 MediaPlayer 的本地 http 地址。 */
    public synchronized String register(String url) {
        counter++;
        String token = Integer.toHexString(counter) + "-" + Integer.toHexString(url.hashCode());
        targets.put("/p/" + token, url);
        return "http://127.0.0.1:" + port + "/p/" + token;
    }

    private synchronized String lookup(String path) {
        return targets.get(path);
    }

    private void start() throws IOException {
        serverSocket = new ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"));
        port = serverSocket.getLocalPort();
        Thread thread = new Thread(new Runnable() {
            public void run() {
                acceptLoop();
            }
        }, "local-proxy");
        thread.setDaemon(true);
        thread.start();
    }

    private void acceptLoop() {
        while (true) {
            Socket socket = null;
            try {
                socket = serverSocket.accept();
                final Socket client = socket;
                Thread worker = new Thread(new Runnable() {
                    public void run() {
                        handle(client);
                    }
                }, "local-proxy-worker");
                worker.setDaemon(true);
                worker.start();
            } catch (Throwable t) {
                if (socket != null) {
                    try {
                        socket.close();
                    } catch (Throwable ignored) {
                    }
                }
                if (serverSocket == null || serverSocket.isClosed()) return;
            }
        }
    }

    private void handle(Socket client) {
        InputStream clientIn = null;
        OutputStream clientOut = null;
        RawHttp.Response upstream = null;
        try {
            client.setSoTimeout(60000);
            clientIn = new java.io.BufferedInputStream(client.getInputStream(), 4096);
            clientOut = client.getOutputStream();

            String requestLine = readLine(clientIn);
            if (requestLine == null) return;
            String[] parts = requestLine.split(" ");
            String method = parts.length > 0 ? parts[0] : "GET";
            String path = parts.length > 1 ? parts[1] : "/";

            Map<String, String> forwarded = new HashMap<String, String>();
            boolean rangeRequest = false;
            while (true) {
                String line = readLine(clientIn);
                if (line == null || line.length() == 0) break;
                int colon = line.indexOf(':');
                if (colon <= 0) continue;
                String key = line.substring(0, colon).trim();
                String value = line.substring(colon + 1).trim();
                if ("range".equalsIgnoreCase(key)) {
                    forwarded.put("Range", value);
                    rangeRequest = true;
                } else if ("user-agent".equalsIgnoreCase(key)) {
                    forwarded.put("User-Agent", value);
                }
            }

            String url = lookup(path);
            if (url == null) {
                writeSimple(clientOut, 404, "Not Found");
                return;
            }

            if ("HEAD".equalsIgnoreCase(method)) {
                upstream = RawHttp.open("HEAD", url, null, forwarded);
                writeHeaders(clientOut, upstream, 0, rangeRequest, true);
                return;
            }

            upstream = RawHttp.open("GET", url, null, forwarded);
            long length = upstream.contentLength;
            writeHeaders(clientOut, upstream, length, rangeRequest, false);

            byte[] buffer = new byte[16384];
            int n;
            while ((n = upstream.body.read(buffer)) > 0) {
                clientOut.write(buffer, 0, n);
            }
            clientOut.flush();
        } catch (Throwable ignored) {
            // MediaPlayer 会主动断开连接，这里静默处理
        } finally {
            if (upstream != null) upstream.close();
            try {
                if (clientOut != null) clientOut.close();
            } catch (Throwable ignored) {
            }
            try {
                if (clientIn != null) clientIn.close();
            } catch (Throwable ignored) {
            }
            try {
                client.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private void writeHeaders(OutputStream out, RawHttp.Response upstream, long length,
                              boolean rangeRequest, boolean headOnly) throws IOException {
        int code = upstream.code;
        if (code != 206) code = 200;
        StringBuilder sb = new StringBuilder();
        sb.append("HTTP/1.1 ").append(code).append(code == 206 ? " Partial Content" : " OK")
                .append("\r\n");

        String contentType = upstream.header("content-type");
        if (contentType == null || contentType.length() == 0) contentType = "audio/mpeg";
        sb.append("Content-Type: ").append(contentType).append("\r\n");

        String contentRange = upstream.header("content-range");
        if (code == 206 && contentRange != null) {
            sb.append("Content-Range: ").append(contentRange).append("\r\n");
        }
        sb.append("Accept-Ranges: bytes\r\n");
        if (length >= 0) {
            sb.append("Content-Length: ").append(length).append("\r\n");
        }
        sb.append("Connection: close\r\n\r\n");
        out.write(sb.toString().getBytes("ISO-8859-1"));
        out.flush();
    }

    private void writeSimple(OutputStream out, int code, String reason) throws IOException {
        String text = "HTTP/1.1 " + code + " " + reason + "\r\nContent-Length: 0\r\n"
                + "Connection: close\r\n\r\n";
        out.write(text.getBytes("ISO-8859-1"));
        out.flush();
    }

    private static String readLine(InputStream in) throws IOException {
        StringBuilder sb = new StringBuilder(64);
        int c;
        while ((c = in.read()) >= 0) {
            if (c == '\n') {
                int len = sb.length();
                if (len > 0 && sb.charAt(len - 1) == '\r') sb.setLength(len - 1);
                return sb.toString();
            }
            sb.append((char) c);
            if (sb.length() > 8192) break;
        }
        return sb.length() == 0 ? null : sb.toString();
    }
}
