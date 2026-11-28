# 修改记录

本文件用于满足上游 Apache-2.0 的修改声明要求，并帮助维护者追踪相对于已记录基线的变化。上游作者不认可或背书这些修改。被修改、新增和删除的完整文件清单见 `MODIFIED_FILES.md`。

## 直接上游基线

- BlackBox/NewBlackbox：[ALEX5402/NewBlackbox](https://github.com/ALEX5402/NewBlackbox)，commit `89b59836c66f173756a4ae258cf379a957649820`。
- BlackReflection：[CodingGay/BlackReflection](https://github.com/CodingGay/BlackReflection)，Copyright 2022 Milk。
- Dobby 与 xDL 的精确原始 commit 未记录，详见 `THIRD_PARTY.md`。

## BlackBox 中相对直接基线有差异的已有文件

以下路径均相对于 `engine/blackbox/`。这些文件已在文件开头加入 “Modified by MultiSpace contributors (yyhh604)” 声明，完整相对路径见 `MODIFIED_FILES.md`。

| 路径 | 修改目的 |
| --- | --- |
| `build.gradle` | Android 16/API 36、依赖与合法声明资产打包 |
| `src/main/AndroidManifest.xml` | 主用户空壳宿主、服务与导出配置 |
| `src/main/aidl/top/niunaijun/blackbox/core/system/pm/IBPackageManagerService.aidl` | Split APK 与包管理服务接口 |
| `src/main/java/black/android/content/pm/PackageParserPie.java` | 包解析兼容与 Split 元数据 |
| `src/main/java/top/niunaijun/blackbox/BlackBoxCore.java` | 初始化、用户与包管理流程 |
| `src/main/java/top/niunaijun/blackbox/app/BActivityThread.java` | 主线程 Hook、应用绑定与启动恢复 |
| `src/main/java/top/niunaijun/blackbox/app/LauncherActivity.java` | 空壳启动与错误恢复 |
| `src/main/java/top/niunaijun/blackbox/app/configuration/ClientConfiguration.java` | 默认关闭远程日志上传 |
| `src/main/java/top/niunaijun/blackbox/core/env/BEnvironment.java` | 缓存路径与移除未使用 JUnit 运行库 |
| `src/main/java/top/niunaijun/blackbox/core/system/pm/BPackageManagerService.java` | Base/Split 安装、查询与用户处理 |
| `src/main/java/top/niunaijun/blackbox/core/system/pm/PackageManagerCompat.java` | API 兼容与元数据读取 |
| `src/main/java/top/niunaijun/blackbox/core/system/pm/installer/CopyExecutor.java` | 载荷复制与校验 |
| `src/main/java/top/niunaijun/blackbox/core/system/location/BLocationManagerService.java` | 按用户和包隔离定位配置，修复监听器忙循环 |
| `src/main/java/top/niunaijun/blackbox/entity/location/BLocation.java` | Parcel 字段顺序、定位字段和系统 Location 转换 |
| `src/main/java/top/niunaijun/blackbox/fake/frameworks/BLocationManager.java` | 定位配置失败状态返回 |
| `src/main/java/top/niunaijun/blackbox/fake/frameworks/BPackageManager.java` | 主用户可见性与虚拟包信息 |
| `src/main/java/top/niunaijun/blackbox/fake/service/ILocationManagerProxy.java` | 现代定位 API、Provider 状态和监听器 Hook |
| `src/main/java/top/niunaijun/blackbox/utils/NativeUtils.java` | 原生库与 16 KiB 对齐适配 |
| `src/main/java/top/niunaijun/blackbox/utils/compat/PackageParserCompat.java` | Android 版本兼容处理 |

## BlackBox 新增文件核对

按 2026-11-25 的工作树比较，`engine/blackbox/` 相对直接基线没有发现仅存在于本地的新增文件；账户、位置、通知、小米权限处理、安装执行器、服务代理和 Provider 桩等文件在基线中已经存在。实际差异为 22 个已有文件被修改，以及 `junit.jar` 被删除。逐文件结果见 `MODIFIED_FILES.md`。

## BlackReflection 与编译器

- `engine/black-reflection/build.gradle.kts`：为 MultiSpace 调整 Java 17 构建。
- `engine/blackbox-compiler/`：已核对的 6 个同名文件与基线一致，另有本地代理源码。
- BlackReflection 其余本地注解/辅助文件来源见 `licenses/BlackReflection-NOTICE.txt`。

## MultiSpace 应用与空壳宿主

主要修改包括：

- 最多 50 个分身、主用户独立包名、桌面图标与只读 `CloneProvider`。
- 应用显示名称为“木易多开”，主界面和应用选择界面绘制“禁止商用/收费”与“木易多开”背景水印。
- 原始 Base/Split APK 字节内嵌、包名/签名/版本码/Split 名称/ABI 校验。
- 空壳宿主异步初始化虚拟服务、条件等待、载荷缓存回执和 `onNewIntent()` 恢复。
- 修正 AssetManager 的 `payload/base.apk` 资源路径。
- Android 16/API 36 构建、清单与 16 KiB 原生库对齐静态适配。
- 默认禁用自动远程日志上传。
- 用 AndroidKeyStore 每安装密钥替换分发 APK 中曾嵌入的通用分身签名私钥。
- 增加 JVM 测试、APK 静态检查和许可与署名合规检查。

## 移除内容

- 删除未使用的运行时 `engine/blackbox/src/main/assets/junit.jar`。
- 从 `JarConfig`、`JarManager`、`JarManagerTest` 和 `BEnvironment` 移除 JUnit 运行库入口。
- 删除仅包含 Hamcrest 文本、不能完整覆盖 JUnit 4.11 许可证的 `licenses/Bundled-JUnit-LICENSE.txt`。
- 删除不再需要的 CPL-1.0 文本副本；测试用 JUnit 4.13.2 仍仅在构建期使用。

## 声明资产

`LICENSE`、`NOTICE`、`THIRD_PARTY.md`、`MODIFICATIONS.md`、`MODIFIED_FILES.md` 与 `licenses/*.txt` 会被复制到管理器、空壳宿主及其生成的分身 APK 的 `assets/legal/` 中，便于从已安装 APK 获取许可、署名和修改文件信息。
