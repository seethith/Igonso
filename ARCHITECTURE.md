# Igonso 架构说明

项目采用双模块分层架构，严格保持后端核心纯 JVM 跨端复用（`:eh-core` 零 `android.*` 依赖）：

## 1. `:eh-core`（纯 JVM E-Hentai / ExHentai 引擎）

- `model/`：不可变领域模型（`GallerySummary`、`GalleryDetail`、`PageTokenEntry`、`ResolvedPageSource`、`ImageLimits`、`SpriteRegion`、`EhAuthCookie`、`EhNetworkConfig`）
- `network/`：
  - `DohPacketParser` / `DohServer` / `EhDohDns`：RFC 8484 DoH 线协议、有界缓存与 `NXDOMAIN` 隔离熔断
  - `EhBuiltinHosts` / `EhDirectSslSocketFactory` / `EhMultiIpRacer` / `EhDirectMatrixProber`：内置权威直连池 + 经系统 CA & RFC 6125 SAN 强校验的动态 IP 自愈覆盖层、无 SNI 直连 TLS 与控制面安全竞速
  - `EhDualChannelTransport`：A/B 控制面与 H@H 数据面物理隔离、HTTP/SYSTEM 代理 `Dns.SYSTEM` 防泄漏、SOCKS5 代理本地/LAN 域名隔离与防污染 DoH 解析、配置切换清理旧 `Dispatcher`
  - `HathNodeHealthRegistry`：H@H 节点 EWMA 测速画像与按集群/节点 ID 冷却
  - `EhCookieJar`：线程安全 Cookie 同步与 `forums.e-hentai.org` 隔离桶
- `protocol/`：
  - `EhUrlBuilder`：表/里站动态 URL、反查端点及多词排除标签引号转义
  - `EhHtmlParser`：高鲁棒 HTML/雪碧图/列表收藏槽位/509s/限流解析
  - `EhApiClient`：`gdata` 批量限速、`showkey`/`showpage` 混合解析、阻塞页先验拦截与显式原图下载
- `pipeline/`：`EhDynamicLimiter`、`EhNetworkScheduler`（支持 `PREFETCH -> VISIBLE` 提权即时唤醒）、`EhInFlightRegistry`、`EhBodyStallFetcher`、`EhReaderPipeline`（全局 509/IP Ban 熔断、按画廊有界缓存、显式 `loadOriginPage()`）
- `tags/`：`EhTagTranslator`（有界 Top-K 联想与防御性 JSON 解析）、`EhCommentFilter`

## 2. `:app`（Android Jetpack Compose 客户端）

- `data/`：
  - `store/AtomicJsonFileStore.kt`、`StoreSchemas.kt`：基于 `kotlinx.serialization` 的独立原子 JSON 文件存储（写临时文件 + `fsync` + `.bak` 滚动兜底 + 原子替换，覆盖配置/历史/进度/书签/动态 IP 池/离线书架索引与详情）
  - `store/EncryptedCookieStore.kt`：原生 Android Keystore AES-256-GCM 凭据加密（支持从旧版 SharedPreferences 无损升级）
  - `RefCountedLruPool.kt`：纯 JVM 可测的引用计数 LRU 资源池，保证 `BitmapRegionDecoder` 在驱逐与 `onTrimMemory()` 时安全延迟释放
  - `IgonsoSettingsStore.kt`：配置/历史/独立阅读进度/书签/屏蔽标签/按画廊阅读模式/浏览快照与 schemaVersion=2 备份导入导出
  - `IgonsoEngine.kt`：全局引擎装配、`NetworkCallback` 网络变更感知、4 路引用计数区域解码器池、动态直连 IP 池持久化（`store/dynamic_ip_pool.json`）与 509 联动下载暂停
  - `IgonsoDownloadManager.kt` & `IgonsoDownloadService.kt`：全局双任务并发信号量、原子化 `index.json`/`detail.json` 与旧 Gson 无损迁移、509/IP Ban 自动暂停、CBZ 导入导出与 Android 15+ `onTimeout` 安全退场
- `platform/AndroidMediaActions.kt`：相册保存、系统分享与剪贴板等平台操作隔离
- `ui/viewmodel/`：
  - `IgonsoUiStates.kt`：`@Immutable` 状态模型
  - `BrowseSearchDelegate`、`DetailDelegate`、`ReaderDelegate`、`LibraryAccountDelegate`、`DiagnosticsDelegate`：按领域拆分的单一职责状态委托
  - `IgonsoController.kt`：对外统一门面与跨页面状态同步（收藏/阅读进度/账号切换）
- `MainActivity.kt`：`IgonsoAppViewModel` + `SavedStateHandle` + `IgonsoRouteSerializer`（进程被杀自动恢复路由与阅读器）、Fail-Closed 生物识别隐私锁（锁定态延迟消费深链）、平滑转场动效
- `ui/components/IgonsoChrome.kt` & `ui/screens/`：纯黑 OLED 设计系统（`IgonsoGalleryCard`、`IgonsoGallerySkeletonGrid`、`igonsoTextFieldColors`）与全站 10 个页面（其中阅读器拆分为 `ReaderScreen.kt` 与 `ui/screens/reader/` 下 4 个职责子模块）

## 3. `:desktop`（预留扩展）

直接依赖 `:eh-core`，无需重写网络、协议解析或拉图管线。
