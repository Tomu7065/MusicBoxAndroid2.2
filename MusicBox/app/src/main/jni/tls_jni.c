/*
 * wolfSSL 的 JNI 薄封装：TCP 连接 + TLS 1.2 握手 + 读写。
 *
 * 证书校验按项目约定关闭（WOLFSSL_VERIFY_NONE），仅用于自用调试。
 * DNS 解析放在 Java 层完成，这里只接受点分 IPv4，避免老系统 getaddrinfo 的问题。
 */
#include <jni.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <stdint.h>
#include <unistd.h>
#include <errno.h>
#include <fcntl.h>
#include <sys/select.h>
#include <sys/socket.h>
#include <sys/time.h>
#include <netinet/in.h>
#include <arpa/inet.h>

#include <wolfssl/ssl.h>

typedef struct {
    int fd;
    WOLFSSL *ssl;
} tls_conn;

static WOLFSSL_CTX *g_ctx = NULL;
static char g_err[256];

static void set_err(const char *msg)
{
    if (msg == NULL) msg = "";
    strncpy(g_err, msg, sizeof(g_err) - 1);
    g_err[sizeof(g_err) - 1] = '\0';
}

static int ensure_ctx(void)
{
    if (g_ctx != NULL) return 1;

    if (wolfSSL_Init() != WOLFSSL_SUCCESS) {
        set_err("wolfSSL_Init failed");
        return 0;
    }
    g_ctx = wolfSSL_CTX_new(wolfTLSv1_2_client_method());
    if (g_ctx == NULL) {
        set_err("wolfSSL_CTX_new failed");
        return 0;
    }
    /* 按项目约定关闭证书校验（WOLFSSL_VERIFY_NONE 是枚举值，不是宏） */
    wolfSSL_CTX_set_verify(g_ctx, WOLFSSL_VERIFY_NONE, NULL);
    wolfSSL_CTX_SetMinVersion(g_ctx, WOLFSSL_TLSV1_2);
    return 1;
}

static int tcp_connect(const char *ip, int port, int timeout_ms)
{
    struct sockaddr_in addr;
    struct timeval tv;
    int fd, flags, result, so_error;
    socklen_t len;
    fd_set wfds;

    memset(&addr, 0, sizeof(addr));
    addr.sin_family = AF_INET;
    addr.sin_port = htons((unsigned short) port);
    if (inet_pton(AF_INET, ip, &addr.sin_addr) != 1) {
        set_err("invalid ip");
        return -1;
    }

    fd = socket(AF_INET, SOCK_STREAM, 0);
    if (fd < 0) {
        set_err("socket failed");
        return -1;
    }

    flags = fcntl(fd, F_GETFL, 0);
    fcntl(fd, F_SETFL, flags | O_NONBLOCK);

    result = connect(fd, (struct sockaddr *) &addr, sizeof(addr));
    if (result != 0 && errno == EINPROGRESS) {
        FD_ZERO(&wfds);
        FD_SET(fd, &wfds);
        tv.tv_sec = timeout_ms / 1000;
        tv.tv_usec = (timeout_ms % 1000) * 1000;
        result = select(fd + 1, NULL, &wfds, NULL, &tv);
        if (result <= 0) {
            set_err(result == 0 ? "connect timeout" : "select failed");
            close(fd);
            return -1;
        }
        so_error = 0;
        len = sizeof(so_error);
        getsockopt(fd, SOL_SOCKET, SO_ERROR, &so_error, &len);
        if (so_error != 0) {
            set_err(strerror(so_error));
            close(fd);
            return -1;
        }
    } else if (result != 0) {
        set_err(strerror(errno));
        close(fd);
        return -1;
    }

    fcntl(fd, F_SETFL, flags);
    return fd;
}

JNIEXPORT jlong JNICALL
Java_com_musicbox_tls_TlsSocket_nativeConnect(JNIEnv *env, jclass cls,
                                              jstring ip, jint port, jstring sni,
                                              jint timeout_ms)
{
    const char *ip_chars;
    const char *sni_chars;
    tls_conn *conn;
    struct timeval tv;
    int fd, ret, err;

    (void) cls;

    if (!ensure_ctx()) return 0;

    ip_chars = (*env)->GetStringUTFChars(env, ip, NULL);
    sni_chars = (*env)->GetStringUTFChars(env, sni, NULL);
    if (ip_chars == NULL || sni_chars == NULL) {
        set_err("out of memory");
        if (ip_chars != NULL) (*env)->ReleaseStringUTFChars(env, ip, ip_chars);
        if (sni_chars != NULL) (*env)->ReleaseStringUTFChars(env, sni, sni_chars);
        return 0;
    }

    fd = tcp_connect(ip_chars, (int) port, (int) timeout_ms);
    (*env)->ReleaseStringUTFChars(env, ip, ip_chars);
    if (fd < 0) {
        (*env)->ReleaseStringUTFChars(env, sni, sni_chars);
        return 0;
    }

    conn = (tls_conn *) calloc(1, sizeof(tls_conn));
    if (conn == NULL) {
        set_err("out of memory");
        close(fd);
        (*env)->ReleaseStringUTFChars(env, sni, sni_chars);
        return 0;
    }
    conn->fd = fd;
    conn->ssl = wolfSSL_new(g_ctx);
    if (conn->ssl == NULL) {
        set_err("wolfSSL_new failed");
        (*env)->ReleaseStringUTFChars(env, sni, sni_chars);
        close(fd);
        free(conn);
        return 0;
    }

    wolfSSL_UseSNI(conn->ssl, WOLFSSL_SNI_HOST_NAME, sni_chars,
                   (unsigned short) strlen(sni_chars));
    (*env)->ReleaseStringUTFChars(env, sni, sni_chars);

    wolfSSL_set_fd(conn->ssl, fd);

    tv.tv_sec = timeout_ms / 1000;
    tv.tv_usec = (timeout_ms % 1000) * 1000;
    setsockopt(fd, SOL_SOCKET, SO_RCVTIMEO, &tv, sizeof(tv));
    setsockopt(fd, SOL_SOCKET, SO_SNDTIMEO, &tv, sizeof(tv));

    ret = wolfSSL_connect(conn->ssl);
    if (ret != WOLFSSL_SUCCESS) {
        err = wolfSSL_get_error(conn->ssl, ret);
        wolfSSL_ERR_error_string_n(err, g_err, sizeof(g_err));
        wolfSSL_free(conn->ssl);
        close(fd);
        free(conn);
        return 0;
    }

    /* 握手完成后把读写超时放宽到 30 秒 */
    tv.tv_sec = 30;
    tv.tv_usec = 0;
    setsockopt(fd, SOL_SOCKET, SO_RCVTIMEO, &tv, sizeof(tv));

    return (jlong) (intptr_t) conn;
}

JNIEXPORT jint JNICALL
Java_com_musicbox_tls_TlsSocket_nativeRead(JNIEnv *env, jclass cls, jlong handle,
                                           jbyteArray buffer, jint offset, jint length)
{
    tls_conn *conn = (tls_conn *) (intptr_t) handle;
    jbyte *bytes;
    int n, err;

    (void) cls;

    if (conn == NULL || conn->ssl == NULL) {
        set_err("invalid handle");
        return -1;
    }
    if (length <= 0) return 0;

    bytes = (*env)->GetByteArrayElements(env, buffer, NULL);
    if (bytes == NULL) {
        set_err("out of memory");
        return -1;
    }
    n = wolfSSL_read(conn->ssl, bytes + offset, (int) length);
    (*env)->ReleaseByteArrayElements(env, buffer, bytes, 0);

    if (n > 0) return (jint) n;

    err = wolfSSL_get_error(conn->ssl, n);
    if (err == WOLFSSL_ERROR_ZERO_RETURN) return 0;
    wolfSSL_ERR_error_string_n(err, g_err, sizeof(g_err));
    if (g_err[0] == '\0') {
        snprintf(g_err, sizeof(g_err), "wolfSSL_read error %d", err);
    }
    return -1;
}

JNIEXPORT jint JNICALL
Java_com_musicbox_tls_TlsSocket_nativeWrite(JNIEnv *env, jclass cls, jlong handle,
                                            jbyteArray buffer, jint offset, jint length)
{
    tls_conn *conn = (tls_conn *) (intptr_t) handle;
    jbyte *bytes;
    int n, err;

    (void) cls;

    if (conn == NULL || conn->ssl == NULL) {
        set_err("invalid handle");
        return -1;
    }
    if (length <= 0) return 0;

    bytes = (*env)->GetByteArrayElements(env, buffer, NULL);
    if (bytes == NULL) {
        set_err("out of memory");
        return -1;
    }
    n = wolfSSL_write(conn->ssl, bytes + offset, (int) length);
    (*env)->ReleaseByteArrayElements(env, buffer, bytes, 0);

    if (n > 0) return (jint) n;

    err = wolfSSL_get_error(conn->ssl, n);
    wolfSSL_ERR_error_string_n(err, g_err, sizeof(g_err));
    if (g_err[0] == '\0') {
        snprintf(g_err, sizeof(g_err), "wolfSSL_write error %d", err);
    }
    return -1;
}

JNIEXPORT void JNICALL
Java_com_musicbox_tls_TlsSocket_nativeClose(JNIEnv *env, jclass cls, jlong handle)
{
    tls_conn *conn = (tls_conn *) (intptr_t) handle;

    (void) env;
    (void) cls;

    if (conn == NULL) return;
    if (conn->ssl != NULL) {
        wolfSSL_shutdown(conn->ssl);
        wolfSSL_free(conn->ssl);
    }
    if (conn->fd >= 0) close(conn->fd);
    free(conn);
}

JNIEXPORT jstring JNICALL
Java_com_musicbox_tls_TlsSocket_nativeLastError(JNIEnv *env, jclass cls)
{
    (void) cls;
    return (*env)->NewStringUTF(env, g_err);
}
