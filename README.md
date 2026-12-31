# Igonso

纯黑无界 OLED **E-Hentai / ExHentai** 高性能客户端（Android 11+ 主力优先；后端核心 `:eh-core` 为 100% 纯 JVM、零 Android 依赖，随时可复用至桌面端）。

## 核心特性

- **A/B 双通道分流与无 SNI 抗干扰传输层**：控制面（主站 HTML / `api.php` / 封面）与数据面（全球 `*.hath.network` 图片节点）彻底隔离，支持「全直连 DoH / 自定义 Hosts」「控制面代理 + H@H 图片直连分流」「全代理」一键切换；全量明文拦截采用 OkHttp Network Interceptor + 禁止控制面与 WebDAV 的 HTTPS→HTTP 降级重定向；无 SNI 直连仍执行严格系统 CA 与 RFC 6125 SAN 校验。
- **官方合规加速与配额保护**：内置官方 `uconfig.php` 一键配置（单次提交切换「仅 443 端口 + 1280px / 980px 重采样画质」，0 GP 消耗、单页随时可长按看原图）；`gdata` 限速批量补全 + `showkey`/`showpage` 极简 JSON 单页解析 + 全局 509 配额 / IP Ban 熔断保护。
- **三段式阅读器管线**：可见页与预取优先级隔离、在途去重提权、不掐断已收响应头的正文预取、空闲自动续拉、倒翻方向感知与快速翻页防抖、`ETA ≤ 6.5s` 保护 + 端口差异化超时的 Body-Stall 看门狗、H@H 三级节点/集群/ClientID 健康画像与切网自愈。
- **中英双语标签过滤与云端 MyTags**：内置 60,000+ 官方中文标签词库 O(1) 倒排索引，热门 / 最新 / 总榜（按需 `gdata` 补全标签）/ 订阅 / 搜索全入口统一屏蔽，支持一键同步本地屏蔽词到 E-Hentai 云端 MyTags（服务端 + 客户端双保险）。
- **专业漫画阅读器与离线管理**：支持条漫 / 单页 / 日漫 / 双页跨页、引用计数 `BitmapRegionDecoder` 高清区域瓦片、白边自动裁剪、`showpage` + 雪碧图双重宽高比无跳动占位、实时下载进度与速率、离线书架与 SAF / CBZ 导入导出、WebDAV 加密同步。
- **隐私与安全**：Android Keystore AES-256-GCM 凭据加密、原子化 `kotlinx.serialization` 存储、Fail-Closed 生物识别隐私锁（拦截后台外部深链与分享）、4 套伪装桌面图标与系统分享以图搜本。

## 本地构建与签名

需要 **Eclipse Temurin JDK 21** 与 Android SDK（在 `local.properties` 配置 `sdk.dir`）：

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 21)

# 1. 运行全量单元测试与编译仪器测试
./gradlew :eh-core:test :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:lintVitalRelease

# 2. 构建 Debug APK
./gradlew :app:assembleDebug

# 3. 构建正式签名 Release APK（通过环境变量传入本机 keystore，密钥不入库）
export IGONSO_RELEASE_STORE_FILE="$HOME/.android/keystores/igonso-release.jks"
export IGONSO_RELEASE_STORE_PASSWORD="<store_password>"
export IGONSO_RELEASE_KEY_ALIAS="igonso_release"
export IGONSO_RELEASE_KEY_PASSWORD="<key_password>"
./gradlew :app:assembleRelease
```
