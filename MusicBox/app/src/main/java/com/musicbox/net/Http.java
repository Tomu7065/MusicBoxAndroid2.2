package com.musicbox.net;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLEncoder;
import java.util.HashMap;
import java.util.Map;

/**
 * 极简 HTTP 封装，底层走 {@link RawHttp}（https 由 wolfSSL 原生库完成 TLS 1.2）。
 *
 * <p>之所以不用 HttpURLConnection：Android 2.x 只支持 TLS 1.0，无法与当前
 * 音乐平台服务器握手。所有方法均为阻塞调用，必须在子线程使用。</p>
 */
public final class Http {

    private static final String DEFAULT_UA =
            "Mozilla/5.0 (Linux; U; Android) MusicBox/1.0";

    private Http() {
    }

    public static String get(String url) throws IOException {
        return get(url, null);
    }

    public static String get(String url, Map<String, String> headers) throws IOException {
        return request("GET", url, null, null, headers);
    }

    /** 读取二进制响应，供酷我压缩歌词等接口使用。 */
    public static byte[] getBytes(String url, Map<String, String> headers) throws IOException {
        Map<String, String> merged = new HashMap<String, String>();
        merged.put("User-Agent", DEFAULT_UA);
        merged.put("Accept", "*/*");
        merged.put("Accept-Encoding", "identity");
        if (headers != null) {
            for (Map.Entry<String, String> e : headers.entrySet()) {
                if (e.getKey() == null || e.getValue() == null) continue;
                merged.put(e.getKey(), e.getValue());
            }
        }

        RawHttp.Response response = RawHttp.open("GET", url, null, merged);
        InputStream in = response.body;
        try {
            byte[] data = readAllBytes(in);
            if (response.code >= 400) throw new IOException("HTTP " + response.code);
            return data;
        } finally {
            try {
                in.close();
            } catch (Exception ignored) {
            }
        }
    }

    public static String postForm(String url, String formBody, Map<String, String> headers)
            throws IOException {
        return request("POST", url, formBody,
                "application/x-www-form-urlencoded", headers);
    }

    public static String postJson(String url, String json, Map<String, String> headers)
            throws IOException {
        return request("POST", url, json, "application/json;charset=UTF-8", headers);
    }

    private static String request(String method, String url, String body, String contentType,
                                  Map<String, String> headers) throws IOException {
        Map<String, String> merged = new HashMap<String, String>();
        merged.put("User-Agent", DEFAULT_UA);
        merged.put("Accept", "application/json, text/plain, */*");
        merged.put("Accept-Encoding", "identity");
        if (contentType != null) merged.put("Content-Type", contentType);
        if (headers != null) {
            for (Map.Entry<String, String> e : headers.entrySet()) {
                if (e.getKey() == null || e.getValue() == null) continue;
                merged.put(e.getKey(), e.getValue());
            }
        }

        RawHttp.Response response = RawHttp.open(method, url, body, merged);
        InputStream in = response.body;
        try {
            String text = readAll(in);
            if (response.code >= 400) {
                throw new IOException("HTTP " + response.code + " " + cut(text));
            }
            return text;
        } finally {
            try {
                in.close();
            } catch (Exception ignored) {
            }
        }
    }

    public static String encode(String text) {
        try {
            return URLEncoder.encode(text == null ? "" : text, "UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    private static String readAll(InputStream in) throws IOException {
        return new String(readAllBytes(in), "UTF-8");
    }

    private static byte[] readAllBytes(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int n;
        while ((n = in.read(buffer)) > 0) {
            out.write(buffer, 0, n);
        }
        return out.toByteArray();
    }

    private static String cut(String text) {
        if (text == null) return "";
        String oneLine = text.replace('\n', ' ');
        return oneLine.length() > 160 ? oneLine.substring(0, 160) : oneLine;
    }
}
