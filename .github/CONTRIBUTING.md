# 参与贡献

感谢你有兴趣让 MiPushFramework 变得更好！

## 开发环境

- JDK 与 Android SDK：以仓库内 Gradle Wrapper 与 `gradle/libs.versions.toml` 声明为准，无需手动安装 Gradle。
- 直接克隆仓库即可：UI kit 等共享组件以 Maven 制品形式依赖，仓库不含子模块。

## 本地构建

```bash
./gradlew :mipush:assembleGithubDebug   # 管理器 APK
./gradlew :xmsf:assembleDebug           # XMSF 运行时 APK（normal 与 vc105 两种变体）
```

产物分别在 `mipush/build/outputs/apk/` 与 `xmsf/build/outputs/apk/` 下，按 ABI 分文件，直接安装调试即可。Zygisk 模块位于独立仓库、由 CI 按固定引用构建，日常贡献无需改动它。

## 测试与静态检查

```bash
./gradlew test            # 单元测试
./gradlew detekt          # 静态检查
```

## 提交规范

- 提交信息使用 Conventional Commits（`feat:` / `fix:` / `docs:` …），**标题请使用 ASCII**。
- 主仓库要求提交带 GPG 签名；fork 贡献者不做强制，但推荐。
- 改动推送链路、注册修复或通知/灵动岛（超级岛）逻辑时，请在 PR 描述里写明设备验证场景与结果（例如推送到达、焦点通知上岛、通道诊断、注册修复）。
- 改动 UI 请附截图（暗色/亮色两态更佳）。
- 版本号由 CI 按日历版本（`年.月.日`）自动管理，**PR 里不需要、也不要手改版本号**。

## 翻译

界面文案位于各模块 `res/values-*/strings.xml`，欢迎提交翻译 PR（请保留 `%1$s` 等占位符原样）。

## 行为准则

参与本项目的讨论与贡献即表示你同意 [行为准则](CODE_OF_CONDUCT.md)。
