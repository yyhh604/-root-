# 贡献指南

感谢你帮助改进 MultiSpace。提交 Issue 或 Pull Request 即表示你同意按照仓库的 [MultiSpace 非商业许可 1.0](LICENSE) 贡献代码，并保留 `MultiSpace 原作者：yyhh604` 署名。

## 提交 Issue 前

请确认：

- 已阅读 README 的兼容性与已知限制。
- 问题不是由未授予 Root、ROM 禁止多用户或工作资料不可用导致。
- 已记录管理器版本、Android/API、ROM、Root 实现、CPU 架构和创建模式。
- 已移除日志中的账号、令牌、路径中的个人信息和第三方商业应用数据。

无法稳定复现的问题也可以提交，但请明确标注“偶发”。

## Pull Request 要求

- 一个 PR 聚焦一个可说明的变更。
- 说明问题、修改方案和兼容性影响。
- 新增行为尽量附带单元测试。
- 不提交编译产物、`.toolchain/`、`local.properties`、签名密钥、商业 APK 或完整日志。
- 不绕过现有安全检查，不删除第三方许可或作者署名。
- 修改上游派生文件时，保留显著修改声明，并同步更新 `MODIFICATIONS.md` 与 `MODIFIED_FILES.md`；新增第三方组件时同步更新 `NOTICE`、`THIRD_PARTY.md` 和许可文本。
- 不得添加商业收费、广告、商业赞助或付费服务，也不得删除、隐藏或弱化 `MultiSpace 原作者：yyhh604` 署名；仅允许用户自愿、无回报的赞赏。
- 涉及 BlackBox 或原生代码时，说明 Android API、ART 和 ABI 影响。
- 涉及隐私时，不得默认启用日志上传或新增未说明的数据收集。

## 本地检查

```bash
./gradlew :app:testDebugUnitTest :clonehost:testDebugUnitTest :app:assembleDebug
```

Windows 使用 `gradlew.bat`。若 AIDL 报 `Failed to GetFullPathName` 或访问冲突，先将仓库放在较短路径再重试。

涉及安装、签名、资源打包或原生库对齐时，还应执行：

```bash
./gradlew :app:assembleRelease
python3 tools/verify_open_source.py app/build/outputs/apk/release/*.apk
```

Windows 若 `python3` 命令不可用，可改用 `py -3 tools/verify_open_source.py ...`。合规脚本会检查管理器及内嵌空壳模板中的非商业许可、yyhh604 署名、修改文件清单和第三方许可资产，并拒绝生产 APK 携带私钥或未使用的 JUnit 运行库。

## 真机测试建议

自动测试不能替代 Root 真机验证。相关 PR 请在说明中填写：

- 设备型号、Android 版本、API、ROM 与 Root 方案。
- 是否使用 LSPosed/Xposed。
- 创建模式、原应用类型及是否为 Split APK。
- 首次创建、二次启动、重启后启动、卸载清理的结果。
- 是否发生闪退、ANR 或加固兼容提示。

不要在 PR 中上传受版权保护或包含用户数据的 APK。必要时使用可公开分发的测试应用。

## 行为准则

请保持尊重、技术性和建设性。项目遵循 [Contributor Covenant 2.1](CODE_OF_CONDUCT.md)。
