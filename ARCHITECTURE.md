# Igonso 架构说明

项目采用多模块结构，保持后端引擎纯 JVM 跨端复用：

- `:eh-core`：纯 JVM E-Hentai / ExHentai 高性能引擎（零 Android 依赖），包含：
  - `model/`：不可变领域模型（`GallerySummary`、`GalleryDetail`、`PageTokenEntry`、`ResolvedPageSource`、`ImageLimits`、`SpriteRegion`、`EhAuthCookie`、`EhNetworkConfig`）
  - `network/`：DoH 线协议解析与缓存（`DohPacketParser`、`DohServer`、`EhDohDns`）、A/B 双通道传输器（`EhDualChannelTransport`）、H@H 节点健康与冷却注册表（`HathNodeHealthRegistry`）、Cookie 管理（`EhCookieJar`）
  - `protocol/`：URL 构造（`EhUrlBuilder`）、高鲁棒 HTML/雪碧图解析（`EhHtmlParser`）、混合 API 客户端（`EhApiClient`：`gdata` + `showkey`/`showpage` + HTML 自动降级 + `home.php` 配额）
  - `pipeline/`：配额友好三段式拉图管线（`EhDynamicLimiter`、`EhNetworkScheduler`、`EhInFlightRegistry`、`EhBodyStallFetcher`、`EhReaderPipeline`）
  - `tags/`：EhTagTranslation 中文标签翻译与前缀/模糊联想引擎（`EhTagTranslator`）
- `:app`：Android 主力客户端（纯黑无界 OLED + 5 套强调色 + 首页/搜索/详情/沉浸阅读器/网络诊断测试实验室），增量沿用 L1–L4 单向依赖约定。
- `:desktop`（预留阶段）：后续直接依赖 `:eh-core`，无需重写任何网络或解析逻辑。
