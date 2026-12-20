package com.musicbox.util;

import java.io.UnsupportedEncodingException;

/**
 * 自带的 Base64 解码器。android.util.Base64 要 API 8，为了兼容 2.1 自己实现。
 */
public final class B64 {

    private static final char[] ALPHABET =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();

    private B64() {
    }

    public static byte[] decode(String s) {
        if (s == null) return new byte[0];
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '=') break;
            if (c <= ' ') continue;
            if (c == '-') c = '+';
            else if (c == '_') c = '/';
            sb.append(c);
        }
        int len = sb.length();
        byte[] out = new byte[len * 3 / 4 + 2];
        int buffer = 0;
        int bits = 0;
        int idx = 0;
        for (int i = 0; i < len; i++) {
            int v = indexOf(sb.charAt(i));
            if (v < 0) continue;
            buffer = (buffer << 6) | v;
            bits += 6;
            if (bits >= 8) {
                bits -= 8;
                out[idx++] = (byte) ((buffer >> bits) & 0xFF);
            }
        }
        if (idx == out.length) return out;
        byte[] trimmed = new byte[idx];
        System.arraycopy(out, 0, trimmed, 0, idx);
        return trimmed;
    }

    public static String decodeToString(String s) {
        try {
            return new String(decode(s), "UTF-8");
        } catch (UnsupportedEncodingException e) {
            return "";
        }
    }

    private static int indexOf(char c) {
        for (int i = 0; i < ALPHABET.length; i++) {
            if (ALPHABET[i] == c) return i;
        }
        return -1;
    }
}
