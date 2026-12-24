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

## 未实现

以下能力依赖 native 引擎（`native/engine`，CMake 开关默认 OFF，需交叉编译 arm64）：

| 能力 | 依赖 | 状态 |
|---|---|---|
| BitTorrent / magnet / DHT / UPnP | libtorrent-rasterbar ≥ 2.0 + Boost + libcurl 8.2 | 未编译 |
| DASH（MPD 解析 + 分段下载） | pugixml + curl_url | 未开始 |
| DASH 双轨合成 MP4 | 静态 FFmpeg | 未开始 |
| eD2K / Kad | 同上 native 引擎 | 未编译 |
| FTP / SFTP | libcurl 全组件 | 未编译 |

桌面端服务类能力（浏览器扩展、REST/OpenAPI、aria2 JSON-RPC、MCP server、FluxCloud、CDN 加速、yt-dlp 托管）不适用于单机 App 架构。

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
