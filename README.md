# Igonso

基于 Hitonsee 架构演化而来的纯黑无界 OLED **E-Hentai / ExHentai** 高性能客户端（Android 主力优先，后端核心 `:eh-core` 纯 JVM 跨端共享，后续无缝接入桌面端）。

## 核心特性（v0.1.0 引擎与 Android 测试版）

- **A/B 双通道分流传输层**：控制面（主站 HTML / `api.php` / 封面）与数据面（全球 `*.hath.network` 图片节点）彻底隔离，支持「全直连 DoH / 自定义 Hosts」「控制面代理 + H@H 图片直连分流」「全代理」一键切换。
- **极简混合协议引擎**：锁定固定排版参数解析列表/详情，`gdata` 批量 JSON 元数据补全，每个画廊仅拉一次 HTML 获取 `showkey`，后续单页全部走极简 JSON `api.php (showpage)`（体积缩减 90%），过期自动降级刷新。
- **三段式配额友好拉图管线**：
  - Stage 0：画廊 `ptoken` 索引懒预取（跨页无缝）
  - Stage 1：`showpage` 元数据超前 6–10 页预解（不耗 Image Limits）
  - Stage 2：可见页（3–4 路）与后台预取（1–2 路）优先级严格隔离 + 在途去重提权 + 翻页取消过期预取 + **Body-Stall 慢速熔断自动 `nl` 换 H@H 节点** + `HathNodeHealthRegistry` 节点速度画像与黑名单冷却。
- **雪碧图（Sprite）封面裁剪缓存 + EhTag 中文翻译联想索引**。
- **内置 Android 引擎测试实验室（Network Lab）**：手机端直接测试双通道分流、Cookie / WebView 登录、Image Limits 配额查询、单画廊端到端 Benchmark 与 H@H 节点健康监控。

## 构建与测试

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 21)

# 运行 :eh-core 后端引擎单测与 MockWebServer 压测
./gradlew :eh-core:test

# 运行 Android 单元测试
./gradlew :app:testDebugUnitTest

# 编译 Android 真机仪器测试
./gradlew :app:compileDebugAndroidTestKotlin

# 构建可直接安装到手机的 Debug APK
./gradlew :app:assembleDebug
```
