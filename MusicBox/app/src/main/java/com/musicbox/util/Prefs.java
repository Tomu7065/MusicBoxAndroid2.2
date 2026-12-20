package com.musicbox.util;

import android.content.Context;
import android.content.SharedPreferences;

import java.math.BigInteger;

/**
 * 本地配置。直连模式下不再保存任何服务地址，只保留：
 * - 可选的网易云 Cookie（登录后可播放更多歌曲）
 * - 酷狗设备标识（首次生成后持久化，保证签名稳定）
 */
public final class Prefs {

    public static final String KEY_NETEASE_COOKIE = "netease_cookie";
    public static final String KEY_KUGOU_GUID = "kugou_guid";
    public static final String KEY_KUGOU_MID = "kugou_mid";
    public static final String KEY_KUGOU_DFID = "kugou_dfid";
    public static final String KEY_DEFAULT_SOURCE = "default_source";

    private static final char[] DFID_ALPHABET =
            "1234567890ABCDEFGHIJKLMNOPQRSTUVWXYZ".toCharArray();

    private Prefs() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("musicbox", Context.MODE_PRIVATE);
    }

    public static String get(Context c, String key, String def) {
        String v = sp(c).getString(key, def);
        return v == null ? def : v.trim();
    }

    public static void set(Context c, String key, String value) {
        sp(c).edit().putString(key, value == null ? "" : value.trim()).commit();
    }

    /** 用户手动填入的网易云 Cookie，可为空。 */
    public static String neteaseCookie(Context c) {
        return get(c, KEY_NETEASE_COOKIE, "");
    }

    public static void setNeteaseCookie(Context c, String cookie) {
        set(c, KEY_NETEASE_COOKIE, cookie);
    }

    /** 默认音源 key，默认网易云。 */
    public static String defaultSource(Context c) {
        return get(c, KEY_DEFAULT_SOURCE, "netease");
    }

    public static void setDefaultSource(Context c, String key) {
        set(c, KEY_DEFAULT_SOURCE, key);
    }

    /** 酷狗 GUID：MD5(UUIDv4)，首次生成后持久化。 */
    public static String kugouGuid(Context c) {
        String guid = get(c, KEY_KUGOU_GUID, "");
        if (guid.length() == 0) {
            guid = Crypto.md5Hex(Crypto.uuidV4());
            set(c, KEY_KUGOU_GUID, guid);
        }
        return guid;
    }

    /** 酷狗 MID：MD5(guid) 的十进制大整数，首次生成后持久化。 */
    public static String kugouMid(Context c) {
        String mid = get(c, KEY_KUGOU_MID, "");
        if (mid.length() == 0) {
            String guid = kugouGuid(c);
            mid = new BigInteger(Crypto.md5Hex(guid), 16).toString(10);
            set(c, KEY_KUGOU_MID, mid);
        }
        return mid;
    }

    /** 酷狗 dfid：24 位大写字母数字，首次生成后持久化。 */
    public static String kugouDfid(Context c) {
        String dfid = get(c, KEY_KUGOU_DFID, "");
        if (dfid.length() == 0) {
            dfid = Crypto.randomString(24, DFID_ALPHABET);
            set(c, KEY_KUGOU_DFID, dfid);
        }
        return dfid;
    }
}
