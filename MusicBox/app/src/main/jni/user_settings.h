/*
 * wolfSSL 的最小化编译配置（配合 -DWOLFSSL_USER_SETTINGS 使用）。
 *
 * 目标：TLS 1.2 客户端，RSA / ECC 证书，AES-GCM / AES-CBC，
 * 不需要文件系统、服务端与 TLS 1.3，尽量减小 .so 体积。
 */
#ifndef MUSICBOX_WOLFSSL_USER_SETTINGS_H
#define MUSICBOX_WOLFSSL_USER_SETTINGS_H

/* 只需要 TLS 1.2 客户端（wolfSSL 的 TLS 1.3 是编译期开关，默认不开） */

/* 基础类型宽度（32 位 ARM） */
#define SIZEOF_LONG 4
#define SIZEOF_LONG_LONG 8

/* TLS 扩展与 SNI：现代服务器没有 SNI 会直接拒绝握手 */
#define HAVE_TLS_EXTENSIONS
#define HAVE_SNI
#define HAVE_SUPPORTED_CURVES
#define HAVE_EXTENDED_MASTER

/* 证书与密钥算法 */
#define HAVE_ECC
#define HAVE_CURVE25519
#define WOLFSSL_KEY_GEN
#define WC_RSA_BLINDING
#define ECC_TIMING_RESISTANT
#define TFM_TIMING_RESISTANT
#define USE_FAST_MATH

/* 对称算法 */
#define HAVE_AESGCM
#define HAVE_AES_CBC
#define WOLFSSL_SHA384
#define WOLFSSL_SHA512
#define HAVE_HKDF
#define HAVE_HMAC

/* 随机数：wolfSSL 5.x 已移除 RC4，必须用 HASHDRBG */
#define HAVE_HASHDRBG

/* 其他 */
#define NO_MAIN_DRIVER
#define WOLFSSL_SMALL_STACK
#define WOLFSSL_IGNORE_FILE_WARN

#endif /* MUSICBOX_WOLFSSL_USER_SETTINGS_H */
