# TurboDL for Android

基于 TurboDL SDK 的 Android 下载器，界面参照 [FluxDown](https://github.com/zerx-lab/FluxDown) 的设计语言（冷灰玻璃卡、大标题、胶囊筛选、分类色点）。

## 已实现

**引擎（HTTP 路径）**
- HTTP/HTTPS 多连接分段下载、动态分段、尾部加速、重叠合并
- 全局限速、自适应并发、连接预热、慢启动
- 断点续传、失败重试、暂停/恢复/取消
- 任务持久化（重启恢复历史）、前台服务通知
- 代理（HTTP/SOCKS）、DNS（系统/静态 hosts/DoH）、TLS 信任策略
- 50 项引擎参数可视化设置

**插件**
- HLS（`.m3u8`，含 AES-128 分段解密）
- 平台解析器（微博 / 小红书 / Pixiv）
- JavaScript 插件加载器

**应用功能**
- RSS 订阅：抓取、关键词过滤、guid 去重、前台定时抓取、自动入队
- 剧集分组：同一部剧的多集折叠（`Show.S01E02`、`剧名第05话`、`Show - 05`）
- 按状态/分类筛选、搜索、批量导出 TXT
- 接收浏览器链接与系统分享

## Native 引擎（Android arm64）

上游 TurboDL 的 C++20 引擎可以交叉编译到 Android arm64-v8a，静态链接全部依赖，
产物只有 bionic 系统库依赖。构建脚本与实测数据见 [`android-native/`](android-native/)。

引擎层能力（在 x86_64 上编译上游引擎、跑上游 12 套官方测试 137 项全部通过）：

| 能力 | 协议/依赖 | 状态 |
|---|---|---|
| HTTP/1.1、HTTP/2、HTTP/3 (QUIC) | curl 8.20 全组件 | 可用 |
| FTP、SFTP | curl 8.20 全组件 | 可用 |
| HLS（含 AES-128、byte-range） | 引擎内建 + FFmpeg | 可用 |
| DASH（MPD 解析 + 分段） | pugixml + FFmpeg | 可用 |
| BitTorrent / magnet | libtorrent-rasterbar 2.0.14 + Boost | 可用 |
| Metalink | pugixml | 可用 |
| eD2K（经 HTTP 网关） | 引擎内建 | 可用 |
| 局部修复 `repair` | 引擎内建 | 可用 |

`ed2k`（原生 Kad 网络）在上游 `src/capabilities.cpp` 中硬编码为 `false`，是上游未实现项。

**当前限制**：native 引擎尚未接入 `app` 的下载路径，App 仍在用 Kotlin 的
`turbodl-core`（HTTP 路径）。`.so` 已完成静态核验（ELF 架构、依赖、JNI 符号、16 KiB 对齐），
但没有在真机上加载运行过。

桌面端服务类能力（浏览器扩展、REST/OpenAPI、aria2 JSON-RPC、MCP server、FluxCloud、
CDN 加速、yt-dlp 托管）不适用于单机 App 架构。

## 构建

```bash
# 需要 JDK 17 + Android SDK（compileSdk 36）
./gradlew :app:assembleDebug
```

| 项 | 版本 |
|---|---|
| AGP | 8.7.3 |
| Kotlin | 2.0.21 |
| compileSdk | 36 |
| minSdk | 26 |
| targetSdk | 34 |

## 模块

```
app/                    UI 与业务（MainActivity / DownloadManager / Rss* / SeriesTitle）
turbodl-core/           下载引擎
turbo-plugin-runtime/   插件运行时
turbo-plugin-hls/       HLS 后端（含 AES-128）
turbo-plugin-parser/    平台解析器
turbo-plugin-js/        JS 插件加载器
turbo-plugin-bootstrap/ 引擎装配
```

## 说明

- 剧集标题识别移植自 FluxDown `series_title.rs`，行为与官方 fixture 一致（45 个用例全通过）
- RSS 解析逻辑抽为纯 JVM 的 `RssParser`，20 个断言覆盖 RSS 2.0 / Atom / 过滤规则
