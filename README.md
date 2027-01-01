# Igonso

基于 **Kotlin + Jetpack Compose (Material 3)** 构建的纯黑 OLED 极简画廊浏览与漫画阅读 Android 客户端（Android 11+）；后端核心 `:eh-core` 采用 100% 纯 JVM 模块化分层设计，零 Android 依赖。

> **免责声明（Disclaimer）**
> 本项目仅为个人用于 Android Jetpack Compose 界面动效、纯黑 OLED 视觉设计与 OkHttp 网络管线架构学习的**免费开源技术项目**。
> - 本软件仅为纯本地客户端，**不提供、不存储、不托管、不分发任何第三方图片或画廊内容**，亦不包含任何代理/翻墙服务；
> - 本项目**永久免费开源，无任何商业化、付费、广告或打赏机制，未设立任何社交交流群组**；
> - 请严格遵守您所在国家及地区的法律法规，因不当使用产生的任何后果均由使用者自行承担。

## 架构与工程特性

- **双模块解耦（`:eh-core` + `:app`）**：网络传输、DNS 解析、HTML/JSON 协议解析、并发调度管线与标签词库全部沉淀在纯 JVM 模块 `:eh-core`，具备完整独立单元测试覆盖。
- **双通道传输与智能调度**：控制面与媒体数据面连接池隔离，支持标准系统 DNS、DoH、自定义 Hosts 以及 HTTP / SOCKS5 代理模式切换；全链路 Network Interceptor 明文防护与严格系统 CA / RFC 6125 SAN 证书校验。
- **三段式阅读管线**：可见页与后台预取优先级隔离、在途请求去重提权、动态 ETA 速率监控、节点健康画像、多模式阅读器（单页 / 日漫 / 双页跨页 / 条漫）、引用计数 `BitmapRegionDecoder` 局部高清瓦片与自动白边裁剪。
- **纯黑 OLED 交互体系**：随滚动联动的全出血隐藏顶底栏、边缘双层扇形轮盘导航、卡片堆叠式收藏夹切换器、Cover-Hero 卡片飞入/下拉退场物理动效、120Hz 零重组列表优化。
- **标签管理、离线归档与隐私保护**：60,000+ 双语标签 O(1) 倒排索引与多入口过滤、原子化 `kotlinx.serialization` 持久化、离线下载队列与 SAF / CBZ 归档、WebDAV 加密同步、Android Keystore AES-256-GCM 凭据加密、生物识别应用锁与多引擎识图工作台。

## 本地构建

需要 **Eclipse Temurin JDK 21** 与 Android SDK（在 `local.properties` 配置 `sdk.dir`）：

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 21)

# 1. 运行纯 JVM 与 Android 单元测试
./gradlew :eh-core:test :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin

# 2. 构建 Debug APK
./gradlew :app:assembleDebug

# 3. 构建签名 Release APK（通过环境变量传入本地签名配置，密钥文件不入库）
export IGONSO_RELEASE_STORE_FILE="<path-to-keystore.jks>"
export IGONSO_RELEASE_STORE_PASSWORD="<store_password>"
export IGONSO_RELEASE_KEY_ALIAS="<key_alias>"
export IGONSO_RELEASE_KEY_PASSWORD="<key_password>"
./gradlew :app:assembleRelease
```
