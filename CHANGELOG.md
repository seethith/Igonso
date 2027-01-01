# Changelog

## v1.3.0 (2027-01-01)

大版本交互与视觉质感全面跃升（Hitonsee 纯黑 OLED 物理动效对齐 + 120Hz 性能重构 + 多引擎识图工作台 + 应用内检查更新）。

### 交互架构、动效与 120Hz 渲染优化
- **全出血 OLED 顶栏与双模式轮盘手势**：探索页与收藏页实现随滚动联动的丝滑全出血隐藏顶栏/底栏，探索页新增边缘右滑双层扇形轮盘（支持 `发现` 频道与 `书签` 快速切换，内置中心防溢出缩写与无框右上角 HUD），收藏页新增卡片堆叠式收藏夹切换器（`FavoritesFolderDeck`）。
- **1:1 Cover-Hero 飞入/退场与全链路丝滑转场**：重构详情页卡片飞入/退场动效与顶部下拉关闭手势（禁用底部上拉防预览误触），持久化常驻底层 `MainTabs` 实现 0ms 零重建返回；消除 `Detail → Reader / GalleryList` 深度切换时的首页穿透闪屏、二级页状态栏边缘透黑、以及进阅读器首帧系统栏隐藏重排卡顿；用后台预模糊 12 KB 氛围图取代逐帧 GPU `Modifier.blur()`，大幅降低转场帧耗时。
- **列表与封面加载加速**：移除画廊卡片 `BoxWithConstraints` 与主线程磁盘缓存检测，隔离滚动态与底栏/轮盘重组作用域；`ehgt` 封面通道接入多 IP 竞速与智能并发预热，解决详情/雪碧图已加载但首页封面迟缓的问题。

### 详情页、我的页面与全局过滤体验精修
- **详情页与我的页面视觉对齐**：详情页精简顶栏与中段操作按钮（收藏按钮直接展示当前收藏夹名），重构右侧信息为上下与封面齐平的均匀纵排布局（评分/收藏分两行、分类与紧凑大小同行、页数独立行）；个人中心按钮尺寸、图标容器与菜单行高全面对齐，新增「关于与检查更新」页面（`AboutUpdateScreen` + GitHub Releases 自动/手动检查更新）；阅读器顶栏移除冗余页码显示。
- **全局屏蔽零漏网**：修复热门与榜单页因部分条目未携带完整标签导致全局屏蔽词（如 `纯男性` / `male:males only`）漏网的问题，接入按需 `gdata` 批量补全与详情页回填缓存。

### 官方以图搜本修复 + 内置多引擎识图工作台
- **救活免代理官方以图搜本**：为 `upld.e-hentai.org` 与 `upld.exhentai.org` 补齐独立直连 IP 池并开放无 SNI TLS；升级 `searchByImage` 为「长超时上传截获 302 `f_shash` + `multiIpRacer` 多 IP 竞速拉取结果」两段式管线，支持结果翻页与服务端错误透出；放宽 5 MB 原图无损直传保留精确 SHA-1 哈希，新增「含已删除画廊 (`fs_exp`)」开关。
- **新增内置多引擎识图工作台（`ImageSearchWorkbenchScreen`）**：站内一键切换 **搜图Bot酱 (`soutubot.moe`)**、**SauceNAO**、**Yandex**、**Ascii2D**、**IQDB**；支持待搜图片自动暂存并直接注入网页上传（切换引擎免重复翻相册），自动拦截 `e-hentai.org/g/...` 与 `exhentai.org/g/...` 链接原生打开，并支持选中文案/剪贴板一键桥接站内搜本。

## v1.0.1 (2026-12-31)

- **修复右侧快速滚动条偶发冻死不动的问题**：
  - `HitonseeLazyGridFastScrollOverlay` 改用 `pointerInput(Unit)` + `rememberUpdatedState(travelPx)` + `try ... finally { isDragging = false }` 与 `DisposableEffect` 退场兜底，彻底根治手势被打断或轨道高度变化重启协程导致 `isDragging` 永久卡死为 `true`、滚动条完全不跟随列表滑动的问题；
  - 探索、收藏、订阅、二级列表与历史记录 5 处全部传入精确列数 `columns`，测量行高时严格过滤顶部 Header 与底部全宽加载/重试 Footer，防止行高与列数缓存被污染；
  - 使用 `derivedStateOf` 稳定驱动 GPU `graphicsLayer { translationY }`，保持 120Hz 零重组且每帧实时跟手。

## v1.0.0 (2026-12-31)

首个正式稳定版（Android 11+，100 项纯 JVM 与 Android 单元测试全绿，R8 精简签名发布）。

### 核心网络、协议与免代理直连优化
- **A/B 双通道与无 SNI 直连完善**：`hathClient` 与 `EhMultiIpRacer` 全链路接入无 SNI 直连（支持官方 3 段 `*.hath.network` 与 `EhHathPolicy.DISABLED` 官方源站）及严格 CA / RFC 6125 SAN 校验；全量明文拦截器升级为 OkHttp `addNetworkInterceptor` 并禁止控制面与 WebDAV 的 HTTPS→HTTP 降级重定向；`EhCookieJar` 强约束仅 HTTPS 注入登录凭据（豁免本地回环测试）。
- **官方 `uconfig.php` 一键免代理加速**：支持在网络实验室与阅读器卡顿轻提示中一键原子提交（单次 GET+POST）切换官方「仅 443 端口（`DEFAULT_PORT_ONLY`）+ 1280px / 980px 重采样分辨率」，0 GP 消耗、单页随时支持长按查看原图。
- **三段式阅读管线与 Body-Stall 深度打磨**：
  - 修复 `DIRECT_DOH` 下前台加载误杀已收到 HTTP 200 正文流式预取的问题，并在前台空闲后自动恢复被挂起的预取；
  - 修正 `PREFETCH -> VISIBLE` 延迟竞速计时起点（拿到 permit 发起请求后计时），杜绝 0ms 误抢跑双倍烧配额；
  - 升级 Body-Stall 为「2.5s 零字节僵尸快切 + 1.2s 滑动窗口瞬时速率 + `ETA ≤ 6.5s` 剩余时间保护 + 443/野端口差异化超时」；
  - 新增倒翻方向感知预取、200ms 快速连翻防抖、部分离线画廊预取跳过网络直接复用本地已下载页、活跃解码文件磁盘缓存淘汰保护，以及内存访问时间戳 LRU（彻底根治 60s `setLastModified` 击穿全部三级 RAM 缓存）。
- **防封 IP 与 DNS 并发加固**：消除 `resolvePageSource` 失败时的重复 `showpage` 放大并直接透传限流异常；`fetchGDataBatch` 增加全局 4s 限速锁并在收到封禁/限速 `error` 时立刻中止；`probeExHentaiAccess` 不再把短暂 `5xx/429` 误判为 Sad Panda 清空有效 `igneous`；`EhDohDns` H@H 150ms 系统 DNS / DoH 竞速并入单飞去重锁并改用有界线程池、拆分 `preferIpv6` 独立 `AAAA` 池消除死锁；`EhDohProber` 探针彻底关闭临时 DNS 池杜绝线程泄漏。

### 内容过滤、双语标签与云端 MyTags
- **统一中英双语过滤引擎（`EhGalleryFilter`）**：彻底修复带空格多词屏蔽词（如 `male:"males only$"`）引号清洗失效导致热门页漏网的问题；全入口统一本地二次兜底（热门 / 最新 / 总榜 / 订阅 / 翻页 / 冷启动快照 / 二级列表）并支持详情页屏蔽即时剔除；总榜 `TOPLIST` 无标签条目按需调用免费官方 `gdata` 批量补全标签再精准过滤（0 Image Limits 消耗）。
- **6 万词库 O(1) 倒排索引 + 云端同步**：`EhTagTranslator` 构建 O(1) 中文/英文倒排表，详情页预编译屏蔽规则消灭主线程卡顿；设置页新增后台双语标签联想与「一键同步屏蔽词到 E 站云端 MyTags（服务端隐藏）」双保险。

### 阅读器体验、离线同步与隐私安全
- **阅读器交互与渲染完善**：解决阅读器跳转二级页返回后永久卡死在恢复页的问题；条漫接入 `showpage` 精确宽高比与雪碧图宽高比双重占位兜底消除 `420dp` 跳动；修复条漫缩放触顶/触底可达性与横向惯性、双页末页结束卡片、条漫长按按坐标精确命中页码、白边裁剪 HD 局部瓦片坐标与取消旧任务覆写新加载状态等竞态问题；实时展示单页下载进度条与 KB/s 速率。
- **WebDAV / SAF / 后台下载 / 隐私锁加固**：支持局域网 NAS / Alist WebDAV 双向同步（Keystore 加密配置 + 不可变快照落盘防并发崩溃）；SAF 恢复自动识别 `_${gid}` 防整库重复导入；后台下载服务退出先取消监听杜绝幽灵常驻通知；`MainActivity.onNewIntent` 先执行超时上锁判定堵死后台外部深链/分享绕过；支持系统分享以图搜本与 4 套图标伪装；正式接入环境变量驱动的 Release V1/V2/V3 签名与 GitHub Actions 自动发版流水线。

## v0.5.2 (2026-12-29)

- **条漫解码池并发安全根治**：新增纯 JVM 可测的引用计数 LRU 池 `RefCountedLruPool`，`BitmapRegionDecoder` 在驱逐与 `onTrimMemory()` 时若仍有线程在解码则自动延迟至 `lease.close()` 后安全 `recycle()`，彻底消除条漫切片偶发白块与原生层隐患。
- **离线书架索引防损坏升级**：`IgonsoDownloadManager` 的 `index.json` 与 `detail.json` 迁入 `AtomicJsonFileStore`（`kotlinx.serialization` + `fd.sync()` + `.bak` 滚动兜底），并支持旧版 Gson 索引无损自动迁移。
- **动态直连 IP 池自愈与 SOCKS5 防污染**：`EhBuiltinHosts` 新增动态 IP 覆盖层（新验证 IP 优先置顶并淘汰最旧项，死节点自愈支持按域名替换），`EhDirectMatrixProber.discoverAndVerifyFreshIps()` 支持静默后台探活（遵守 DoH 开关与熔断状态，仅允许通过系统证书链 + RFC 6125 SAN 校验的新 IP 入池并持久化）；SOCKS5 代理模式自动隔离本地/LAN 代理域名与防污染 DoH 解析。
- **阅读器界面模块化收口**：将 2,603 行 `ReaderScreen.kt` 拆分为 `ReaderScreen.kt`（约 980 行主协调器）与 `ui/screens/reader/` 下 4 个独立职责文件（`ReaderModels` / `ReaderPagerCanvas` / `ReaderWebtoonItems` / `ReaderOverlaysAndSheets`）。

## v0.5.1 (2026-12-29)

### `:eh-core` 后端引擎与协议安全
- **协议与解析修复**：补全 `509s.gif` 检测、列表画廊云端收藏槽位（颜色/图标）解析、`\u00A0` 语言分隔、带空格上传者种子解析、评论换行保留、`prevPagePtoken` 链式提取以及限流异常（`EhRateLimitException`）。
- **网络与代理安全**：代理模式下强制 `Dns.SYSTEM` 彻底消除 DoH DNS 泄漏；`NXDOMAIN` 不再误触发全局 5 分钟 DoH 熔断；`upld.*` 域名移出内置直连/无 SNI 池；禁止对 `exhentai.org` 做控制面多 IP 竞速；配置变更自动清理旧连接池与 `Dispatcher`。
- **拉图管线与配额保护**：新增全局 509 配额耗尽与 IP Ban 熔断回调；健康流（≥256 KB/s 或 ≥50%）跳过无效双路竞速；新增显式 `loadOriginPage()` 原图加载接口；`PREFETCH -> VISIBLE` 提权即时唤醒调度器；有界化元数据与失败缓存，新增上下文切换清理。

### `:app` 架构、持久化与系统安全
- **原子持久化与加密**：新增 `kotlinx.serialization` 原子 JSON 文件存储（`filesDir/store/*.json`）与原生 Android Keystore AES-256-GCM 凭据加密，无损迁移旧版 SharedPreferences；阅读进度独立持久化（清空历史不丢进度）；支持按画廊记忆阅读方向；升级 schemaVersion=2 备份导入导出。
- **状态层重构与进程恢复**：将 3,177 行单体控制器拆分为 `IgonsoUiStates`、`AndroidMediaActions` 与 5 个领域 Delegate；接入 `IgonsoAppViewModel` + `SavedStateHandle` 路由序列化与阅读器会话自动恢复。
- **后台服务与安全加固**：实现 Android 15+ `IgonsoDownloadService.onTimeout` 安全退场、全局下载并发限制与 509/IP Ban 自动暂停；收紧 `network_security_config.xml` 与 `data_extraction_rules.xml`；WebView 登录白名单与退出彻底清痕；隐私锁改为 Fail-Closed 并在锁定态暂存外部深链。

### 阅读器与全站 OLED UI/UX
- **阅读器增强**：长按与设置面板新增显式「加载原图」按钮；动态宽图自动重锚定双页跨页；长条缩放增加 `1/scale` 纵滑阻尼；白边裁剪模式下启用高清局部区域瓦片；顶栏精简化且节点遥测改为可选开关；取消收藏增加防误触确认弹窗。
- **全站视觉与交互**：以 `IgonsoChrome` 替换旧组件并清除所有历史遗留命名；新增骨架屏、卡片收藏心形角标、离线就绪角标与细线进度条；补齐浏览页长按快捷操作、详情页瞬时封面+骨架加载与未登录一键引导、搜索标签补全一键 `- 排除`；Release 包默认隐藏开发测试台（关于页 5 连点解锁）。
