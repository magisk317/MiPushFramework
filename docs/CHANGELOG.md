# 更新日志 (CHANGELOG)

本日志记录了项目近期的主要变更。

---

## [v27.1.0] - 2027-01-01

- 版本：`versionCode 25` / `versionName 27.1.0`。
- `[feat]` 注册过期自动重注册，注销与成对 OTA 加固。
- `[feat]` manager 界面改版，双轨风格统一。
- `[fix]` 修复通知分组、渠道加载与图标显示。#153 #154 #155
- `[fix]` 修复伪设备误注入系统服务致软重启。#159
- `[deps]` 升级 Kotlin、Gradle、AGP 与相关依赖。

> Full Changelog: https://gitlab.com/magisk3171/MiPushFramework/-/compare/v1.1.5...v27.1.0

---
## [v1.1.5] - 2026-11-28
- 版本：`versionCode 24` / `versionName 1.1.5`。
- `[fix]` 修复 Android 17 通知分组、身份与图标处理。#149 #150 #151 #152
- `[feat]` 完善 manager 与 XMSF 成对 OTA。
- `[refactor]` 整理运行时存储与设置界面。
- `[ci]` 对齐构建门禁、版本轴与 OTA 公告。
- `[deps]` 升级 Kotlin、Gradle、AGP 与相关依赖。

> Full Changelog: https://gitlab.com/magisk3171/MiPushFramework/-/compare/v1.1.4...v1.1.5

---
## [v1.1.4] - 2026-11-16
- 版本：`versionCode 23` / `versionName 1.1.4`。
- `[feat]` 增加单应用注册审批与撤销管理。#146
- `[fix]` 改进注册状态同步和通知分组图标显示。
- `[deps]` 升级 Kotlin 2.5.0 RC、Gradle 9.9.1 与相关依赖。

> Full Changelog: https://gitlab.com/magisk3171/MiPushFramework/-/compare/v1.1.3...v1.1.4

---
## [v1.1.3] - 2026-11-07
- 版本：`versionCode 22` / `versionName 1.1.3`。
- `[refactor]` 通知、平台与诊断切片整理。
- `[fix]` 修复 Live Update 发布与运行时迁移。
- `[log]` 日志策略按构建通道区分。
- `[ci]` 发布链与 toolkit pin 对齐。
- `[deps]` 升级 AGP 9.5.1、Gradle 9.9.0。

> Full Changelog: https://gitlab.com/magisk3171/MiPushFramework/-/compare/v1.1.2...v1.1.3

---
## [v1.1.2] - 2026-10-31
- 版本：`versionCode 21` / `versionName 1.1.2`。
- `[fix]` 修复部分机型注册失败：强制注册按结果确认，支持 root 拉起
- `[log]` 日志包捕获 Zygisk 层与目标应用退出
- `[feat]` 通知按应用豁免数量上限，目标应用禁用时抑制通知
- `[log]` 日志详略、脱敏与导出按构建通道区分
- `[deps]` 升级 Gradle 9.9.0-rc-1、AGP 9.5.0，共享库 pin 对齐
- `[xposed]` 闲鱼仅保留 MiPush 凭据，不再挂 Hook

> Full Changelog: https://gitlab.com/magisk3171/MiPushFramework/-/compare/v1.1.1...v1.1.2

---
## [v1.1.1] - 2026-10-24
- 版本：`versionCode 20` / `versionName 1.1.1`。
- `[log]` 日志策略随构建类型调整
- `[feat]` 状态栏图标开关区分三方与系统应用
- `[feat]` XMSF 运行时随分发产物交付
- `[fix]` 修复抖音 Hook 注册失效（#143）

> Full Changelog: https://gitlab.com/magisk3171/MiPushFramework/-/compare/v1.1.0...v1.1.1

---
## [v1.1.0] - 2026-10-18
- 版本：`versionCode 19` / `versionName 1.1.0`。
- `[feat]` 更新支持 OTA 与分发渠道分流。
- `[feat]` 新增 xmsf 运行时交付，设置项展示运行时状态。
- `[feat]` 权限引导合并为单页，设置页更新检查重构。
- `[fix]` 修复通知焦点卡片合并与点击跳转。
- `[fix]` 修复状态栏图标裁剪填充。
> Full Changelog: https://gitlab.com/magisk3171/MiPushFramework/-/compare/v1.0.7...v1.1.0
---
## [v1.0.7] - 2026-10-10
- 版本：`versionCode 18` / `versionName 1.0.7`。
- `[notification]` 状态栏单色图标异步预取。
- `[xmsf]` 限制单条事件字符串长度。
- `[test]` 统一属性测试至 kotest-property。
- `[ci]` 对齐流水线清理与边界门禁修复。
- `[build]` 工具链升级 AGP 9.5.0-alpha09。

> Full Changelog: https://gitlab.com/magisk3171/MiPushFramework/-/compare/v1.0.6...v1.0.7

---
## [v1.0.6] - 2026-10-08
- 版本：`versionCode 17` / `versionName 1.0.6`。
- `[notification]` 单色图标引擎重构。
- `[manager]` 事件调试树与界面打磨。
- `[xmsf]` 事件调试富化与派发诊断。
- `[core]` 墙钟改 expect/actual，新增注册节流。
- `[diagnostics]` 诊断归档走共享管线。
- `[build]` 工具链与子模块升级。
- `[xposed]` 跳过厂商管线规避启动死锁。

> Full Changelog: https://gitlab.com/magisk3171/MiPushFramework/-/compare/v1.0.5...v1.0.6

---
## [v1.0.5] - 2026-10-01
- 版本：`versionCode 16` / `versionName 1.0.5`。
- `[icon]` 通知图标引擎迁移 ANIP，新增图标库与分类浏览。
- `[ui]` 共享页面全面收敛至双轨 UI 套件。
- `[config]` 统一远程配置源，写入失败回滚并防覆盖。
- `[xmsf]` 通知管线加固，运行日志并入管理端日志包。
- `[build]` 工具链升级 Kotlin 2.5.0-Beta1、Gradle 9.8.0、字节码 27。
- `[ci]` 新增双轨契约门控，对齐共享流水线与发布一致性校验。
- `[deps]` 刷新依赖并同步共享版本目录。

> Full Changelog: https://gitlab.com/magisk3171/MiPushFramework/-/compare/v1.0.4...v1.0.5

---

## [v1.0.4] - 2026-09-22
- 版本：`versionCode 15` / `versionName 1.0.4`。
- `[overview]` 管理端首页新增连接状态卡片。
- `[manager]` 版本不一致主动提醒，点击回退可按应用配置。
- `[widget]` 新增连接状态与最近事件桌面小部件。
- `[ui]` 首页新增 QQ 频道入口，修复顶层 Tab 点按切换。
- `[xmsf]` 修复 richpush 点击透传与派发链路标记丢失。
- `[deps]` 升级 AGP、ktor、coil3、miuix 等依赖。

> Full Changelog: https://gitlab.com/magisk3171/MiPushFramework/-/compare/v1.0.3...v1.0.4

---

## [v1.0.3] - 2026-09-17
- 版本：`versionCode 14` / `versionName 1.0.3`。
- `[ui]` 管理端接入 Miuix 设计系统。
- `[registration]` 为静默应用合成服务端注册记录。
- `[dispatch]` 补齐下行派发与控制面缺口。
- `[notification]` 同内容重复推送合并至实况卡片。
- `[island]` 焦点授权放宽为 allow-all，恢复认证回退与 stock AuthService。

> Full Changelog: https://gitlab.com/magisk3171/MiPushFramework/-/compare/v1.0.2...v1.0.3

---

## [v1.0.2] - 2026-09-07
- 版本：`versionCode 13` / `versionName 1.0.2`。
- `[freeze]` 新增冻结应用点通知自动解冻，支持锁屏/定时/任务移除三种回冻策略。
- `[hook]` 修复 Samsung Android 16 上系统钩子就绪探测被隐藏 API 拦截的问题。
- `[notification]` 本地 XMSF fallback 路径注入目标应用图标。
- `[runtime]` 同步持久化注册状态，修复重启后注册丢失。
- `[runtime]` 默认启用 framework self-registration。
- `[manager]` 刷新应用注册状态显示。
- `[vendor]` 忽略空包名，防止注册异常。
- `[deps]` 更新 markdown、coil3 依赖。

> Full Changelog: https://gitlab.com/magisk3171/MiPushFramework/-/compare/v1.0.1...v1.0.2

---

## [v1.0.1] - 2026-09-01
- 版本：`versionCode 12` / `versionName 1.0.1`。
- `[push]` 恢复后台通知 `MESSAGE_ARRIVED` 到达回调，改善原生通知生命周期。
- `[runtime]` 优化长连接重连与事件观测状态同步。
- `[notification]` 改进通知渠道展示与 Live Update 调度。
- `[manager]` 优化连接状态页面与导航交互。
- `[ci]` 对齐共享 CI 工具链、签名隔离与发布门禁。

> Full Changelog: https://gitlab.com/magisk3171/MiPushFramework/-/compare/v1.0.0...v1.0.1

---

## [v1.0.0] - 2026-08-19

- `[feat(manager/runtime)]` 拆分管理器与 XMSF 运行时，补齐远程配置、偏好迁移、root 权限和分身支持。
- `[feat(notification)]` 对齐 stock XMSF 通知行为，完善 Live Update、VoIP、置顶通知、SweetTag 和超时生命周期。
- `[fix(push)]` 恢复 `MESSAGE_ARRIVED` 到达回调，改善通知拦截场景下应用原生通知的兼容性。
- `[fix(notification)]` 修复通知展示抑制、投递时间、点击状态、MIUI extras 和旧任务覆盖等问题。
- `[fix(keepalive/systemui)]` 优化前台保活、进程观察与降级轮询，恢复状态栏单色图标并修复 Live Update 清理。
- `[refactor(xmsf)]` 优化内部消息重放和服务组件，统一管理器交互并完善图标预览与双开支持。

> Full Changelog: https://gitlab.com/magisk3171/MiPushFramework/-/compare/v0.6.2...v1.0.0

---

## [v0.6.2] - 2026-07-20

- `[feat(ui/app)]` 新增连接状态页、桌面小组件、事件搜索与清理，并统一主界面导航和设置交互。
- `[feat(notification)]` 优先保留应用自带焦点参数，恢复 AMap 实况与超级岛链路，并增强模拟通知反馈。
- `[fix(notification)]` 修复通知深链点击、PendingIntent 身份、状态栏图标和岛通知作用域问题。
- `[feat(xposed/xspace)]` 扩展钉钉与 mPaaS 凭据兼容，改进双开安装管理和逐应用 Zygisk 策略。
- `[fix(runtime/security)]` 补齐 stock XMSF 兼容契约，增强注册与配置状态恢复，并收紧导出组件权限边界。
- `[feat(diagnostics/config)]` 统一日志归档与脱敏，新增敏感调试开关，并支持 GitLab 配置源。
- `[build/release]` 对齐 GitHub/GitLab 发版资产与门禁，完善质量检查和不支持能力的跳过流程。
- `[deps/docs/test]` 更新构建工具、依赖与架构文档，并补充运行时、通知和安全契约测试。

> Full Changelog: https://gitlab.com/magisk3171/MiPushFramework/-/compare/v0.6.1...v0.6.2

---

## [v0.6.1] - 2026-06-26

- `[feat(ui)]` 管理界面更新为统一样式，页面状态管理更清晰。
- `[feat(settings)]` 新增状态与图标相关设置，默认保持单色状态栏图标。
- `[fix(notification)]` 优化通知重放、图标显示和通知参数处理。
- `[fix(xposed)]` 优化模块加载、热重载和异常日志处理。
- `[fix(runtime)]` 修复线程安全、资源释放和运行时边界问题。
- `[build/release]` 改进签名、构建产物和发布流程。
- `[ci]` 优化依赖治理、自动化任务和通知流程。
- `[deps/docs]` 更新依赖与文档，补充平台兼容说明。

> Full Changelog: https://github.com/magisk317/MiPushFramework/compare/v0.6.0...v0.6.1

---

## [v0.6.0] - 2026-06-16
- ⚠️ **重要提示**：本版本仅支持 LibXposed API 102，低于此版本的用户请务必升级框架（[点击下载最新框架](https://lsposed.zip)）。

- `[build]` 移植 LibXposed API 102 热重载 (Hot Reload) 能力，并修复 Detekt 在 CI 中的构建问题。
- `[deps]` 升级非大版本依赖库。

> Full Changelog: https://github.com/magisk317/MiPushFramework/compare/v0.5.3...v0.6.0

---

## [v0.5.3] - 2026-06-15

- `[feat(island)]` 拆分焦点通知与原通知保留开关：XMSF 主发布链路与 SystemUI 代理链路现在分别遵守 `showNotification` / `showOriginalNotification`，并按来源包名生成稳定代理通知 ID 与原生分组 key，减少岛通知互相覆盖或重复刷新的情况。
- `[feat(xspace)]` 新增实验性 999 用户 / XSpace 支持：支持 DocumentsUI、SecurityCore、XMSF 安装态修复与 PackageInfo 信号补全，并为 XSpace 通知注入目标应用图标信息，让双开应用的通知头图标和 MiPush 包识别更接近系统行为。
- `[feat(keepalive)]` 合并保活无障碍服务，新增 root 保活开关，并对齐 legacy manifest service contract，减少旧接收器与服务声明漂移。
- `[feat(ui/config)]` 管理端配置页增强本地路径配置与远端图标配置同步；关于弹窗显示已安装版本；导航增加预测返回手势过渡；设置页移除过时的注册通知控制项。
- `[feat(diagnostics)]` 运行日志改为直接分享与清空流程，统一日志等级为单字母格式，并降低 regSec 候选和通知链路噪声；移除已经孤立的运行日志删除接口。
- `[fix(notification)]` 修复 group summary 携带 payload 的问题；MessagingStyle 头像缺失时回退到应用图标；移除 SDK intent 冷启动重试循环以避免白屏；并补充相关 Robolectric 覆盖。
- `[fix(xposed/systemui)]` 升级 libxposed API 102 hook id 接入；支持 cloned XMSF 通知身份；增强 MIUI 通知 channel dumpsys 解析；限制 SecurityCore PackageInfo hook 到 XSpace 用户，避免影响主用户包信息。
- `[fix(xmsf)]` 修复 XSpace 系统包安装态、强制注册记录去重、缺失 receiver import 与旧文件残留；补齐 XMSF 安装态守护、注册去重和配置路径测试。
- `[build&ci]` 发版 tag 改为签名 tag 并在 release 标签中包含项目名；移除遗留 workspace Gradle lock wrapper 与 lockfile 刷新自动化，CI/release 脚本直接使用 `./gradlew`；Kover 仅在覆盖率任务加载；Renovate 自动合并更好地容忍陈旧 PR。
- `[deps]` 更新共享 build-logic、magisk-ui-kit、Gradle/AGP、Haze、libxposed API 102、Detekt ktlint wrapper 以及多组非大版本依赖。
- `[docs/test]` 新增 999 用户实验支持说明，更新模块边界验证文档和 README badge 同步流程，并为 XSpace、SystemUI island proxy、通知样式、manifest contract、RootNotificationHelper 等路径补充回归测试。

> Full Changelog: https://github.com/magisk317/MiPushFramework/compare/v0.5.2...v0.5.3

---

## [v0.5.2] - 2026-06-05

- `[feat(notification)]` 新增彩色图标渲染注入与目标包名设置；应用原生语义化通知表面并将其转换为实况更新（Live Updates）；支持 alert 与 progress 通知样式；并保持焦点图标前置展示。
- `[feat(config)]` 远端配置支持 GitHub 加速器并优化同步状态展示。
- `[feat(ui)]` 管理中心（Manager）Chrome 适配 Haze 2；移除已废弃偏好设置并优化部分 UI 细节。
- `[fix(systemui)]` 为 IconManager hook 增加 try-catch 异常捕获以防止在不支持的版本上崩溃；修复 HookSystemUI 分发目标错误，将其正确分发至 SystemUI 进程而非 XMSF 进程。
- `[fix(notification)]` 移除缺失目标的通知回退（fallback）机制；修复外部图标明文 HTTP 流量被拦截问题；修复 MockNotificationPanel 字符串资源找不到的异常。
- `[fix(deps)]` 修复 Renovate 对 `int:RUNTIME_API_VERSION` 的依赖误报；更新大量非大版本依赖项以及 AndroidX preview 目录。
- `[build&ci]` 统一共享构建逻辑（shared build logic）；稳定依赖提交图（dependency submission graph）；移除 README 的强制构建要求门槛；对齐 Telegram 等渠道的 workflow 消息通知格式。

> Full Changelog: https://github.com/magisk317/MiPushFramework/compare/v0.5.1...v0.5.2

---

## [v0.5.1] - 2026-05-31

- `[feat(island)]` 深度集成 HyperIsland ToolKit：新增统一通知分类器，可根据通知渠道、关键字与包名自动映射 7 大灵动岛模板；新增渲染大岛正计时（外卖/打车追踪）、大岛倒计时与环形进度条组件；修复支付宝等应用通知进度更新时重复刷屏的问题（同一订单强制合入相同 notifyId 覆盖）。
- `[refactor(architecture)]` 模块深度重构与解耦：全面引入 Koin 作为依赖注入框架并移除旧有 Singleton；剥离出基础 `:core` 模块集中管理无状态通知逻辑与配置模型；将 UI 层解耦至独立 `:manager` 控制中心和 `:xmsf` 应用壳模块；重命名与合并了 `vendor` 和 `runtime` 相关模块。
- `[fix(xmsf)]` 修复禁用通知渠道后仍能被提取生成灵动岛悬浮的绕过漏洞；限制配置重载 Toast 仅在主进程中提示。
- `[fix(manager)]` 修复应用列表（AppList）中本地注册应用状态未正确同步核对的问题。
- `[build&test]` 项目构建环境升级至 Java 26，重构了部分单元测试结构并增加了大量基于属性的测试（Property Tests）；拆分调试包依赖以缩短构建时间；更新项目全部非大版本依赖项。

> Full Changelog: https://github.com/magisk317/MiPushFramework/compare/v0.5.0...v0.5.1

---

## [v0.5.0] - 2026-05-28
- `[feat(xposed)]` 模块入口全面迁移至 libxposed；新增 content provider 解析 hook、收紧系统组件可见性、增强伪装 MIUI 构建信息；并支持对兼容应用自动下发进阶 MiPush 策略。
- `[feat(xmsf)]` 支持将带有进度条的推送消息渲染为实况通知 (Live Updates)；主界面 Chrome 支持滚动折叠。
- `[feat(events)]` 增强事件列表，支持滑动删除与撤回机制。
- `[feat(notification)]` 升级默认通知渠道优先级至 High，优先使用 SDK 预设点击行为，优化普通通知的去重身份标识，并修复通知降级和信道丢失等问题。
- `[feat(notification)]` 接入 HyperIsland ToolKit，显式配置的 `miui.focus.param` 仍保留原通知焦点语义，未显式配置的 MiPush 通知保持普通通知栏展示，并由 SystemUI 代理通知生成悬浮/超级岛展示。
- `[feat(xposed)]` 接入 HyperIsland SystemUI 链路，新增 MiPush 专用 IslandDispatcher、通用通知模板、SystemUI `generateInnerNotifBean` 代理投递与 XMSF 焦点认证绕过，并在检测到独立 HyperIsland 模块时跳过内置岛链路和重复焦点解锁 hook。
- `[feat(settings)]` 新增 HyperIsland 焦点展示设置项，支持总开关、超时、浮动行为、通知保留与焦点认证开关，并通过 xmsf provider 同步给 Xposed/SystemUI 进程。
- `[feat(notification)]` 对齐 stock 7.4.67 通知样式：新增 focus 删除过滤、VoIP 来电样式、SweetTag `<ft>` 富文本渲染、通知按钮与全屏来电入口。
- `[fix(push)]` 修复死信队列（应用缺失确认）、处理过期的目标派发以及重复 payload 问题。
- `[fix(notification)]` 修复 focus 图片按 key 取图、focus 删除状态持久化、VoIP style type 6 `cust_btn_*` 按钮、`voip_type=0` 结束事件和 sequence 旧消息过滤。
- `[fix(notification)]` 修复普通推送被默认超级岛参数误触发 focus 删除过滤的问题；SystemUI 代理通知按源通知 key 派生稳定 id，并在短窗口内去重，避免重放/通知建模重复刷岛。
- `[fix(ui)]` 事件列表撤回 Snackbar 显示时隐藏返回顶部 FAB，避免撤回按钮被遮挡。
- `[feat(diagnostics)]` 运行日志改为 JSONL 格式，按天轮转并默认保留 7 天；设置页“获取日志”改为预览弹窗，支持文件列表、格式化预览、全屏查看、分享和清空。
- `[fix(diagnostics)]` 导出日志时自动清理旧文本日志，并对 token 等敏感字段脱敏；root/logcat 采集增加超时保护，避免导出流程被外部命令卡住。
- `[ui]` 隐藏主题选择入口，默认使用 Material 风格。
- `[refactor(test)]` Robolectric 测试全面迁移至 JUnit5，并将 Mock 框架从 Mokkery 迁移至 MockK。
- `[docs/architecture]` 更新模块边界和运行时调用链文档，当前模块以 `xmsf/core/legacy/pinned/protocol` 为准，device dump 参考路径为 `device_dumps`。

> Full Changelog: https://github.com/magisk317/MiPushFramework/compare/v0.4.0...v0.5.0

---

## [v0.4.0] - 2026-05-10
- 版本：`versionCode 105` / `versionName 0.4.0`。
- 发布说明：本次为大规模重构版本，完成 monorepo 整合、命名空间迁移与 legacy-runtime Kotlin 化，同时修复多项推送与通知链路问题。
- `[refactor/monorepo]` 将 MiPush 各模块合并至 MiPushFramework 单仓，重构 protocol、legacy-runtime、push-service、push-core、common 等模块边界，删除冗余 typealias 与重复源文件。
- `[refactor/namespace]` 命名空间从 `com.magisk317` 迁移至 `io.github.magisk317.mipush`，同步更新 app 层、runtime store 与 settings。
- `[refactor/kotlin]` legacy-runtime 全面 Kotlin 化，消除编译警告，统一使用 Napier 结构化日志替代 `printStackTrace`。
- `[feat/keepalive]` 从 xinyi-relay 迁移保活逻辑，桥接设置到系统 hooks，修复迁移后的设置接线。
- `[feat(xmsf)]` 新增 vc105 product flavor，加固 manifest 安全与权限合规。
- `[feat(push)]` 新增 per-app 屏蔽列表与注册-通知控制；增强通知样式与消息处理器；改进事件列表过滤与降级诊断。
- `[fix(push)]` 重放通知窗口放宽至 6 小时，避免会话重连后近期消息被误丢弃。
- `[fix(xposed)]` 处理 Android 17 通知 API 的 SecurityException；抑制 legacy RemoteViews 字段的弃用警告。
- `[fix(xmsf)]` 通知 channel 查询失败时优雅降级；按目标包名过滤通知 channel；修复通知小图标指向目标应用。
- `[fix(push)]` channel 关闭后自动重连；重置 slim 连接 shutdown 状态；处理空推送 payload；添加详细 slim 连接诊断。
- `[fix(push)]` 修复 force register 递归问题；前台服务类型切换为 `remoteMessaging` 修复超时崩溃；恢复 Android 12+ 自动通知。
- `[fix(push)]` 加强通知派发去重；解密失败时抛出 DecryptException 并回退 regSec 候选；消除主线程 `runBlocking`。
- `[fix(registration)]` 分离观察到的活动状态与确认注册状态。
- `[fix(xmsf)]` 移除 `manageSpaceActivity` 恢复默认清除数据行为；缓存 manifest 服务检查；屏蔽应用配置刷新崩溃。
- `[fix(notification)]` sdk37+ 优先使用 identity-first posting；稳定小米模块增强投递。
- `[security(push)]` 替换 `usesCleartextTraffic` 为 network security config。
- `[build/ci]` 迁移至自动化依赖安全覆盖机制；CI debug 构建启用 minify；修复 artifact 上传与 Telegram 通知；更新 Gradle 至 9.5.0-rc-3、AGP 至 9.3.0-alpha04。
- `[perf(config)]` 本地快照优先加载，远端刷新后置。

> Full Changelog: https://github.com/magisk317/MiPushFramework/compare/v0.3.17...v0.4.0

---

## [v0.3.17] - 2026-04-03
- 版本：`versionCode 7` / `versionName 0.3.17`。
- 发布说明：GitHub 渠道继续提供按 ABI 拆分的 `MiPushFramework` release APK，并附带 `.idsig` 签名文件；发布前校验、tag 创建、draft release 与 Telegram 通知链路继续收敛到同一套自动化流程。
- `[config]` 新增独立“配置”工作区，可直接浏览远端配置、搜索文件或包名，并从主界面进入配置列表与编辑页。
- `[config]` 支持选择本地目录、批量导入 JSON、手动拉取远端配置、显示同步进度，以及在本地/远端双视图之间预览、校验、保存和重置配置。
- `[config]` 远端源现在支持自定义 `repository@branch`，便于切换到自有配置仓库、测试分支或临时镜像。
- `[register]` 重构强制注册分发策略，补充服务不可直达时的广播兜底，并细化 `direct_sdk`、`receiver_only`、`bridge_wrapper` 等诊断结果。
- `[diagnostics]` 本地注册态探测继续加强，同时覆盖 `shared_prefs` 与 `keva` 路径，并补充 root 探测缓存、批量探测预算、抖音场景专项诊断和 bridged module logs 导出能力。
- `[notification/debug]` 过滤无有效文本的空内容框架通知；模拟通知链路优先走 modern helper，旧路径异常时自动回退。
- `[config/runtime]` 修复配置替换中的包名占位符处理问题，改进 `${name}` 与 `$$` 转义替换，减少配置命中后的错替换。
- `[build/ci]` GitHub Release、tag 校验、Telegram 通知、Android SDK 平台别名和共享子模块检查继续收敛，发版链路更稳定一致。

> Full Changelog: https://github.com/magisk317/MiPushFramework/compare/v0.3.16...v0.3.17

---

## [v0.3.16] - 2026-04-01
- 版本：`versionCode 7` / `versionName 0.3.16`。
- 发布说明：GitHub 渠道继续提供按 ABI 拆分的 `MiPushFramework` release APK，并保持系统级推送、配置同步与运行时兼容链路的稳定发布节奏。
- `[runtime]` 继续维护系统级推送、配置同步与运行时兼容链路，优先保证 GitHub 渠道版本的稳定性与可回溯性。
- `[build/ci]` 构建链路对齐 Android 37 / JDK 25，并继续收敛发布前校验与 GitHub Release 体验。

> Full Changelog: https://github.com/magisk317/MiPushFramework/compare/v0.3.15...v0.3.16
