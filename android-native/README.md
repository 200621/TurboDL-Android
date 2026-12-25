# TurboDL native engine for Android

把上游 [`jiayuxuan123/TurboDL`](https://github.com/jiayuxuan123/TurboDL) 的 C++20 native 引擎
交叉编译成 Android arm64-v8a 的 `libturbodl_engine.so`，供 `app` 的 JNI 路径加载。

上游 `native/README.md` 说 Android 走 "Kotlin/ART engine" 路线，但引擎源码本身是平台中立的，
只依赖 curl / SQLite / pugixml / libtorrent / FFmpeg。本目录是把这条交叉编译链固化下来。

## 产物

| 项 | 值 |
|---|---|
| `jniLibs/arm64-v8a/libturbodl_engine.so` | 27,208,672 B（strip 后） |
| ELF | ELF64 AArch64, DYN |
| `NEEDED` | 仅 `libz` `libdl` `libm` `libc`（其余全部静态链接） |
| JNI 导出符号 | 22 个 `Java_dev_turbodl_nativebridge_NativeBridge_*` |
| LOAD 段对齐 | `0x4000`（16 KiB，满足 Android 15 要求） |
| CLI | `tdl-vnext`，aarch64 PIE，`/system/bin/linker64`，for Android 24 |

## 引擎能力（`tdl-vnext --capabilities` 实测）

33 项 `true`，含 `http` `https` `ftp` `sftp` `http2_compiled` `http3_compiled`
`bittorrent` `magnet` `hls` `dash` `metalink` `parallel_ranges` `adaptive_concurrency`
`sqlite_checkpoints` `partial_file_repair` 等。

两项 `false`，都是上游设计如此，不是本构建缺项：

- `parity_verified` — 上游标记为未完成与参考实现的对比验证。
- `ed2k` — `src/capabilities.cpp` 里硬编码 `false`。ED2K 的实际路径是
  `--ed2k LINK HTTP_URL`（经 HTTP 网关），对应能力位是 `ed2k_http`，该项为 `true`。

## 依赖

全部从发行版源码包自编（`apt-get source`），静态链接进最终 `.so`：

| 组件 | 版本 |
|---|---|
| OpenSSL | 4.0.3 |
| nghttp2 | 1.70.0 |
| nghttp3 | 1.17.0 |
| ngtcp2 | 1.24.0（+ crypto-ossl） |
| libssh2 | 1.11.1 |
| pugixml | 1.16 |
| SQLite | 3.53.4（amalgamation） |
| libtorrent-rasterbar | 2.0.14 |
| Boost | 1.90.0（仅头文件） |
| FFmpeg | 8.1.2 |
| curl | 8.20.0（HTTP/2 + HTTP/3 + HTTPS + FTP + SFTP） |

curl 用 `TD_REQUIRE_FULL_TRANSPORT=ON` 构建，脚本会校验 `CURLConfig.cmake` 里五项能力齐全才继续。

## 构建

```bash
export ENGINE_SRC=/path/to/TurboDL/native/engine
./build-android-native.sh /path/to/apt-source-dir /path/to/ndk arm64-v8a ./out
```

前置条件写在脚本头部。脚本分三段：传输层依赖 → 媒体依赖 → 引擎本体，产物落到
`out/jniLibs/arm64-v8a/`。

## 三处平台适配

这些改动只在构建期生效，不触碰引擎的协议实现逻辑：

1. **OpenSSL `secure_getenv`** — OpenSSL 4.x 的 `crypto/fips_mode.c` 直接调用 glibc 的
   `secure_getenv`，bionic 没有该符号。脚本改写为 OpenSSL 自带的 `ossl_safe_getenv`
   （`crypto/getenv.c` 里对非 glibc 平台已回退到 `getenv`），并补上 `internal/cryptlib.h`
   声明。上游 Android 脚本用 LibreSSL 绕开这一点，本脚本选择保留 OpenSSL 以对齐上游
   `build-android.ps1` 的 `TD_CRYPTO_ROOT` 约定。
2. **`std::aligned_alloc`** — bionic API 24 缺失，Boost.Asio 的特性探测会误判。
   加 `-DBOOST_ASIO_DISABLE_STD_ALIGNED_ALLOC=1 -DBOOST_ASIO_HAS_BOOST_ALIGN=1`
   让它走 `BOOST_ALIGN` 路径。
3. **链接行补库** — curl 的静态归档不含 `libngtcp2_crypto_ossl`，FFmpeg 的
   `swresample` 也不在上游 `TD_*` 组件枚举里，两者都需显式追加。

另外两处是上游脚本的已知限制：Boost 的 Debian 源码包是 `libs/*/include/boost` 分散布局，
需要拼成扁平 `boost/`；FFmpeg 8.x 已移除 `--disable-postproc`，也不接受 `--objcopy`。

## 验证状态

**已验证（在 x86_64 Linux 上编译上游引擎，跑上游官方测试）**

上游 `native/engine/tests` 共 12 套 137 项全部通过：

```
test_engine.py            69    test_media.py              15
test_contracts.py          4    test_http_versions.py       4
test_cli.py                6    test_protocols.py           3
test_repair.py             5    test_source_credentials.py  3
test_mirrors.py            5    test_ed2k_peer.py           3
test_metalink.py           8    test_jni.py                 3
test_torrent.py           11    test_torrent_jni.py         1
```

其中 BitTorrent 用上游 `td-torrent-fixture` + `td_torrent_connect_peer` 直连 peer 的方式，
覆盖 torrent 逐字节一致、magnet 元数据获取、多文件选择性下载、续传重校验、取消释放资源。

**未验证：Android `.so` 没有在真机或模拟器上加载运行过。** 目前只做了静态核验
（ELF 架构、`NEEDED`、JNI 符号导出、16 KiB 对齐）。本机构建了 `--version` 级别的
qemu 冒烟尝试，因 qemu 无法解析 bionic 的 `/system/bin/linker64` 路径而放弃。

## 测试环境备忘

跑上游测试套件时除了 `TD_ENGINE_LIBRARY` 还需要：

- `TD_JAVA_HOME` + `TD_JAVA_CLASSES`（先 `javac` 编译
  `turbodl-native` 的 `NativeBridge.java` / `NativeSnapshot.java` 和
  `tests/Native*.java` 到同一个 class 目录）
- `TD_MEDIA_FIXTURE` + `TD_MEDIA_TEST_ROOT`（先 `ninja td-media-fixture`）
- `TD_TORRENT_FIXTURE`（先 `ninja td-torrent-fixture`）
- `TD_HTTP_TEST_ROOT`

`test_repair.py` 和 `test_jni.py` 里有硬编码的 `.exe` 后缀，Linux 上需要建软链。

用 `--allow-loopback-fixture` 才能在本地 fixture 上测；不加时引擎的 SSRF 防护会拒绝
`127.0.0.1`。这属于预期行为。

`repair` 只支持尾部截断和零填充空洞两类修复。中间字节被覆写属于内容损坏，
上游 `test_corrupted_head_aborts_without_modifying_local_file` 要求此时不动本地文件。
