package com.musicbox.net;

import com.musicbox.tls.TlsSocket;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 极简 HTTP/1.1 客户端。
 *
 * <p>Android 2.x 的 HttpURLConnection 无法完成 TLS 1.2 握手，所以这里自己拼装请求，
 * https 走 wolfSSL 原生通道（{@link TlsSocket}），http 走普通 Socket。
 * 支持 Content-Length / chunked / 读到 EOF 三种响应体，并自动跟随 3xx 跳转。</p>
 *
 * <p>所有方法都是阻塞调用，必须在子线程使用。</p>
 */
public final class RawHttp {

    private static final int CONNECT_TIMEOUT = 12000;
    private static final int READ_TIMEOUT = 30000;
    private static final int MAX_REDIRECT = 5;

    private RawHttp() {
    }

    /** 一次 HTTP 响应。body 需要调用方关闭。 */
    public static final class Response {
        public final int code;
        public final Map<String, String> headers;
        public final InputStream body;
        public final long contentLength;

        Response(int code, Map<String, String> headers, InputStream body, long contentLength) {
            this.code = code;
            this.headers = headers;
            this.body = body;
            this.contentLength = contentLength;
        }

        public String header(String name) {
            if (headers == null || name == null) return null;
            return headers.get(name.toLowerCase());
        }

        public void close() {
            try {
                body.close();
            } catch (Throwable ignored) {
            }
        }
    }

    public static Response open(String method, String url, String requestBody,
                                Map<String, String> headers) throws IOException {
        String current = url;
        String currentMethod = method;
        String currentBody = requestBody;
        for (int hop = 0; hop <= MAX_REDIRECT; hop++) {
            Response response = openOnce(currentMethod, current, currentBody, headers);
            int code = response.code;
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String location = response.header("location");
                response.close();
                if (location == null || location.length() == 0) return response;
                current = resolve(current, location);
                if (code == 303) {
                    currentMethod = "GET";
                    currentBody = null;
                }
                continue;
            }
            return response;
        }
        throw new IOException("重定向次数过多");
    }

    private static Response openOnce(String method, String url, String body,
                                     Map<String, String> headers) throws IOException {
        Parsed parsed = Parsed.of(url);
        Conn conn = connect(parsed);

        StringBuilder head = new StringBuilder();
        head.append(method).append(' ').append(parsed.path).append(" HTTP/1.1\r\n");
        head.append("Host: ").append(parsed.hostHeader()).append("\r\n");
        head.append("Connection: close\r\n");
        if (headers != null) {
            for (Map.Entry<String, String> e : headers.entrySet()) {
                if (e.getKey() == null || e.getValue() == null) continue;
                if ("host".equalsIgnoreCase(e.getKey())) continue;
                if ("connection".equalsIgnoreCase(e.getKey())) continue;
                if ("content-length".equalsIgnoreCase(e.getKey())) continue;
                head.append(e.getKey()).append(": ").append(e.getValue()).append("\r\n");
            }
        }
        byte[] bodyBytes = body == null ? null : body.getBytes("UTF-8");
        if (bodyBytes != null) {
            head.append("Content-Length: ").append(bodyBytes.length).append("\r\n");
        }
        head.append("\r\n");

        OutputStream out = conn.out();
        out.write(head.toString().getBytes("ISO-8859-1"));
        if (bodyBytes != null) out.write(bodyBytes);
        out.flush();

        InputStream in = new java.io.BufferedInputStream(conn.in(), 8192);
        String statusLine = readLine(in);
        if (statusLine == null) {
            conn.close();
            throw new IOException("服务器没有返回响应");
        }
        int code = parseStatus(statusLine);
        Map<String, String> responseHeaders = new HashMap<String, String>();
        while (true) {
            String line = readLine(in);
            if (line == null) break;
            if (line.length() == 0) break;
            int colon = line.indexOf(':');
            if (colon <= 0) continue;
            String key = line.substring(0, colon).trim().toLowerCase();
            String value = line.substring(colon + 1).trim();
            if (!responseHeaders.containsKey(key)) {
                responseHeaders.put(key, value);
            }
        }

        long contentLength = -1;
        String lengthHeader = responseHeaders.get("content-length");
        if (lengthHeader != null) {
            try {
                contentLength = Long.parseLong(lengthHeader.trim());
            } catch (Exception ignored) {
            }
        }

        InputStream responseBody;
        String transferEncoding = responseHeaders.get("transfer-encoding");
        if ("HEAD".equalsIgnoreCase(method) || code == 204 || code == 304) {
            responseBody = new EmptyStream();
        } else if (transferEncoding != null
                && transferEncoding.toLowerCase().indexOf("chunked") >= 0) {
            responseBody = new ChunkedStream(in);
        } else if (contentLength >= 0) {
            responseBody = new FixedStream(in, contentLength);
        } else {
            responseBody = in;
        }
        String contentEncoding = responseHeaders.get("content-encoding");
        if (contentEncoding != null && contentEncoding.toLowerCase().indexOf("gzip") >= 0) {
            responseBody = new java.util.zip.GZIPInputStream(responseBody);
        }
        return new Response(code, responseHeaders, new CloseShieldStream(responseBody, conn),
                contentLength);
    }

    // ------------------------------------------------------------------
    // 连接
    // ------------------------------------------------------------------

    private interface Conn {
        OutputStream out() throws IOException;

        InputStream in() throws IOException;

        void close();
    }

    private static Conn connect(Parsed parsed) throws IOException {
        if (!parsed.https) {
            InetAddress[] addresses = InetAddress.getAllByName(parsed.host);
            IOException last = null;
            for (int i = 0; i < addresses.length; i++) {
                Socket socket = new Socket();
                try {
                    socket.connect(new InetSocketAddress(addresses[i], parsed.port),
                            CONNECT_TIMEOUT);
                    socket.setSoTimeout(READ_TIMEOUT);
                    return new SocketConn(socket);
                } catch (IOException e) {
                    last = e;
                    try {
                        socket.close();
                    } catch (IOException ignored) {
                    }
                }
            }
            throw last == null ? new IOException("无法连接 " + parsed.host) : last;
        }

        if (!TlsSocket.isAvailable()) {
            throw new IOException("TLS 组件未加载：" + TlsSocket.loadError());
        }
        InetAddress[] addresses = InetAddress.getAllByName(parsed.host);
        IOException last = null;
        for (int i = 0; i < addresses.length; i++) {
            String ip = addresses[i].getHostAddress();
            if (ip == null || ip.indexOf(':') >= 0) continue; // 只走 IPv4
            long handle = TlsSocket.nativeConnect(ip, parsed.port, parsed.host, CONNECT_TIMEOUT);
            if (handle != 0L) return new TlsConn(handle);
            last = new IOException("TLS 握手失败：" + TlsSocket.nativeLastError());
        }
        throw last == null ? new IOException("无法连接 " + parsed.host) : last;
    }

    private static final class SocketConn implements Conn {
        private final Socket socket;

        SocketConn(Socket socket) {
            this.socket = socket;
        }

        public OutputStream out() throws IOException {
            return socket.getOutputStream();
        }

        public InputStream in() throws IOException {
            return socket.getInputStream();
        }

        public void close() {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
    }

    private static final class TlsConn implements Conn {
        private final long handle;
        // 同一个 handle 会被 TlsInputStream / TlsConn 两条路径关闭，
        // 必须保证原生 nativeClose 只执行一次，否则二次释放会 SIGSEGV。
        private final AtomicBoolean closed = new AtomicBoolean(false);

        TlsConn(long handle) {
            this.handle = handle;
        }

        public OutputStream out() throws IOException {
            return new TlsOutputStream(handle);
        }

        public InputStream in() throws IOException {
            return new TlsInputStream(this);
        }

        public void close() {
            if (closed.compareAndSet(false, true)) {
                TlsSocket.nativeClose(handle);
            }
        }
    }

    private static final class TlsInputStream extends InputStream {
        private final TlsConn conn;
        private final long handle;

        TlsInputStream(TlsConn conn) {
            this.conn = conn;
            this.handle = conn.handle;
        }

        public int read() throws IOException {
            byte[] one = new byte[1];
            int n = read(one, 0, 1);
            return n <= 0 ? -1 : (one[0] & 0xFF);
        }

        public int read(byte[] buffer, int offset, int length) throws IOException {
            if (length == 0) return 0;
            int n = TlsSocket.nativeRead(handle, buffer, offset, length);
            if (n == 0) return -1;
            if (n < 0) throw new IOException("TLS 读取失败：" + TlsSocket.nativeLastError());
            return n;
        }

        // 流本身不拥有连接，关闭统一走 TlsConn 的幂等入口，避免重复 nativeClose。
        public void close() throws IOException {
            conn.close();
        }
    }

    private static final class TlsOutputStream extends OutputStream {
        private final long handle;

        TlsOutputStream(long handle) {
            this.handle = handle;
        }

        public void write(int b) throws IOException {
            byte[] one = new byte[]{(byte) b};
            write(one, 0, 1);
        }

        public void write(byte[] buffer, int offset, int length) throws IOException {
            int done = 0;
            while (done < length) {
                int n = TlsSocket.nativeWrite(handle, buffer, offset + done, length - done);
                if (n <= 0) throw new IOException("TLS 写入失败：" + TlsSocket.nativeLastError());
                done += n;
            }
        }
    }

    /** 关闭 body 时一并关闭底层连接。 */
    private static final class CloseShieldStream extends InputStream {
        private final InputStream inner;
        private final Conn conn;

        CloseShieldStream(InputStream inner, Conn conn) {
            this.inner = inner;
            this.conn = conn;
        }

        public int read() throws IOException {
            return inner.read();
        }

        public int read(byte[] buffer, int offset, int length) throws IOException {
            return inner.read(buffer, offset, length);
        }

        public int available() throws IOException {
            return inner.available();
        }

        public void close() throws IOException {
            try {
                inner.close();
            } catch (Throwable ignored) {
            }
            conn.close();
        }
    }

    // ------------------------------------------------------------------
    // 响应体包装
    // ------------------------------------------------------------------

    private static final class EmptyStream extends InputStream {
        public int read() {
            return -1;
        }
    }

    private static final class FixedStream extends InputStream {
        private final InputStream inner;
        private long remaining;

        FixedStream(InputStream inner, long length) {
            this.inner = inner;
            this.remaining = length;
        }

        public int read() throws IOException {
            byte[] one = new byte[1];
            int n = read(one, 0, 1);
            return n <= 0 ? -1 : (one[0] & 0xFF);
        }

        public int read(byte[] buffer, int offset, int length) throws IOException {
            if (remaining <= 0) return -1;
            int want = (int) Math.min(length, remaining);
            int n = inner.read(buffer, offset, want);
            if (n < 0) return -1;
            remaining -= n;
            return n;
        }

        public void close() {
            try {
                inner.close();
            } catch (IOException ignored) {
            }
        }
    }

    private static final class ChunkedStream extends InputStream {
        private final InputStream inner;
        private long chunkRemaining;
        private boolean finished;

        ChunkedStream(InputStream inner) {
            this.inner = inner;
        }

        public int read() throws IOException {
            byte[] one = new byte[1];
            int n = read(one, 0, 1);
            return n <= 0 ? -1 : (one[0] & 0xFF);
        }

        public int read(byte[] buffer, int offset, int length) throws IOException {
            if (finished) return -1;
            if (chunkRemaining <= 0) {
                String line = readLine(inner);
                if (line == null) {
                    finished = true;
                    return -1;
                }
                int semi = line.indexOf(';');
                if (semi >= 0) line = line.substring(0, semi);
                line = line.trim();
                if (line.length() == 0) {
                    line = readLine(inner);
                    if (line == null) {
                        finished = true;
                        return -1;
                    }
                    semi = line.indexOf(';');
                    if (semi >= 0) line = line.substring(0, semi);
                    line = line.trim();
                }
                long size;
                try {
                    size = Long.parseLong(line, 16);
                } catch (Exception e) {
                    finished = true;
                    return -1;
                }
                if (size <= 0) {
                    readLine(inner); // 结尾的空行
                    finished = true;
                    return -1;
                }
                chunkRemaining = size;
            }
            int want = (int) Math.min(length, chunkRemaining);
            int n = inner.read(buffer, offset, want);
            if (n < 0) {
                finished = true;
                return -1;
            }
            chunkRemaining -= n;
            if (chunkRemaining == 0) readLine(inner); // 块尾 CRLF
            return n;
        }

        public void close() {
            try {
                inner.close();
            } catch (IOException ignored) {
            }
        }
    }

    // ------------------------------------------------------------------
    // 工具方法
    // ------------------------------------------------------------------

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

    private static int parseStatus(String statusLine) throws IOException {
        String[] parts = statusLine.split(" ");
        if (parts.length < 2) throw new IOException("响应格式错误：" + statusLine);
        try {
            return Integer.parseInt(parts[1]);
        } catch (NumberFormatException e) {
            throw new IOException("响应码错误：" + statusLine);
        }
    }

    private static String resolve(String base, String location) throws IOException {
        if (location.indexOf("://") > 0) return location;
        Parsed parsed = Parsed.of(base);
        String prefix = parsed.https ? "https://" : "http://";
        if (location.startsWith("//")) return parsed.https ? "https:" + location : "http:" + location;
        if (location.startsWith("/")) return prefix + parsed.hostHeader() + location;
        String path = parsed.path;
        int slash = path.lastIndexOf('/');
        if (slash >= 0) path = path.substring(0, slash + 1);
        return prefix + parsed.hostHeader() + path + location;
    }

    private static final class Parsed {
        boolean https;
        String host;
        int port;
        String path;

        String hostHeader() {
            boolean defaultPort = https ? port == 443 : port == 80;
            return defaultPort ? host : host + ":" + port;
        }

        static Parsed of(String url) throws IOException {
            Parsed parsed = new Parsed();
            String rest;
            if (url.startsWith("https://")) {
                parsed.https = true;
                parsed.port = 443;
                rest = url.substring(8);
            } else if (url.startsWith("http://")) {
                parsed.https = false;
                parsed.port = 80;
                rest = url.substring(7);
            } else {
                throw new IOException("不支持的地址：" + url);
            }
            int slash = rest.indexOf('/');
            String hostPort;
            if (slash < 0) {
                hostPort = rest;
                parsed.path = "/";
            } else {
                hostPort = rest.substring(0, slash);
                parsed.path = rest.substring(slash);
            }
            int colon = hostPort.indexOf(':');
            if (colon >= 0) {
                parsed.host = hostPort.substring(0, colon);
                try {
                    parsed.port = Integer.parseInt(hostPort.substring(colon + 1));
                } catch (NumberFormatException e) {
                    parsed.port = parsed.https ? 443 : 80;
                }
            } else {
                parsed.host = hostPort;
            }
            if (parsed.host.length() == 0) throw new IOException("地址缺少域名：" + url);
            return parsed;
        }
    }
}
