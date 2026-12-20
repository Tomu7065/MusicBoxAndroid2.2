package com.musicbox.util;

import java.math.BigInteger;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * 与 NeteaseCloudMusicApi 的 util/crypto.js 对齐的加密工具。
 * 纯 javax.crypto / java.security，无第三方依赖，可在 minSdk 21 上运行。
 * （同时保持纯 Java，便于用 JDK 离线对拍验证。）
 */
public final class Crypto {

    /** 网易云 weapi 公钥（取自官方 npm 包 util/crypto.js）。 */
    public static final String NETEASE_PUBLIC_KEY =
            "-----BEGIN PUBLIC KEY-----\n"
                    + "MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDgtQn2JZ34ZC28NWYpAUd98iZ37BUrX/aKzmFbt7clFSs6sXqHauqKWqdtLkF2KexO40H1YTX8z2lSgBBOAxLsvaklV8k4cBFK9snQXE9/DDaFt6Rr7iVZMldczhC0JNgTz+SHXT6CBHuX3e9SdB1Ua44oncaTWz7OBGLbCiK45wIDAQAB\n"
                    + "-----END PUBLIC KEY-----";

    private static final char[] B64_ALPHABET =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();
    private static final char[] HEX = "0123456789abcdef".toCharArray();
    private static final char[] BASE62 =
            "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789".toCharArray();

    private static final SecureRandom RND = new SecureRandom();

    private Crypto() {
    }

    // ---------- MD5 ----------

    public static String md5Hex(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            return toHex(md.digest(s.getBytes("UTF-8")));
        } catch (Exception e) {
            throw new RuntimeException("md5 failed", e);
        }
    }

    // ---------- hex ----------

    public static String toHex(byte[] b) {
        if (b == null) return "";
        char[] out = new char[b.length * 2];
        for (int i = 0; i < b.length; i++) {
            int v = b[i] & 0xff;
            out[i * 2] = HEX[v >>> 4];
            out[i * 2 + 1] = HEX[v & 15];
        }
        return new String(out);
    }

    // ---------- base64 (encode only; decode 复用 B64) ----------

    public static String base64Encode(byte[] b) {
        if (b == null || b.length == 0) return "";
        StringBuilder sb = new StringBuilder((b.length + 2) / 3 * 4);
        int i = 0;
        while (i + 3 <= b.length) {
            int n = ((b[i] & 0xff) << 16) | ((b[i + 1] & 0xff) << 8) | (b[i + 2] & 0xff);
            sb.append(B64_ALPHABET[(n >> 18) & 63]).append(B64_ALPHABET[(n >> 12) & 63])
                    .append(B64_ALPHABET[(n >> 6) & 63]).append(B64_ALPHABET[n & 63]);
            i += 3;
        }
        int rem = b.length - i;
        if (rem == 1) {
            int n = (b[i] & 0xff) << 16;
            sb.append(B64_ALPHABET[(n >> 18) & 63]).append(B64_ALPHABET[(n >> 12) & 63]).append('=').append('=');
        } else if (rem == 2) {
            int n = ((b[i] & 0xff) << 16) | ((b[i + 1] & 0xff) << 8);
            sb.append(B64_ALPHABET[(n >> 18) & 63]).append(B64_ALPHABET[(n >> 12) & 63])
                    .append(B64_ALPHABET[(n >> 6) & 63]).append('=');
        }
        return sb.toString();
    }

    // ---------- AES-CBC / PKCS7 -> base64 (对齐 CryptoJS 默认输出) ----------

    public static String aesCbcBase64(String text, String key, String iv) throws Exception {
        Cipher c = Cipher.getInstance("AES/CBC/PKCS5Padding");
        c.init(Cipher.ENCRYPT_MODE,
                new SecretKeySpec(key.getBytes("UTF-8"), "AES"),
                new IvParameterSpec(iv.getBytes("UTF-8")));
        return base64Encode(c.doFinal(text.getBytes("UTF-8")));
    }

    public static byte[] aesCbcDecrypt(byte[] cipher, String key, String iv) throws Exception {
        Cipher c = Cipher.getInstance("AES/CBC/PKCS5Padding");
        c.init(Cipher.DECRYPT_MODE,
                new SecretKeySpec(key.getBytes("UTF-8"), "AES"),
                new IvParameterSpec(iv.getBytes("UTF-8")));
        return c.doFinal(cipher);
    }

    // ---------- RSA 无填充 -> 小写 hex (对齐 forge encrypt(str,'NONE')) ----------

    public static String rsaNoPadHex(String plaintext, String pem) throws Exception {
        byte[] der = B64.decode(pemBody(pem));
        RSAPublicKey pub = (RSAPublicKey) KeyFactory.getInstance("RSA")
                .generatePublic(new X509EncodedKeySpec(der));
        BigInteger n = pub.getModulus();
        BigInteger e = pub.getPublicExponent();
        BigInteger m = new BigInteger(1, plaintext.getBytes("UTF-8"));
        BigInteger c = m.modPow(e, n);
        String hex = c.toString(16);
        int modBytes = (n.bitLength() + 7) / 8;
        while (hex.length() < modBytes * 2) hex = "0" + hex;
        return hex;
    }

    private static String pemBody(String pem) {
        return pem.replace("-----BEGIN PUBLIC KEY-----", "")
                .replace("-----END PUBLIC KEY-----", "")
                .replaceAll("\\s", "");
    }

    // ---------- 网易云 weapi ----------

    /** 随机生成 16 位 base62 secretKey。返回 [params, encSecKey]。 */
    public static String[] weapi(String jsonText) throws Exception {
        return weapi(jsonText, randomBase62(16));
    }

    /** 用指定 secretKey（便于对拍验证）。返回 [params, encSecKey]。 */
    public static String[] weapi(String jsonText, String secretKey) throws Exception {
        String inner = aesCbcBase64(jsonText, "0CoJUm6Qyw8W8jud", "0102030405060708");
        String params = aesCbcBase64(inner, secretKey, "0102030405060708");
        String reversed = new StringBuilder(secretKey).reverse().toString();
        String encSecKey = rsaNoPadHex(reversed, NETEASE_PUBLIC_KEY);
        return new String[]{params, encSecKey};
    }

    // ---------- 随机工具 ----------

    public static String randomBase62(int len) {
        return randomString(len, BASE62);
    }

    public static String randomString(int len, char[] alphabet) {
        StringBuilder sb = new StringBuilder(len);
        for (int i = 0; i < len; i++) {
            sb.append(alphabet[RND.nextInt(alphabet.length)]);
        }
        return sb.toString();
    }

    /** 生成 byteCount 个随机字节的小写 hex 串。 */
    public static String randomHex(int byteCount) {
        byte[] b = new byte[byteCount];
        RND.nextBytes(b);
        return toHex(b);
    }

    /** UUID v4 字符串（带连字符）。 */
    public static String uuidV4() {
        byte[] b = new byte[16];
        RND.nextBytes(b);
        b[6] = (byte) ((b[6] & 0x0f) | 0x40); // version 4
        b[8] = (byte) ((b[8] & 0x3f) | 0x80); // variant
        String hex = toHex(b);
        return hex.substring(0, 8) + '-' + hex.substring(8, 12) + '-'
                + hex.substring(12, 16) + '-' + hex.substring(16, 20) + '-'
                + hex.substring(20, 32);
    }
}
