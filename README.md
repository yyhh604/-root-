# 木易多开

[![License](https://img.shields.io/badge/license-MultiSpace--NC--1.0-red.svg)](LICENSE)
[![Platform](https://img.shields.io/badge/platform-Android%208.0--16-blue.svg)](README.md#兼容性)
[![Build](https://img.shields.io/badge/build-Gradle%208.11.1-blue.svg)](gradle/wrapper/gradle-wrapper.properties)
[![Release](https://img.shields.io/badge/release-v1.6.1-blue.svg)](https://github.com/yyhh604/-root-/releases/latest)

木易多开（MultiSpace）是一个 Android 应用多开管理器，原作者为 **yyhh604**。自 **v1.6.1** 起同时支持 **有 Root 与未 Root** 两种设备：已 Root 时通过 `su` 静默安装，未 Root 时走系统安装器由用户确认安装。它提供最多 50 个分身、桌面图标、独立应用数据，以及位于主用户中的可安装空壳分身。

项目使用定制版 BlackBox 虚拟内核。直接导入基线为 [NewBlackbox `89b5983`](https://github.com/ALEX5402/NewBlackbox/commit/89b59836c66f173756a4ae258cf379a957649820)，并保留 BlackBox/FBlackbox 的历史项目背景、第三方许可证和本地修改声明。完整来源与尚未闭合的 provenance 问题见 [THIRD_PARTY.md](THIRD_PARTY.md)。

> **实验性项目，请先备份数据。** 分身不是系统官方多用户功能的替代品，也不保证与所有应用、ROM、Root 方案和加固服务兼容。当前已在 Android 16 未 Root 真机完成创建、启动与长时间运行验证，Root 真机兼容矩阵尚未完成。

## 版本与下载

- 当前版本：**v1.6.1（2026-12-10）**，支持未 Root 设备多开，Root 改为可选能力。
- 下载地址：GitHub 仓库 [Releases / Latest](https://github.com/yyhh604/-root-/releases/latest)。
- 变更记录：[CHANGELOG.md](CHANGELOG.md)。
- 首次公开版本：**v1.5.18（2026-11-27）**，仅支持已 Root 设备。
- 发布状态：源码公开，实验性版本；已完成自动测试和 APK 静态检查。
- 反馈邮箱：`498460887@qq.com`。
- 许可规则：非商业使用；禁止收费软件、广告和付费服务，允许用户自愿、无回报的赞赏。
- 来源透明度：Dobby 与 xDL 的精确上游 commit 尚未闭合，详见 [THIRD_PARTY.md](THIRD_PARTY.md)。

## 许可与署名

项目原创部分及 yyhh604 的原创修改采用 [MultiSpace 非商业许可 1.0](LICENSE)：

- 禁止出售、收费下载、订阅、付费解锁、广告变现，以及基于本软件提供收费安装、部署、维护或定制服务。
- 允许用户自愿、无回报的赞赏；禁止商业赞助、强制打赏或用捐赠换取代码、功能与服务。
- 修改或复刻必须在 README、NOTICE、发布页、应用公告/关于页面及源代码中保留 `MultiSpace 原作者：yyhh604`。
- 修改或复刻必须提供 `MODIFIED_FILES.md` 或同等文件，逐项列出被修改、新增和删除的文件。
- BlackBox、BlackReflection、Dobby、xDL 等第三方组件继续适用各自许可证，不能把本项目许可当作第三方组件的限制。
- 本许可不追溯改变此前已按 Apache-2.0 有效授予的权利。

具体修改文件见 [MODIFIED_FILES.md](MODIFIED_FILES.md)，上游修改说明见 [MODIFICATIONS.md](MODIFICATIONS.md)。

## 功能

- 最多创建 50 个分身，超过上限时阻止继续创建。
- 未 Root 设备可用：通过系统安装器 `PackageInstaller` 安装空壳分身，每次由用户在系统确认页点击「安装」。
- 已 Root 设备可用：通过 `su` 调用 `pm install` 静默安装；设置页「获取 Root 权限」按钮会主动触发 Magisk / KernelSU 等超级用户授权弹窗。
- 空壳宿主开启硬件加速与大内存，并在启动后请求面板最高刷新率；关闭引擎自带启动页，避免重应用白屏。
- 应用显示名称为“木易多开”，界面背景包含“禁止商用/收费”和“木易多开”水印。
- 每个空壳分身使用独立主用户包名，拥有正常桌面启动图标。
- 空壳 APK 内嵌原始签名 APK；支持 Base APK 与有序 Split APK。
- 原 APK 字节不被重写，校验包名、签名、版本码、Split 名称和 ABI。
- 分身通过 BlackBox 运行，使用独立虚拟数据目录。
- 提供只读 `ContentProvider`，其他应用可查询分身包名与启动信息。
- 保留 APK 重打包、工作资料和系统多用户三种创建方式。
- 分身宿主异步初始化虚拟服务，等待启动状态，并缓存已提取载荷。
- 原生库按 16 KiB 页面对齐，提供 `arm64-v8a` 与 `armeabi-v7a`。
- 默认关闭 BlackBox 的远程崩溃日志上传。

## 兼容性

| 项目 | 当前状态 |
| --- | --- |
| 管理器最低版本 | Android 8.0 / API 26 |
| 管理器目标版本 | Android 16 / API 36 |
| 空壳宿主目标版本 | API 28，避免引入不必要的虚拟化行为变化 |
| 重点目标设备 | Android 13–15 类原生设备，有 Root 或未 Root 均可 |
| Android 8.0–12 | 属于最低兼容范围，尚未逐版本真机验证 |
| Android 16 | 已完成 API 36 构建、清单与 16 KiB 静态适配；已在 Android 16 未 Root 真机验证创建、启动与长时间运行，尚未完成 Root 真机运行验证 |
| CPU | `arm64-v8a`、`armeabi-v7a` |
| Root | 可选。已 Root 时通过 `su` 执行安装、用户查询和权限授予，支持全部四种创建方式；未 Root 时通过系统安装器确认安装，支持空壳分身与 APK 重打包 |
| 工作资料 | 需要 ROM 提供受管工作资料 |
| 系统分身 | 需要 ROM 允许多用户创建，命令行为因 ROM 而异 |
| LSPosed / Xposed | 不是必需条件；可用于测试模块能否看到空壳宿主包 |
| 第三方加固 | 不保证兼容，可能仍出现闪退或系统兼容性提示 |

### LSPosed 与包名识别

空壳分身安装到主用户后，系统 PackageManager、桌面和第三方应用可以看到的是**空壳包名**，不是原应用包名。

因此：

- 按原包名匹配的 LSPosed 模块不会自动作用于空壳分身。
- 若模块匹配 `com.qodercn.clonehost.LaunchActivity` 或空壳宿主包，可以看到宿主侧行为，但这不等同于在原应用进程中运行。
- 工作资料分身只在工作资料用户中可见，不能满足“主用户必须识别”的要求。

## 创建模式

### 1. 主用户空壳分身（推荐）

生成独立 APK 并安装到主用户（已 Root 走 `su` 静默安装，未 Root 走系统安装器确认安装）。原应用在 BlackBox 虚拟进程中加载，分身数据相互隔离。该模式支持 Split APK，也是桌面可见和第三方查询的主要实现。

### 2. APK 重打包分身

修改原 APK 的包名与启动信息，重新签名后安装。此模式不依赖 BlackBox，但重打包可能影响签名校验、资源引用、加固或应用更新。

### 3. 工作资料分身

将原签名 APK 安装到受管工作资料。包名与原应用一致，但通常只在该用户内可见。

### 4. 系统多用户分身

将原签名 APK 安装到 Android 次要用户。是否可用取决于 ROM、用户限制和 Root 命令实现。

## 使用

1. 安装管理器，按首次打开时的引导授予存储或“所有文件访问”权限。已 Root 设备可在设置页点击「获取 Root 权限」向超级用户管理器授权 `su`；未 Root 设备需允许管理器「安装未知应用」。
2. 打开 MultiSpace，选择原应用；Split APK 应用需确保基础包和 Split 包来自同一来源。
3. 选择创建方式并点击“继续”。
4. 等待生成、签名与安装完成。
5. 从系统桌面点击分身图标启动。

分身卸载、数据清理和原应用更新前，请先确认是否需要保留分身数据。

## 隐私与安全

- `ClientConfiguration.getLogSenderChatId()` 默认返回 `null`，空壳宿主也显式返回 `null`。
- 默认构建不会自动上传完整 `logcat`、设备信息或崩溃日志到远程聊天服务。
- BlackBox 仍保留可选日志发送接口；集成方若启用，必须获得用户明确同意，并自行承担数据处理责任。
- `CloneProvider` 是导出的只读查询接口，不提供分身数据文件读写，也不授予 URI 权限。
- Root 权限可以安装应用和访问系统级能力，只应安装可信来源构建的管理器。
- 不要在 Issue 中提交第三方商业 APK、账号令牌、完整日志或个人数据。

## 构建

### 环境

- JDK 17
- Android SDK Platform 36
- Android Build Tools 36.0.0
- Android NDK 29.0.14206865
- Gradle 8.11.1（仓库提供 Wrapper）

Windows、macOS 和 Linux 均可执行 Gradle 构建；生成的分身仅包含 ARM ABI。Windows 下若仓库路径过长，AIDL 可能因系统路径限制失败，请将仓库放在较短目录中构建。

### 克隆与构建

```bash
git clone https://github.com/yyhh604/-root-.git MultiSpace
cd MultiSpace
./gradlew :app:testDebugUnitTest :clonehost:testDebugUnitTest :app:assembleDebug
```

Windows：

```bat
gradlew.bat :app:testDebugUnitTest :clonehost:testDebugUnitTest :app:assembleDebug
```

Release 构建：

```bash
./gradlew :app:assembleRelease
```

产物位置：

- Debug APK：`app/build/outputs/apk/debug/`
- Release APK：`app/build/outputs/apk/release/`（默认未签名，需发布者另行签名）
- 空壳宿主模板：`clonehost/build/outputs/apk/release/`（同样默认未签名）

仓库不提交编译产物、下载的原应用 APK、本机 SDK/NDK、日志和签名密钥。

## 分身签名

APK 重打包分身和主用户空壳分身必须签名后才能安装，并且后续版本应使用同一签名密钥才能覆盖升级。

- 当前版本在每个管理器安装的 `AndroidKeyStore` 中创建或复用不可导出的 RSA-2048 密钥；私钥不会进入管理器 APK。
- 更新管理器可保留密钥；卸载管理器或清除应用数据会丢失密钥，旧分身随后需要备份、卸载并重新创建。
- 旧版曾分发的通用 PKCS#12 私钥必须视为已暴露，不再用于正式分发。
- AndroidKeyStore 与 apksig 的实际安装、覆盖升级仍需 Root 真机验证。

详见 [signing/README.md](signing/README.md)。

## 测试与验证

当前自动验证：

- JVM 单元测试。
- Java/Kotlin 编译与 Android 资源打包。
- Debug/Release APK 构建。
- APK v1/v2/v3 签名验证。
- 原生 ELF LOAD 段 16 KiB 对齐检查。
- 生成空壳的包名、启动 Activity、元数据与内嵌载荷校验。
- APK 内许可与署名资产、修改文件清单、嵌套空壳模板和禁用私钥/JUnit 资产检查。

最近一次本地验证为 **41 项测试，0 失败、0 跳过**，并成功生成 v1.5.18 Debug 签名 APK、Release 未签名 APK 及空壳宿主模板。

仍需真机验证：

- Root 授权和 `su` 命令兼容性。
- 分身首次启动、虚拟服务初始化与进程稳定性。
- LSPosed 模块可见性。
- 第三方加固与完整性校验。
- 不同 Android 版本的 ART、隐藏 API 和文件系统行为。
- 分身数据隔离、卸载清理和版本升级。

## 项目结构

```text
app/                  管理器、APK 解析/重打包/签名、Root 操作
clonehost/            可独立安装的空壳宿主模板
engine/
  blackbox/           定制虚拟内核、Java 与 C++ 实现
  black-reflection/   BlackReflection 注解与反射工具
  blackbox-compiler/  注解处理器
licenses/             第三方许可文本
signing/              本机分身签名说明（密钥不入库）
```

## 已知限制

- BlackBox 依赖 Android 隐藏 API、ART 内部结构和原生 Hook，ROM 更新可能破坏兼容性。
- 空壳宿主包名与原包名不同，按原包名工作的 Xposed/LSPosed 模块不会自动识别。
- 某些应用会检测虚拟环境、签名变化、调试状态或运行容器，从而拒绝启动。
- 原应用更新后，需要重新创建分身；Split APK 的版本与签名必须保持一致。
- 未 Root 设备每次创建分身都要在系统安装确认页手动点「安装」，这是系统安全机制，无法绕过。
- 工作资料分身与系统多用户分身需要 Root；未 Root 时只能使用空壳分身与 APK 重打包。
- 抖音、微信等重应用运行在虚拟内核中必然有性能损失，追求接近原生的流畅度建议使用 APK 重打包分身或系统自带的应用双开。
- Android 16 的静态适配不代表已经通过 Root 真机运行验证。

## Release 发布检查

1. 确认 GitHub Actions 的测试、Debug/Release 构建和许可资产检查全部通过。
2. 使用发布者私有密钥对 `app/build/outputs/apk/release/app-release-unsigned.apk` 签名；私钥不得提交或上传。
3. 对签名后的 APK 执行 `apksigner verify --verbose --print-certs`，并重新运行 `tools/verify_open_source.py`。
4. 为最终签名 APK 生成 SHA-256 校验文件。
5. 在 GitHub 创建 `v1.6.1` Release，附上签名 APK、SHA-256、`LICENSE`、`NOTICE`、`THIRD_PARTY.md`、`MODIFIED_FILES.md` 与 `CHANGELOG.md`。
6. Release 说明中保留 `MultiSpace 原作者：yyhh604`、非商业许可、已知限制和真机验证缺口。

## 贡献

欢迎提交 Issue 和 Pull Request。请先阅读 [CONTRIBUTING.md](CONTRIBUTING.md)，提交前运行测试，并避免附带私钥、商业 APK 或敏感日志。

安全问题请按照 [SECURITY.md](SECURITY.md) 私下报告。

## 许可证

项目原创部分及 yyhh604 的原创修改采用 [MultiSpace 非商业许可 1.0](LICENSE)，禁止商业收费和变现，并要求保留 `MultiSpace 原作者：yyhh604` 署名。第三方组件与保留的上游署名见 [NOTICE](NOTICE)、[THIRD_PARTY.md](THIRD_PARTY.md) 和 [licenses/](licenses/)。完整修改文件清单见 [MODIFIED_FILES.md](MODIFIED_FILES.md)，修改背景见 [MODIFICATIONS.md](MODIFICATIONS.md)。这些文本也会打包进管理器与空壳分身 APK 的 `assets/legal/`。
