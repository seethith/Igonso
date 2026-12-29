# Igonso

纯黑无界 OLED **E-Hentai / ExHentai** 高性能客户端（Android 主力优先，后端核心 `:eh-core` 纯 JVM 零 Android 依赖，随时可复用至 `:desktop`）。

## 核心特性

- **A/B 双通道分流与抗干扰传输层**：控制面（主站 HTML / `api.php` / 封面）与数据面（全球 `*.hath.network` 图片节点）彻底隔离，支持「全直连 DoH / 自定义 Hosts」「控制面代理 + H@H 图片直连分流」「全代理」一键切换；代理模式严格禁用本地 DoH 防 DNS 泄漏，无 SNI 直连仍执行严格 CA 与 RFC 6125 证书主机名校验。
- **混合协议引擎与配额保护**：`gdata` 批量元数据补全 + `showkey`/`showpage` 极简 JSON 单页解析 + HTML 自动降级；内置全局 509 配额耗尽与 IP Ban 熔断器，自动暂停后台下载与预取，避免无效请求浪费配额。
- **三段式阅读器管线**：可见页与预取优先级隔离、在途去重提权、`Body-Stall` 慢速熔断自动 `nl` 换线、`HathNodeHealthRegistry` 节点速度画像与冷却；支持长按/设置显式加载官方原图（消耗配额前明确标注）、按画廊记忆阅读方向、双页跨页重锚定、缩放长条阻尼以及带白边裁剪的 HD 局部区域瓦片解码。
- **原子持久化与 Keystore 硬件加密**：业务数据拆分至独立原子 JSON 文件（`filesDir/store/*.json`，`kotlinx.serialization`），账号登录凭据默认使用 Android Keystore AES-256-GCM 加密存储（旧版明文自动无损升级），并默认屏蔽系统云备份与跨机迁移。
- **纯黑 OLED 交互与隐私保护**：5 套纯黑 OLED 强调色板、骨架屏加载、卡片收藏/离线/进度角标、双向收藏同步、中文标签 60,000+ 词库与一键 `- 排除`、官方以图搜本、Fail-Closed 生物识别隐私锁（拦截后台外部深链）与 Release 开发测试台 5 连点门控。

## 构建与本地验证

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 21)

# 1. 运行 :eh-core 纯 JVM 引擎单元测试与 MockWebServer 测试
./gradlew :eh-core:test

# 2. 运行 Android 本地单元测试（存储迁移、安全加密、路由状态恢复等）
./gradlew :app:testDebugUnitTest

# 3. 编译 Android 仪器测试（不自动连接真机）
./gradlew :app:compileDebugAndroidTestKotlin

# 4. 构建 Debug / R8 Release APK
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease
```
