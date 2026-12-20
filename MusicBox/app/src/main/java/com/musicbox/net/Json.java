package com.musicbox.net;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Iterator;
import java.util.List;

/**
 * 容错型 JSON 读取工具。四个源的返回结构差异很大，
 * 这里统一用「多候选字段 + 深度遍历」的方式取值，避免某家改字段名就整片解析失败。
 */
public final class Json {

    private Json() {
    }

    public static String str(JSONObject o, String... keys) {
        if (o == null) return null;
        for (int i = 0; i < keys.length; i++) {
            String key = keys[i];
            if (!o.has(key) || o.isNull(key)) continue;
            Object v = o.opt(key);
            if (v instanceof String) {
                String s = (String) v;
                if (s.length() > 0) return s;
            } else if (v instanceof Number) {
                return String.valueOf(v);
            }
        }
        return null;
    }

    public static JSONArray array(JSONObject o, String... keys) {
        if (o == null) return null;
        for (int i = 0; i < keys.length; i++) {
            JSONArray a = o.optJSONArray(keys[i]);
            if (a != null) return a;
        }
        return null;
    }

    public static JSONObject object(JSONObject o, String... keys) {
        if (o == null) return null;
        for (int i = 0; i < keys.length; i++) {
            JSONObject child = o.optJSONObject(keys[i]);
            if (child != null) return child;
        }
        return null;
    }

    public static long timeMs(JSONObject o, String... keys) {
        if (o == null) return 0;
        for (int i = 0; i < keys.length; i++) {
            long v = o.optLong(keys[i], 0);
            if (v > 0) {
                // 有的源给秒，有的给毫秒
                return v < 10000 ? v * 1000 : v;
            }
        }
        return 0;
    }

    public static boolean hasAny(JSONObject o, String... keys) {
        if (o == null) return false;
        for (int i = 0; i < keys.length; i++) {
            if (str(o, keys[i]) != null) return true;
        }
        return false;
    }

    /**
     * 深度收集包含指定主键的 JSONObject，用于结构未知的源（汽水）。
     */
    public static void collect(Object node, String[] idKeys, List<JSONObject> out, int depth) {
        if (node == null || depth > 8) return;
        if (node instanceof JSONArray) {
            JSONArray a = (JSONArray) node;
            for (int i = 0; i < a.length(); i++) {
                collect(a.opt(i), idKeys, out, depth + 1);
            }
            return;
        }
        if (!(node instanceof JSONObject)) return;
        JSONObject o = (JSONObject) node;
        if (hasAny(o, idKeys)) {
            out.add(o);
            return;
        }
        Iterator<String> it = o.keys();
        while (it.hasNext()) {
            collect(o.opt(it.next()), idKeys, out, depth + 1);
        }
    }

    /**
     * 深度查找歌词文本（形如 [01:23.45]xxx）。
     */
    public static String deepLyric(Object node, int depth) {
        if (node == null || depth > 8) return null;
        if (node instanceof String) {
            String s = (String) node;
            if (s.indexOf("[0") >= 0 && s.indexOf("]") > 0) return s;
            return null;
        }
        if (node instanceof JSONArray) {
            JSONArray a = (JSONArray) node;
            for (int i = 0; i < a.length(); i++) {
                String s = deepLyric(a.opt(i), depth + 1);
                if (s != null) return s;
            }
            return null;
        }
        if (node instanceof JSONObject) {
            JSONObject o = (JSONObject) node;
            Iterator<String> it = o.keys();
            while (it.hasNext()) {
                String s = deepLyric(o.opt(it.next()), depth + 1);
                if (s != null) return s;
            }
        }
        return null;
    }

    /**
     * 深度查找音频地址。
     */
    public static String deepAudioUrl(Object node, int depth) {
        if (node == null || depth > 8) return null;
        if (node instanceof String) {
            String s = (String) node;
            String lower = s.toLowerCase();
            if (!lower.startsWith("http")) return null;
            if (lower.indexOf(".mp3") >= 0 || lower.indexOf(".m4a") >= 0
                    || lower.indexOf(".flac") >= 0 || lower.indexOf(".aac") >= 0
                    || lower.indexOf(".wav") >= 0) {
                return s;
            }
            return null;
        }
        if (node instanceof JSONArray) {
            JSONArray a = (JSONArray) node;
            for (int i = 0; i < a.length(); i++) {
                String s = deepAudioUrl(a.opt(i), depth + 1);
                if (s != null) return s;
            }
            return null;
        }
        if (node instanceof JSONObject) {
            JSONObject o = (JSONObject) node;
            Iterator<String> it = o.keys();
            while (it.hasNext()) {
                String s = deepAudioUrl(o.opt(it.next()), depth + 1);
                if (s != null) return s;
            }
        }
        return null;
    }
}
