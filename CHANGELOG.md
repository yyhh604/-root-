## v1.9.1（2026-12-14）

- 修复：未 Root 时点「系统分身」不再弹需要 Root 权限的失败提示，改为直接走工作资料真实安装（系统弹窗确认一次）。
- 创建对话框：普通应用默认「空壳分身」（按普通 APK 安装，只需一次安装确认）；微信 / QQ 自动默认「系统分身」。
- MainActivity：CREATE_SYSTEM 且无 Root 时转 startAutoClone 分流；versionCode 55。
## v1.9.0 (versionCode 54) — 2026-12-14「经典版」
- 回到 1.6.4 的轻量形态：移除应用内虚拟化引擎（SpaceCore SDK 及 appcompat/mmkv/gson/kotlin 依赖全部删除，MuYiApp/MuyiEngine 删除，Manifest 去掉 android:name）。包体 3.24MB（1.8.4 为 11.96MB），APK 内 lib/ 条目为 0。
- 创建入口只保留三种：系统分身（真实安装，微信/QQ 用）、空壳分身、APK 重打包分身；删除全部 ENGINE 分支（创建/启动/卸载/状态文案/崩溃守卫/看门狗）。
- 微信 / QQ 不再提示“需要 Root 创建工作空间”：showRealInstallOnly 改为「真实安装（免 Root）」+「用手机自带分身」，走工作资料/设备管理链路。
- 保留全部“无法多开”相关提示：加固体检（360/乐固/梆梆/爱加密/阿里聚安全/网易易盾/百度/娜迦）、已知不支持分身标记、启动失败页日志导出。
- 构建校验：assembleDebug + lintDebug 0 error；badging versionCode=54 versionName=1.9.0；APK 3,236,561 B；SHA256 31701e91ebd9d118a03227bc6731a232129bf60baffba3018c3a7e4f724a7bd8；内置 clonehost-template.apk 15.0（libblackbox.so 16KB 对齐）。

## v1.8.4 (versionCode 53) — 2026-12-14
- 新增引擎闪退守卫（engine_crash_guard）：启动引擎分身前置 pending 标记，25 秒内进程存活则自动清除；标记残留即判定上次启动把进程带崩，下次启动自动把该应用记为「引擎不兼容」，并弹窗给「改用系统分身」。
- 已标记的应用再点引擎分身只弹提示，不再重复闪退。
- 构建校验：assembleDebug + lintDebug 0 error；badging versionCode=53 versionName=1.8.4；APK 11,955,526 B；SHA256 f93d0b7799271fab3cc99387f6e6ae704808a5ba0bfc9a571b65c4f6d97c4000。

## v1.8.3 (versionCode 52) — 2026-12-14
- 修复「管理器打不开 / 一启动就卡住」：MuYiApp 不再在 attachBaseContext 初始化 FCore，内核改为懒加载（MuyiEngine.ensureInit），只在创建或启动引擎分身时初始化。内核在本机加载失败只影响引擎这条支线，管理器照常可用。
- 引擎创建失败弹窗新增「改用系统分身」一键切换；启动引擎分身前也先确保内核就绪，未就绪直接给出可读原因。
- isInstalled 在未初始化时返回「未知按存在处理」，避免懒加载把已有引擎分身误标为已失效。
- 构建校验：assembleDebug + lintDebug 0 error；badging versionCode=52 versionName=1.8.3；APK 11,954,170 B；SHA256 fa2be36271794c701242d6bfeb6acc6e2d356c0d7ad703f07cf086e317936a55。

## v1.8.2 (versionCode 51) — 2026-12-14
- 修复引擎在新机型上卡启动页 / 管理器卡顿的根因之一：SpaceCore 内核 arm64 原生库原本仅 4KB 页对齐，在 16KB 内存页设备（Android 16 新机型常见）上无法加载。已对 5 个 so 做 ELF 段重排（插入填充 + 更新偏移/对齐，代码数据逐段 SHA256 校验不变），全部达到 16KB 对齐；原始库备份 SpaceCore-SDK.aar.bak4k，脚本 tools/patch16k.ps1。
- 引擎分身启动加 15 秒看门狗：超时未进入分身界面即弹窗，提供「改用系统分身」一键转真实安装，不再无限卡加载页。
- 引擎内核初始化失败时，创建分身对话框默认选中「系统分身」并明确提示原因。
- MuYiApp 增加前台 Activity 跟踪（看门狗判据）；MainActivity 增加 onResume/onPause 状态位。
- 构建备注：.NET 重写的 AAR zip 结构会导致 AGP AarTransform 只解出 jars，已改用 JDK jar 重打包解决。
- 构建校验：assembleDebug + lintDebug 0 error；badging versionCode=51 versionName=1.8.2；APK 内 libfcore.so PT_LOAD align=16384、同余=0；APK 11,952,358 B；SHA256 30f52adf8060837ab9789e193159b44f45afa386b793b39ccacd4700f004e04d。

## v1.8.1 (versionCode 50) — 2026-12-14
- 修复「其他软件读不到分身」的选型困惑：创建对话框恢复全部四种方式，并在选项与说明中明确标注可见性——木易引擎（应用内运行，其他应用不可见）/ 空壳、APK 分身（独立安装，其他应用可见）/ 系统分身（真实安装原包名，兼容性最好）。
- 需要被其他软件识别分身（如游戏用微信登录）时引导选「系统分身」或独立安装类；微信/QQ 引擎或空壳闪退时引导改「系统分身」。
- 精简：移除设置页「第二空间分身」电脑端 adb 命令卡片（该路线已被引擎与一键真实安装覆盖）；公告压缩为短文案；空列表提示同步更新。
- 其余功能不变：木易引擎、工作资料一键分身、Root 一键分身、兼容性自检、日志导出、旧分身管理全部保留。
- 构建校验：assembleDebug + lintDebug 0 error；badging versionCode=50 versionName=1.8.1；APK 11,950,918 B；SHA256 a4187840e1d017a476af35c2ead13d40dcb23e44fadef36acb5bf124ee1be8de。

## v1.8.0 (versionCode 49) — 2026-12-13
- 全新「木易引擎」：应用内虚拟化引擎上线。内核采用 SpaceCore SDK v3（官方声明免费、可商用、无需通知作者；GitHub FSpaceCore/SpaceCore Releases），克隆/多用户/启动/卸载策略为本项目自研（MuyiEngine/MuYiApp）。
- 新增 MODE_ENGINE 分身类型：创建无需系统安装确认，点「启动」在应用内直接打开；槽位 id 即引擎内用户 id，同一应用可多份实例、数据隔离。
- 创建分身对话框改版：木易引擎为默认推荐项，微信/QQ 不再被劝退到容器之外；旧微信/QQ 空壳记录启动时提供「用木易引擎分身」或「真实安装」。
- 集成细节：app 引入 SpaceCore-SDK.aar + appcompat 1.6.1 + mmkv-static 1.2.10 + gson 2.9.1 + kotlin-stdlib 1.8.22（含 jdk7/jdk8 对齐）；abiFilters ARM；extractNativeLibs=true + useLegacyPackaging；MuYiApp 在 attachBaseContext 初始化内核，isClient 进程跳过管理器初始化。
- 构建校验：assembleDebug + lintDebug 通过；APK 11,956,002 B；libfcore/libpine/libshadowhook arm64+armv7 齐全；SHA256 dca599a4d7350510e2ebd4e04febc4cc350847cd8e1618be8629607325e639ee。
- 已知风险：内核官方兼容表为 Android 6–14，Android 16 真机表现待验证。
## v1.7.2 (versionCode 48) — 2026-12-13
- 非 Root 用户统一走路线 1（DualSpace 同款工作资料真实安装）：startAutoClone 移除“不支持”预判劝退弹窗，一律直接尝试真实安装链路，失败以系统真实返回为准并提供重试。
- provisioningSupported 升级三重判定：DevicePolicyManager.isProvisioningAllowed + FEATURE_MANAGED_USERS + resolveActivity，降低误报。
- showRealInstallOnly 精简为单一「一键分身」按钮；provisionWorkProfile 失败弹窗精简并加「重试」。
- 构建校验：assembleDebug + lintDebug 0 error；SHA256 60e9bebbdc7ea9df47bc3b7aaab3194b462f40fa85d3c0bfb20272492fd42268。
## v1.7.1 (versionCode 47) — 2026-12-13
- 新增 Root 一键分身（RootClone）：有 Root 时点「一键微信/QQ分身」全自动——自动查找/创建分身用户（优先复用厂商 CLONE 用户）、pm install-existing 真实安装、am switch-user 自动切换空间；管理器同步带入新空间。
- 微信/QQ「需要真实安装」弹窗与一键入口接入 Root 路线（canReal 判定含 hasRoot）。
- 界面文字全面精简：工作资料卡片、一键提示、兼容性说明、第二空间说明、资料内帮助与注意事项均压缩为一句话。
- 构建校验：assembleDebug + lintDebug 0 error；APK 3,239,001 B；SHA256 6ad843565db743251a54ea353df6c0d2896248fecabb56a434dbc6153689d3ff。
# 更新日志

本文件记录对用户或开发者有影响的变更。日期以发布日期为准。

## [1.7.0] - 2026-12-13

新增「第二空间」说明卡片，并用 Android Lint 扫了一遍代码，修掉三个真问题。

### 新增

- 设置页新增「第二空间分身（微信 / QQ 最稳的一条）」卡片：检测本机已有几个附加空间，说明为什么微信只能真实安装，并提供「复制电脑端命令」一键复制创建/安装/切换用户的 adb 命令。

### 修复

- `PackageInstaller.uninstall` 缺少 `REQUEST_DELETE_PACKAGES` 声明（Lint `MissingPermission`）：未 Root 走系统卸载弹窗时会直接失败。
- `UserManager.isManagedProfile()` 是无参版本需要 API 30，而 minSdk 是 26（Lint `NewApi`）：Android 8–10 上会抛 `NoSuchMethodError`，导致「工作资料内」判断失效。改为 30+ 用公开方法、26–29 走隐藏方法反射、最后以 `isProfileOwnerApp` 兜底。
- `DevicePolicyManager.isAffiliatedUser()` 需要 API 28（Lint `NewApi`）：诊断信息里加了版本分支，低版本显示“本机版本过低，无法判断”而不是靠异常兜底。
- `KeyPairGeneratorSpec.setKeyType("RSA")` 改为 `KeyProperties.KEY_ALGORITHM_RSA`（Lint `WrongConstant`）。

### 变更

- 版本号 1.7.0（versionCode 46）。

## [1.6.9] - 2026-12-13

### 变更

- 微信 / QQ 不再允许创建虚拟容器分身：选中时直接说明「多进程 + 加固，容器装不了」，只提供「一键真实安装」；早期版本建过的容器分身被点击时也改为引导到真实安装，不再进入闪退循环。

## [1.6.8] - 2026-12-13

把「一键分身」从只考虑单一机型改成按系统能力自动选路，跨品牌、跨 Android 版本都能用。

### 新增

- `DeviceRoutes`：统一探测 Root（su 路径 + `id` 输出）、工作资料入口（`ACTION_PROVISION_MANAGED_PROFILE` 是否可解析）、附加用户/分身数量（`UserManager.getUserProfiles`），并按结果给出推荐路线。判断全部来自系统接口，不按品牌写死。
- 设置页新增「兼容性自检 · 这台手机怎么多开」卡片：显示机型、Android 版本、Root、工作资料入口、已有分身数量、推荐路线，并提供「打开本机的应用分身设置」（vivo / OPPO / 一加 / 小米 / 华为 / 荣耀 / 三星的入口逐个 `resolveActivity` 探测，找不到退回系统设置）与「重新检测」。
- 工作资料不受支持时，弹窗从“死路”改为可直接跳到厂商的应用分身设置页，并附上本机自检结果。

### 变更

- 「一键微信分身 / 一键QQ分身」在资料不存在时自动串起“设备管理 → 创建工作资料 → 自动安装”；已经建好资料则直接下发安装指令。
- 版本号 1.6.8（versionCode 44）。

## [1.6.7] - 2026-12-13

### 新增

- 「一键分身」：设置页点一次，自动串起两次系统确认（设备管理、创建工作资料）后的全部步骤，不再需要手动导出/挑文件。
- `ProfileBridgeActivity` + `WorkProfile.ACTION_BRIDGE`：主用户 → 工作资料的单向指令通道。资料侧组件在主用户里是关闭的，创建工作资料时由资料侧自己打开并登记跨资料意图过滤器，主用户发出的安装/启动指令才会被系统转发进去。
- 声明 `com.qodercn.multispace.permission.PROFILE_BRIDGE`（signature 级），桥接入口只允许同签名的本应用调用。

### 修复

- 主用户里点工作资料应用的“启动”时，此前会误启动主用户自己的那一份；现在改为通过桥接在资料内启动。

## [1.6.6] - 2026-12-13

修上一版工作资料路线在真机上「装不进去」的问题，让微信 / QQ 不再依赖系统那条跨资料复制接口。

### 新增

- 工作资料内新增「选择 APK 文件安装」入口（`ProfileInstallActivity`）：在工作资料里自己挑一个 APK，复制到资料缓存后交给系统安装器。这条路不经过 `installExistingPackage`，因此不受「资料是否与设备关联」的限制；装进去的仍是原包名、原签名。
- 主用户设置页的工作资料卡片新增「导出微信 / 导出QQ」：把主用户已装好的应用导出成 APK 文件（系统「创建文档」，存到「下载」即可），供工作资料内挑选。至此形成完整闭环：主用户导出 → 工作资料内选择文件 → 系统安装器安装。
- 新增 `ApkProvider`（`com.qodercn.multispace.apks`）：只读、只暴露 `cache/apk-share/*.apk`，对文件名做非法字符与目录穿越校验，供系统安装器读取。
- 工作资料诊断新增两项判断：「系统带工作资料创建入口」（`ACTION_PROVISION_MANAGED_PROFILE` 是否能解析）与「已存在工作资料」。前者为「否」即可确定该机 ROM 裁掉了工作资料能力。

### 变更

- 工作资料助手页提示改为两条路径并列：先试「安装」，被拒则用「选择 APK 文件安装」。
- 版本号 1.6.6（versionCode 42）；虚拟内核保持 15.0。

## [1.6.5] - 2026-12-13

本版新增**工作资料分身（免 Root）**，用于微信、QQ 这类在虚拟内核里注定跑不起来的加固应用。

### 新增

- `MultiSpaceDeviceAdmin`：空策略的 `DeviceAdminReceiver`（`res/xml/device_admin.xml` 不申请任何限制性能力），只用于成为工作资料的所有者。
- 设置页新增「工作资料分身（免 Root）」卡片：显示当前能力状态，按「激活设备管理 → 创建工作资料」两步走，走系统 `ACTION_PROVISION_MANAGED_PROFILE` 确认页。
- 系统会把本应用自动复制进新建的工作资料；在资料内启动时，`MainActivity` 切换成「工作资料助手」界面，而不是分身管理器。
- 资料内界面提供「安装 / 启动」：用 `DevicePolicyManager.installExistingPackage()` 把主用户已装好的微信、QQ 复制进工作资料（原包名、原签名），另带自定义包名输入与现场诊断信息（API 级别、是否资料所有者、资料是否与设备关联、接口是否可用）。
- 已知边界：一台设备只能有一个工作资料；删除工作资料会删掉其中数据；系统已有工作资料会冲突；`installExistingPackage` 需要 Android 9（API 28）及以上，且资料与设备需关联，否则系统会拒绝。

### 调整

- 版本号 `1.6.5`，`versionCode 41`；空壳内核保持 15.0 不变。
- 软件公告与关于页补充工作资料的用途与限制。

## [1.6.4] - 2026-12-12

本版核心变化：**创建前就告诉你哪些应用跑不起来，跑不起来时能一键把日志交出来**，同时明确 Android 17 的兼容边界。

### 新增

- 创建分身前的兼容性提示：选完应用后扫描 APK（含 Split APK）里的 `lib/*` 原生库，识别 360加固（`libDexHelper` / `libjiagu`）、腾讯乐固（`libshella` / `libshellx`）、梆梆（`libSecShell` / `libsecexe` / `libsecmain`）、爱加密（`libexec` / `libexecmain`）、阿里聚安全（`libmobisec`）、网易易盾（`libnesec`）、百度（`libbaiduprotect`）、娜迦（`libchaosvmp` / `libddog` / `libfdog`）。
- 命中加固时，“选择分身方式”弹窗会追加风险提示，并建议改试系统分身或系统自带的应用双开，避免创建完白等 45 秒。
- 已知禁止分身的应用会在应用列表里标注「⚠ 已知不支持分身」，弹窗标题改为「该应用已知不支持分身」，主按钮变为「仍要创建」。
  - 目前仅收录真机实测确认的中国联通 `com.sinovatech.unicom.ui`：空壳分身里 360 加固的 `libDexHelper.so` 加载后 native 段错误；装进 vivo 自带应用分身（user 999）则被应用自己弹「[0013] 检测到当前环境暂不支持本应用正常运行」并退出。这是应用侧策略，换任何多开工具结果一致。
- 分身启动失败页新增「保存日志到文件」：导出机型、系统版本、ABI、页大小、宿主与原应用包名、内核初始化、内嵌包安装、启动、崩溃与未捕获异常的完整 txt。
- 分身内新增启动过程记录（`StartupTrace`）：`attachBaseContext`、内核 attach/doCreate、每次启动尝试、各阶段状态、安装结果、分身界面显示、启动失败、未捕获异常都会带毫秒级耗时记入内存，失败页导出时一并写出。
- 管理器「日志」弹窗新增「保存为文件」，未 Root 时不再只抛「无法读取系统日志」，改为输出设备信息 + 明确的导出步骤。

### 日志导出的实现

- 两处都用 `Intent.ACTION_CREATE_DOCUMENT` + SAF 写入，不申请存储权限，用户在系统文件界面自选位置；文件名形如 `multispace-<包名或应用名>-yyyyMMdd-HHmmss.txt`。
- 壳侧 `targetSdk 28`、管理器 `targetSdk 36` 均支持该接口。

### Android 17

- 管理器 `targetSdk 36`、空壳模板 `targetSdk 28`；Android 17（API 37）的强制变更（`static final` 真 final、native 只读段、无锁 `MessageQueue`、大屏忽略 `screenOrientation`、本地网络默认阻断）均以 `targetSdk 37` 为门控，本应用不命中。
- 原生库 LOAD 段已按 `0x4000`（16KB）对齐，满足 16KB 页设备的强制要求。
- **没有**把 `targetSdk` 提到 37：那会触发 native 依赖段只读与 `static final` 限制，直接破坏内核的 hidden API 豁免。Android 17 上仍建议先真机验证一次再发布。

### 调整

- 版本号 `1.6.4`，`versionCode 40`。
- 空壳宿主模板升级到 v15（`versionCode 15 / 15.0`）；升级管理器后需执行一次「更新空壳内核」，已有分身才会带上启动日志与失败页导出能力。
- 关于页补充兼容性提示、日志导出与 Android 17 的说明。

## [1.6.3] - 2026-12-11

修复“启动就绑定服务的应用打不开”，TapTap 这类应用在 Android 14 及以上必现。

### 修复

- 内核转发 `IServiceConnection` 回调时只适配到三参数版本。Android 14 起系统在 `connected(...)` 里多传了 `IBinderSession`，运行时会抛 `AbstractMethodError` 并直接杀掉空壳进程，表现是点开分身没有任何界面，只留下一条“BlackBox Core”前台服务通知。
- 服务连接回调改为自行解析 binder 事务，再按当前系统真实存在的方法签名反射分发：`connected` 的 2 / 3 / 4 参数版本和 `died` 都能投递，不再依赖编译期 AIDL 的声明。任何版本都不会因为回调签名不一致而崩溃。
- 新系统额外传入的 `IBinderSession` 会原样转发给应用；结构不符时退回空值，不影响连接本身，避免应用拿到空会话后连不上服务。
- 解析与分发全程 `try/catch`，回调投递失败只记录日志，不再让异常冒泡到 binder 线程。

### 调整

- 版本号 `1.6.3`，`versionCode 39`。
- 空壳宿主模板升级到 v14（`versionCode 14 / 14.0`），升级管理器后需执行一次「更新空壳内核」，已有分身才会用上修复。

## [1.6.1] - 2026-12-10

本版核心变化：**未 Root 的手机也能正常多开**，Root 从硬前提改为按需能力，同一份 APK 在两种设备上都可用。

### 双模式

- 已 Root：继续使用 `su` 调用 `pm install` 静默安装，无额外弹窗。
- 未 Root：改用系统安装器 `PackageInstaller`，每次创建时弹出系统确认页，点「安装」完成。
- 未 Root 时首次使用会引导授予「安装未知应用」权限；创建、启动、卸载、清理数据全流程不再依赖 Root。
- Root 状态提示区分「未 Root · 系统安装器确认安装」「已授权」「超级用户存在但拒绝授权」。

### 新增

- 设置页新增「获取 Root 权限」按钮：管理器主动执行 `su -c id` 触发 Magisk / KernelSU / APatch / SuperSU / KingRoot 授权弹窗，成功后立即刷新状态；拒绝授权或缺少 `su` 时给出对应提示，并可直接打开已检测到的超级用户管理器。
- 空壳宿主支持在未 Root 状态下原地更新内核，不再被 Root 判断拦住。
- 空壳分身启动后向系统申请面板最高刷新率，减少滑动掉帧。
- 空壳宿主记录崩溃栈到 `filesDir/last-crash.txt`，启动失败提示可直接定位原因。
- 启动看门狗分 12 秒 / 45 秒 / 180 秒三级提示，并区分「从未显示画面」与「运行过又退出」。

### 修复

- 修复抖音等重应用白屏、只显示一行包名的问题：关闭引擎自带启动页，由目标应用自行绘制首帧。
- 修复流畅运行约 5 分钟后误报「45 秒内没有显示界面」：空壳为 `singleTask`，桌面重复点击会二次进入启动页并重置计时器；现在宿主维护目标应用前台状态，已在前台则直接结束启动页。
- 修复分身被回收或主动退出后重新进入时被报为「启动失败」的问题，改为提示「分身已退出」。
- 修复空壳模板版本常量与包内实际模板不一致，导致「内核已是最新却反复提示更新」。
- 修复部分 ROM 上系统安装器报「系统没有提供安装确认界面」：确认 Intent 依次尝试 `Intent.EXTRA_INTENT`、`android.content.pm.extra.INTENT` 与 bundle 扫描。

### 调整

- 版本号 `1.6.1`，`versionCode 37`；内嵌空壳宿主模板升级到 v12（`versionCode 12 / 12.0`）。从旧版升级需执行一次「更新空壳内核」，已有分身才会用上新内核。
- 重写软件公告与「关于木易多开」：说明 50 个分身上限、四种创建方式的身份差异、Root / 未 Root 双模式与虚拟内核的性能边界。
- 内核标识更新为 `MSK-1.6.1`，新增 `REQUEST_INSTALL_PACKAGES` 权限声明。

### 已知限制

- 未 Root 模式每次创建都要在系统安装确认页手动点「安装」，属系统安全机制，无法绕过。
- 工作资料分身与系统多用户分身仍需 Root。
- 抖音、微信等重应用跑在虚拟内核中必然有性能损失，追求原生流畅度建议使用 APK 重打包分身或系统自带应用双开。

## [1.5.18] - 2026-11-27

### 发布

- GitHub 首次公开发布资料与 Release 检查清单。
- 统一赞赏与许可规则：允许用户自愿、无回报的赞赏，禁止收费软件、广告、商业赞助和付费服务。
- 更新安全与行为准则联系方式、Issue 版本示例和 CI 发布产物校验。

## [1.5.17] - 2026-11-27

### 调整

- 赞赏码不再常驻显示，改为点击设置页“赞赏支持”按钮后弹窗展示。

## [1.5.16] - 2026-11-27

### 新增

- 设置页新增赞赏码展示。
- 设置页新增“反馈”入口，点击弹出反馈邮箱提示。

## [1.5.15] - 2026-11-27

### 调整

- 移除实验性虚拟定位功能、管理器入口和宿主接收器。
- 清理软件公告、关于页面和 README 中的定位说明。
- 普通分身创建、更新、启动和卸载功能保持不变。

## [1.5.9] - 2026-11-25

### 调整

- 主界面新增底部“分身 / 设置”切换栏。
- 移除分身页底部说明卡片，扩大分身列表区域。
- 设置页新增“关于”、软件公告、系统权限设置和许可署名入口。
- 原底部使用说明完整移入设置页关于区域。

## [1.5.8] - 2026-11-25

### 修复

- 桌面手动卸载分身后，管理器刷新时直接标记为已卸载、隐藏卡片并释放名额。
- 对已经不存在于系统中的分身执行卸载时，直接清理记录，不再报“卸载失败”。

## [1.5.7] - 2026-11-25

### 调整

- 软件公告由主界面长卡片改为简短弹窗，每个版本首次打开显示一次。
- 设置页提供公告入口。

## [1.5.6] - 2026-11-25

### 优化

- 水印改为位图缓存，滚动和刷新时不再重复绘制大量文字。
- 应用选择页改为后台扫描应用，图标异步加载并缓存，列表滚动更流畅。
- Root 分身扫描只解析疑似克隆包，避免读取全部系统 APK 的 Manifest。
- 空壳启动时并行进行虚拟服务初始化和 APK 校验/解包。

## [1.5.4] - 2026-11-25

### 新增

- Android 16 / API 36 构建适配。
- 软件公告显示系统、API、虚拟内核标识与 CPU 架构。
- 主用户空壳分身支持有序 Split APK 载荷。
- GitHub Issue、PR、CI、贡献、安全和许可证文档。
- 新增 MultiSpace 非商业许可 1.0，并要求保留原作者 `yyhh604` 署名。
- 新增 `MODIFIED_FILES.md`，逐项列出上游修改、项目原创、新增和删除文件。

## [1.4.0] - 2026-11-25

### 修复

- 修正空壳宿主读取 `payload/base.apk` 时的资源路径。
- 修复选择创建方式后未继续创建的问题。
- 调整启动元数据加载，避免阻塞主线程。
- 原生库与 APK 对齐适配 16 KiB 内存页。
- 默认关闭 BlackBox 自动远程崩溃日志上传。
- 移除未使用的 JUnit 运行库资产，并补齐第三方许可、来源与修改声明。

## [1.3.4] - 2026-11-25

- 优化空壳分身首次启动、服务等待与载荷提取流程。

## [1.3.3] - 2026-11-24

- 增加启动稳定性与异常恢复处理。

## [1.3.2] - 2026-11-24

- 修复空壳分身相关问题。

## [1.3.1] - 2026-11-24

- 改进空壳分身安装与启动流程。

## [1.3.0] - 2026-11-24

- 增加主用户可安装空壳宿主。

## [1.2.0] - 2026-11-24

- 增加 APK 克隆、工作资料与系统多用户模式。
