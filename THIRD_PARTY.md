# 第三方组件与来源

本文件记录会进入分发 APK、参与运行时或参与发布验证的主要组件。构建工具和仅在 JVM 测试中使用的依赖不会被打包进 APK，但为完整性一并列出。

项目原创部分及 yyhh604 的原创修改适用根目录 `LICENSE` 中的 **MultiSpace 非商业许可 1.0**；第三方组件适用各自许可证，全文位于 `licenses/`，其中 Apache-2.0 全文见 `licenses/Apache-2.0.txt`。`NOTICE` 提供分发时的署名摘要。若某项来源无法从现有资料确认到精确 commit，本文件会明确标注，不把推测当作事实。

MultiSpace 非商业许可不替换、不限制第三方组件的原始许可，也不追溯改变此前已按 Apache-2.0 有效授予的权利。

## 运行时与原生组件

| 组件 | 版本 / 来源 | 许可证 | 分发形式与说明 |
| --- | --- | --- | --- |
| BlackBox / NewBlackbox | 本地导入基线为 [NewBlackbox `89b59836c66f173756a4ae258cf379a957649820`](https://github.com/ALEX5402/NewBlackbox/commit/89b59836c66f173756a4ae258cf379a957649820)；历史项目上下文为 [FBlackbox/BlackBox](https://github.com/FBlackBox/BlackBox) | Apache-2.0 | Java、AIDL、资源和 C++ 经修改后包含在虚拟内核中；上游作者不认可这些修改 |
| BlackReflection | [CodingGay/BlackReflection](https://github.com/CodingGay/BlackReflection)，Copyright 2022 Milk | Apache-2.0 | 本地 `engine/black-reflection/` 源码，构建文件有修改 |
| blackbox-compiler | 本地 `engine/blackbox-compiler/`，与已核对的 NewBlackbox 基线中的 6 个同名文件字节一致，另有本地代理源码 | Apache-2.0（按上游项目） | 注解处理器源码 |
| Dobby | [jmpews/Dobby](https://github.com/jmpews/Dobby) | Apache-2.0 | `engine/blackbox/src/main/cpp/Dobby/` 下 ARM 静态库；原始 commit 未记录 |
| xDL | [hexhacking/xDL](https://github.com/hexhacking/xDL)，Copyright 2020–2024 HexHacking Team | MIT | `engine/blackbox/src/main/cpp/xdl/` 源码；原始 commit 未记录 |
| FreeReflection | `com.github.tiann:FreeReflection:3.2.2`，Copyright 2018 weishu | MIT | Maven 依赖；见 `licenses/FreeReflection-LICENSE.txt` |
| toml4j | `com.moandjiezana.toml:toml4j:0.7.2`，Copyright 2013–2015 Moandji Ezana | MIT | Maven 依赖；见 `licenses/toml4j-LICENSE.txt` |
| Android AIDL 文件 | Android Open Source Project | Apache-2.0 | 选定 AIDL 源文件保留上游许可头 |
| `empty.jar` | 项目本地 `android/app/ActivityThread.java` 兼容桩对应 DEX | Apache-2.0（项目源码） | 位于 `engine/blackbox/src/main/assets/`，用于 DEX 回退 |

## APK 生成与构建依赖

| 组件 | 版本 | 许可证 | 使用方式 |
| --- | --- | --- | --- |
| apksig | `com.android.tools.build:apksig:8.9.3` | Apache-2.0 | APK v1/v2/v3 签名与验证 |
| AndroidX AppCompat | `androidx.appcompat:appcompat:1.2.0` | Apache-2.0 | 虚拟内核兼容依赖 |
| Material Components for Android | `com.google.android.material:material:1.3.0` | Apache-2.0 | 虚拟内核资源兼容依赖 |
| Android Gradle Plugin | 8.9.3 | Apache-2.0 | 构建工具，不进入 APK |
| Gradle | 8.11.1 | Apache-2.0 | 构建工具，不进入 APK |

AndroidX 和其他传递依赖遵循各自上游许可证。它们通过 Gradle 依赖解析进入构建；本文件不把构建依赖复制声明为 MultiSpace 原创代码。

## 仅测试使用

| 组件 | 版本 | 许可证 | 说明 |
| --- | --- | --- | --- |
| JUnit | 4.13.2 | EPL-1.0 | 仅 JVM 单元测试，不进入 APK |
| org.json | 20240303 | Public Domain | 仅 JVM 单元测试，不进入 APK |

MultiSpace 已移除运行时的 `junit.jar`（上游资产内为 JUnit 4.11）及其不完整的许可证副本。该运行库没有生产业务调用，正常空壳分身启动不依赖它。

## 尚未闭合的来源问题

- Dobby 与 xDL 的精确原始 commit 未保留，发布前应补充可复现的来源记录。
- 现有资料可以确认 NewBlackbox 的直接导入 commit，但无法证明 BlackBox/FBlackbox 全部历史文件都来自同一个上游提交；因此只声明已核对的直接基线。
- 对依赖版本进行升级时，应重新核对许可证、安全公告和分发义务。
