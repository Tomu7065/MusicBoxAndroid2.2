package com.musicbox.tls;

/**
 * wolfSSL 原生 TLS 通道的 Java 绑定。
 *
 * <p>Android 2.x 的 SSL 实现只支持 TLS 1.0，无法与当前的音乐平台服务器握手，
 * 因此这里用交叉编译的 wolfSSL（libmusictls.so）提供 TLS 1.2 客户端能力，
 * SNI 与证书解析都在原生层完成。按项目约定，证书校验被关闭
 * （WOLFSSL_VERIFY_NONE），仅用于自用的接口调试。</p>
 */
public final class TlsSocket {

    private static boolean loaded;
    private static String loadError;

    static {
        try {
            System.loadLibrary("musictls");
            loaded = true;
        } catch (Throwable t) {
            loadError = t.toString();
        }
    }

    private TlsSocket() {
    }

    public static boolean isAvailable() {
        return loaded;
    }

    public static String loadError() {
        return loadError == null ? "" : loadError;
    }

    /**
     * 建立 TCP 连接并完成 TLS 握手。
     *
     * @param ip        已解析好的 IPv4 地址（DNS 由 Java 层完成）
     * @param port      端口
     * @param sniHost   用于 SNI 的域名（服务器必须收到 SNI）
     * @param timeoutMs 连接与握手超时
     * @return 连接句柄，0 表示失败（错误信息见 {@link #nativeLastError()}）
     */
    public static native long nativeConnect(String ip, int port, String sniHost, int timeoutMs);

    /** 返回读取字节数，0 表示对端关闭，-1 表示错误。 */
    public static native int nativeRead(long handle, byte[] buffer, int offset, int length);

    /** 返回实际写入字节数，-1 表示错误。 */
    public static native int nativeWrite(long handle, byte[] buffer, int offset, int length);

    public static native void nativeClose(long handle);

    public static native String nativeLastError();
}
