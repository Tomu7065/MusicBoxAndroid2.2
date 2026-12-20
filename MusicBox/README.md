# MusicBox — 三源聚合音乐播放器（wolfSSL 原生 TLS 版）

一个原生 Android 音乐应用，**App 自己直接调用音乐平台的原始接口**，不需要电脑、Node 服务或任何中转：

- 一次搜索，多源并行请求，结果合并并标注来源
- 在线播放（前台服务 + MediaPlayer，支持上一首/下一首/拖动进度）
- 下载歌曲到 `/sdcard/Music/MusicBox`
- 查看歌词（逐行高亮、自动滚动）与保存 `.lrc`

> 最低支持 **Android 2.2（API 8）**：系统自带的 SSL 只到 TLS 1.0，无法与现在的服务器握手，
> 因此工程内置了用 NDK 交叉编译的 **wolfSSL**（`lib/armeabi/libmusictls.so`）来提供 TLS 1.2 能力。
> 免责声明：仅用于学习与技术研究，音乐版权归各平台所有，请勿用于商业用途。

---

## 一、支持的音源

| 源 | 接口形态 | 状态 |
| --- | --- | --- |
| 网易云 | `weapi`（AES-CBC 双层 + RSA 无填充） | 搜索 / 播放 / 歌词均可用 |
| 酷狗 | `gateway` MD5 签名 + `m.kugou.com` 播放地址 | 搜索 / 播放 / 歌词均可用 |
| QQ 音乐 | `musicu.fcg` POST JSON（无需签名） | 搜索 / 播放 / 歌词均可用 |
| 汽水音乐 | 抖音系 `X-Bogus / X-Gorgon` 动态反爬签名 | **暂未接入**，会提示原因 |

---

## 二、为什么需要 wolfSSL

| 问题 | 说明 |
| --- | --- |
| 老系统没有 TLS 1.2 | Android 2.x / 3.x 的 `HttpsURLConnection` 只支持 TLS 1.0，主流服务器早已拒绝 |
| `SSLEngine` 也不够 | 底层同样是系统的 OpenSSL，协议版本写死 |
| MediaPlayer 不支持 https | 2.x 的 MediaPlayer 只能播放 http 流 |

解决办法：

1. **接口请求**：`net/RawHttp.java` 自己拼装 HTTP/1.1 请求，https 走 wolfSSL 的 JNI 通道
   （`com.musicbox.tls.TlsSocket`），带 SNI，握手成功后再按 Content-Length / chunked 解析响应。
2. **音频播放**：`net/LocalProxy.java` 在本机 `127.0.0.1` 开一个回环 HTTP 代理，
   把 `http://127.0.0.1:port/p/xxx` 交给 MediaPlayer，代理内部用 wolfSSL 去上游拉流，
   并原样转发 `Range` 请求与 `206 Partial Content`，所以拖动进度条正常。
3. **下载**：`util/Downloader.java` 同样是流式读取 wolfSSL 通道，边下边写文件。

> ⚠️ 安全提示：按项目约定，证书校验已关闭（`WOLFSSL_VERIFY_NONE`），
> 无法防御中间人攻击，仅适用于自用测试。若要上线，请改为加载 CA 并开启校验。

---

## 三、目录结构

```
MusicBox/
├─ build.gradle / settings.gradle / gradle.properties
├─ app/
│  ├─ build.gradle                    # compileSdk 30 / minSdk 8 / targetSdk 23
│  └─ src/main/
│     ├─ AndroidManifest.xml
│     ├─ jni/
│     │  ├─ tls_jni.c                 # wolfSSL 的 JNI 封装（connect/read/write/close）
│     │  └─ user_settings.h           # wolfSSL 最小化编译配置
│     ├─ jniLibs/armeabi/
│     │  └─ libmusictls.so            # 预编译的 wolfSSL + JNI（ARMv5TE）
│     ├─ java/com/musicbox/
│     │  ├─ MainActivity.java         # 搜索、音源勾选、结果列表
│     │  ├─ PlayerActivity.java       # 播放器 + 歌词
│     │  ├─ SettingsActivity.java     # 关于 + 可选网易云 Cookie
│     │  ├─ PlaybackService.java      # 前台服务、MediaPlayer、回环代理接入
│     │  ├─ api/                      # NeteaseApi / KugouApi / QqApi（直连接口）
│     │  ├─ model/                    # Song、LyricLine
│     │  ├─ net/                      # RawHttp（自写 HTTP）、LocalProxy、Http、Json
│     │  ├─ tls/TlsSocket.java        # wolfSSL native 方法声明
│     │  ├─ source/                   # MusicSource + 四个实现 + 注册表 + 并行搜索
│     │  ├─ lyric/LrcParser.java
│     │  ├─ ui/SongAdapter.java
│     │  └─ util/                     # Crypto、Prefs、B64、Ui、Downloader
│     └─ res/
```

---

## 四、各源接口要点

### 网易云

- 域名 `https://music.163.com`，接口 `/weapi/search/get`、`/weapi/song/enhance/player/url/v1`、`/weapi/song/lyric`。
- 加密：`params = base64(AES-CBC(AES-CBC(JSON, presetKey, iv), secretKey, iv))`，`encSecKey = hex(RSA-NoPad(reverse(secretKey)))`。实现见 `util/Crypto.java`。
- 匿名访问只能拿到免费歌曲地址；VIP 歌曲会返回空地址。可在「设置」里填入会员 Cookie（含 `MUSIC_U`）提升可用范围。

### 酷狗

- 搜索/歌词：`https://gateway.kugou.com/v2/search/song`、`https://lyrics.kugou.com/v1/search|download`。
- 签名：`MD5(盐 + 按 key 排序的 "k=v" 拼接 + 请求体 + 盐)`，盐为 `OIlwieks28dk2k092lksi2UIkp`。
- 播放地址：`https://m.kugou.com/app/i/getSongInfo.php?cmd=playInfo&hash=...`，付费曲返回空地址与「需要付费」提示。
- 设备标识（guid/mid/dfid）首次生成后保存在本地，保证签名稳定。

### QQ 音乐

- 搜索与播放地址都 POST 到 `https://u.y.qq.com/cgi-bin/musicu.fcg`：
  - 搜索 `music.search.SearchCgiService / DoSearchForQQMusicDesktop`
  - 播放 `vkey.GetVkeyServer / CgiGetVkey`，文件名模板 `M500{mid}{mid}.mp3`，取 `sip[0] + purl`
- 歌词：`https://i.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg`（`nobase64=1`）。
- 无版权/VIP 歌曲 `purl` 为空，界面会提示可能需要 VIP。

---

## 五、编译原生库（只需一次）

工具链：NDK **r10e**（最后一个同时支持 `armeabi` 与 `android-8` 的版本），
系统里没有 Gradle 时也可以直接用命令行交叉编译。

```bash
# 1) 准备 wolfSSL 源码（v5.7.4-stable）并解压到 wolfssl-5.7.4-stable/
# 2) 编译（sysroot 用 NDK 的 platforms/android-8/arch-arm）
GCC=$NDK/toolchains/arm-linux-androideabi-4.9/prebuilt/windows-x86_64/bin/arm-linux-androideabi-gcc
SYSROOT=$NDK/platforms/android-8/arch-arm
CFLAGS="-Os -fPIC -ffunction-sections -fdata-sections -DWOLFSSL_USER_SETTINGS -I. -I../app/src/main/jni --sysroot=$SYSROOT"

# 分别编译 wolfssl/src/*.c、wolfcrypt/src/*.c 与 tls_jni.c，然后：
$GCC -shared -Wl,-soname,libmusictls.so -Wl,--gc-sections \
     -o app/src/main/jniLibs/armeabi/libmusictls.so *.o -lm --sysroot=$SYSROOT
```

编译配置见 `app/src/main/jni/user_settings.h`：只启用 TLS 1.2 客户端所需的
RSA/ECC、AES-GCM/CBC、SHA-256/384、HASHDRBG、SNI，关闭 TLS 1.3 与文件系统支持。

---

## 六、构建 APK

```bash
adb install -r MusicBox-debug.apk
```

没有 Gradle 时的手工流程（aapt2 → javac → d8 → 压入 dex/so → zipalign → apksigner）：

```
aapt2 compile --dir app/src/main/res -o res.zip
aapt2 link -o base.apk -I android.jar --manifest app/src/main/AndroidManifest.xml \
      --java gen --min-sdk-version 8 --target-sdk-version 23 res.zip
javac -source 1.7 -target 1.7 -bootclasspath android.jar -d classes @sources.txt
d8 --release --min-api 8 --lib android.jar --output dex classes/**/*.class
# 把 classes.dex 与 lib/armeabi/libmusictls.so 压入 base.apk → zipalign -p 4 → apksigner
```

用 Android Studio 打开 `MusicBox` 目录也可直接 Run。

### 使用方式

1. 打开 App，勾选音源，输入关键词搜索；状态行显示每个源的结果数或失败原因。
2. 点击条目播放并进入播放器；长按可播放 / 下载歌曲 / 查看歌词 / 下载歌词。
3. 设置页可填入网易云会员 Cookie（可选）。
4. 下载文件位于 `/sdcard/Music/MusicBox/`（Android 6+ 首次下载会申请存储权限）。

---

## 七、已知限制

- **仅 armeabi**：只打包了 ARMv5TE 的 `libmusictls.so`，x86 / 64 位专用设备无法加载原生 TLS。
- **证书不校验**：见第二节的安全提示。
- **版权/VIP**：各家大量歌曲无免费播放地址，界面会给出明确提示，属正常现象。
- **接口随时可能变更**：逆向接口无稳定性承诺；若某源整体失败，优先检查其接口字段是否调整（`net/Json.java` 已做多候选字段与深度遍历容错）。
- **汽水未接入**：见第一节。
- **老系统限制**：API 8 上没有 `String.isEmpty`、`Arrays.copyOf`、`android.util.Base64` 等，代码里已全部改用自写实现。

---

## 八、验证情况

- `Crypto` 与独立实现（.NET）对拍通过：MD5、AES-CBC 双层 `params`、RSA `encSecKey` 完全一致。
- 三源接口在开发环境实际请求通过：网易云搜索/免费曲播放地址/歌词；酷狗搜索/播放地址/歌词；QQ 搜索/免费曲 `purl`/歌词。
- `libmusictls.so` 编译通过，JNI 符号导出正确；`aapt2`、`javac`、`d8 --min-api 8`、`zipalign`、`apksigner` 全流程通过，`minSdkVersion 8`。
- 未做老版本真机长时间播放测试；实际可用性还取决于设备网络与平台当前策略。
