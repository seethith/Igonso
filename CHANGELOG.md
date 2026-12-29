# Changelog

## Unreleased (Overhaul)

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
