# 修改文件清单

本项目原作者：**yyhh604**

本清单截至 **2026-11-25**，用于明确 MultiSpace 相对于已记录上游基线被修改、新增和删除的文件。比较基线为 [NewBlackbox commit `89b59836c66f173756a4ae258cf379a957649820`](https://github.com/ALEX5402/NewBlackbox/commit/89b59836c66f173756a4ae258cf379a957649820)。Dobby 与 xDL 的精确原始 commit 未记录，详见 `THIRD_PARTY.md`。

## 1. 已修改的上游已有文件

以下文件均在上游基线中存在，并由 MultiSpace 修改。BlackBox 路径均相对于 `engine/blackbox/`。

| 文件 | 修改内容 |
| --- | --- |
| `engine/blackbox/build.gradle` | Android 16/API 36、NDK 构建、依赖及许可资产打包 |
| `engine/blackbox/src/main/AndroidManifest.xml` | 主用户空壳宿主、服务、Provider 和导出配置 |
| `engine/blackbox/src/main/aidl/top/niunaijun/blackbox/core/system/pm/IBPackageManagerService.aidl` | Split APK 与包管理服务接口 |
| `engine/blackbox/src/main/java/black/android/content/pm/PackageParserPie.java` | 包解析兼容与 Split 元数据 |
| `engine/blackbox/src/main/java/top/niunaijun/blackbox/BlackBoxCore.java` | 初始化、用户和包管理流程 |
| `engine/blackbox/src/main/java/top/niunaijun/blackbox/app/BActivityThread.java` | 主线程 Hook、应用绑定和启动恢复 |
| `engine/blackbox/src/main/java/top/niunaijun/blackbox/app/LauncherActivity.java` | 空壳启动和错误恢复 |
| `engine/blackbox/src/main/java/top/niunaijun/blackbox/app/configuration/ClientConfiguration.java` | 默认关闭远程日志上传 |
| `engine/blackbox/src/main/java/top/niunaijun/blackbox/core/env/BEnvironment.java` | 缓存路径及移除未使用 JUnit 运行库入口 |
| `engine/blackbox/src/main/java/top/niunaijun/blackbox/core/system/JarConfig.java` | 移除 JUnit 运行库配置 |
| `engine/blackbox/src/main/java/top/niunaijun/blackbox/core/system/JarManager.java` | 移除 JUnit 运行库查询入口 |
| `engine/blackbox/src/main/java/top/niunaijun/blackbox/core/system/JarManagerTest.java` | 移除 JUnit 运行库相关测试 |
| `engine/blackbox/src/main/java/top/niunaijun/blackbox/core/system/pm/BPackageManagerService.java` | Base/Split 安装、查询和用户处理 |
| `engine/blackbox/src/main/java/top/niunaijun/blackbox/core/system/pm/PackageManagerCompat.java` | API 兼容和元数据读取 |
| `engine/blackbox/src/main/java/top/niunaijun/blackbox/core/system/pm/installer/CopyExecutor.java` | 载荷复制和校验 |
| `engine/blackbox/src/main/java/top/niunaijun/blackbox/core/system/location/BLocationManagerService.java` | 按用户和包隔离定位配置，修复移除监听后的忙循环 |
| `engine/blackbox/src/main/java/top/niunaijun/blackbox/entity/location/BLocation.java` | 修正 Parcel 字段顺序，补充定位字段 setter、相等比较和系统 Location 转换 |
| `engine/blackbox/src/main/java/top/niunaijun/blackbox/fake/frameworks/BLocationManager.java` | 定位配置方法返回 RemoteException 失败状态 |
| `engine/blackbox/src/main/java/top/niunaijun/blackbox/fake/frameworks/BPackageManager.java` | 主用户可见性和虚拟包信息 |
| `engine/blackbox/src/main/java/top/niunaijun/blackbox/fake/service/ILocationManagerProxy.java` | 现代定位 API、监听器查找、Provider 状态与融合定位 Hook |
| `engine/blackbox/src/main/java/top/niunaijun/blackbox/utils/NativeUtils.java` | 原生库与 16 KiB 对齐适配 |
| `engine/blackbox/src/main/java/top/niunaijun/blackbox/utils/compat/PackageParserCompat.java` | Android 版本兼容处理 |
| `engine/black-reflection/build.gradle.kts` | 调整为 MultiSpace 的 Java 17 构建配置 |

## 2. 已删除的上游文件

| 文件 | 删除原因 |
| --- | --- |
| `engine/blackbox/src/main/assets/junit.jar` | 未使用的运行时 JUnit 4.11 资产，没有生产调用，且原许可证副本不完整 |
| `licenses/Bundled-JUnit-LICENSE.txt` | 上述运行库的许可证副本不完整，随资产一起删除 |
| `licenses/CPL-1.0.txt` | 删除运行库后不再需要该文本副本 |

## 3. MultiSpace 管理器原创文件

以下文件属于 MultiSpace 管理器项目原创实现，不是 NewBlackbox 上游文件的改名副本。

### Java 源码

- `app/src/main/java/com/qodercn/multispace/ApkRepacker.java`
- `app/src/main/java/com/qodercn/multispace/AppPickerActivity.java`
- `app/src/main/java/com/qodercn/multispace/BinaryXml.java`
- `app/src/main/java/com/qodercn/multispace/CloneEngine.java`
- `app/src/main/java/com/qodercn/multispace/CloneInventory.java`
- `app/src/main/java/com/qodercn/multispace/ClonePackageName.java`
- `app/src/main/java/com/qodercn/multispace/CloneProvider.java`
- `app/src/main/java/com/qodercn/multispace/CloneRegistry.java`
- `app/src/main/java/com/qodercn/multispace/CloneSigner.java`
- `app/src/main/java/com/qodercn/multispace/MainActivity.java`
- `app/src/main/java/com/qodercn/multispace/RootManager.java`
- `app/src/main/java/com/qodercn/multispace/Ui.java`
- `app/src/main/java/com/qodercn/multispace/WatermarkDrawable.java`

### Manifest、资源和测试

- `app/src/main/AndroidManifest.xml`
- `app/src/main/res/drawable/ic_launcher_foreground.xml`
- `app/src/main/res/drawable-nodpi/appreciation_qr.jpg`
- `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml`
- `app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml`
- `app/src/main/res/values-night-v27/themes.xml`
- `app/src/main/res/values-night/colors.xml`
- `app/src/main/res/values-night/themes.xml`
- `app/src/main/res/values-v27/themes.xml`
- `app/src/main/res/values/colors.xml`
- `app/src/main/res/values/strings.xml`
- `app/src/main/res/values/themes.xml`
- `app/src/main/res/xml/data_extraction_rules.xml`
- `app/src/test/java/com/qodercn/multispace/ApkRepackerTest.java`
- `app/src/test/java/com/qodercn/multispace/BinaryXmlTest.java`
- `app/src/test/java/com/qodercn/multispace/ClonePackageNameTest.java`
- `app/src/test/java/com/qodercn/multispace/CloneRegistryTest.java`
- `app/src/test/java/com/qodercn/multispace/CloneSignerTest.java`
- `app/src/test/java/com/qodercn/multispace/RootManagerTest.java`
- `app/src/test/java/com/qodercn/multispace/ShellPayloadTest.java`
- `app/src/test/resources/manager_manifest.xml`

## 4. 主用户空壳宿主原创文件

- `clonehost/src/main/AndroidManifest.xml`
- `clonehost/src/main/java/com/qodercn/clonehost/CloneHostApplication.java`
- `clonehost/src/main/java/com/qodercn/clonehost/LaunchActivity.java`
- `clonehost/src/main/java/com/qodercn/clonehost/LaunchPayloadCache.java`
- `clonehost/src/main/res/drawable/ic_launcher_foreground.xml`
- `clonehost/src/main/res/mipmap-anydpi-v26/ic_launcher.xml`
- `clonehost/src/main/res/values/colors.xml`
- `clonehost/src/main/res/values/strings.xml`
- `clonehost/src/test/java/com/qodercn/clonehost/ClientConfigurationTest.java`
- `clonehost/src/test/java/com/qodercn/clonehost/CloneHostApplicationTest.java`
- `clonehost/src/test/java/com/qodercn/clonehost/LaunchPayloadCacheTest.java`

`clonehost/src/main/assets/BlackBox-LICENSE.txt` 是上游 Apache-2.0 许可文本副本，不属于 MultiSpace 原创内容。

## 5. 项目级构建、发布和法律文件

这些文件为 MultiSpace 新增或为本项目重新整理：

- `app/build.gradle`
- `clonehost/build.gradle`
- `build.gradle`
- `settings.gradle`
- `gradle.properties`
- `gradlew`
- `gradlew.bat`
- `gradle/wrapper/gradle-wrapper.jar`
- `gradle/wrapper/gradle-wrapper.properties`
- `.gitignore`
- `.github/dependabot.yml`
- `.github/ISSUE_TEMPLATE/bug_report.yml`
- `.github/ISSUE_TEMPLATE/feature_request.yml`
- `.github/ISSUE_TEMPLATE/config.yml`
- `.github/PULL_REQUEST_TEMPLATE.md`
- `.github/workflows/android.yml`
- `CODE_OF_CONDUCT.md`
- `CONTRIBUTING.md`
- `SECURITY.md`
- `CHANGELOG.md`
- `README.md`
- `LICENSE`
- `NOTICE`
- `THIRD_PARTY.md`
- `MODIFICATIONS.md`
- `MODIFIED_FILES.md`
- `licenses/Apache-2.0.txt`
- `licenses/BlackReflection-NOTICE.txt`
- `licenses/FreeReflection-LICENSE.txt`
- `licenses/toml4j-LICENSE.txt`
- `licenses/xDL-LICENSE.txt`
- `signing/README.md`
- `tools/verify_open_source.py`

## 6. 已删除文件

- `app/src/main/java/com/qodercn/multispace/CloneLocationController.java`
- `app/src/test/java/com/qodercn/multispace/CloneLocationControllerTest.java`
- `clonehost/src/main/java/com/qodercn/clonehost/LocationConfigReceiver.java`
- `clonehost/src/test/java/com/qodercn/clonehost/LocationConfigReceiverTest.java`

## 7. 已核对未发生字节差异的范围

截至上述日期：

- `engine/blackbox/src/main/cpp/` 与直接 NewBlackbox 基线比较无文件差异。
- `engine/blackbox-compiler/` 的源码与直接基线比较无文件差异。
- `engine/black-reflection/` 除 `build.gradle.kts` 外，源码与直接基线比较无文件差异。

这不表示这些内容由 yyhh604 原创；它们仍按各自上游许可证授权和署名。

## 8. 后续维护要求

任何人继续修改或复刻本项目，都应在本文件追加记录修改日期、修改者、相对版本、被修改/新增/删除的文件及修改目的，并继续保留 `MultiSpace 原作者：yyhh604` 署名。
