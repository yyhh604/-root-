package com.qodercn.multispace;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import android.os.StatFs;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

final class CloneEngine {
    static final int SHELL_HOST_VERSION_CODE = 15;

    interface Progress {
        void update(String message, int percent);
    }

    private final Context context;
    private final CloneRegistry registry;

    CloneEngine(Context context, CloneRegistry registry) {
        this.context = context.getApplicationContext();
        this.registry = registry;
    }

    CloneRegistry.Record create(String sourcePackage, String sourceLabel, Progress progress) throws Exception {
        progress.update("正在检查安装权限与分身限额", 4);
        ensureInstallCapability();
        reconcile();

        ApplicationInfo sourceInfo = context.getPackageManager().getApplicationInfo(sourcePackage, 0);
        List<File> sourceApks = sourceApks(sourceInfo);
        long requiredBytes = 64L * 1024 * 1024;
        for (File apk : sourceApks) requiredBytes += apk.length() * 3L;
        StatFs stat = new StatFs(context.getCacheDir().getAbsolutePath());
        if (stat.getAvailableBytes() < requiredBytes) {
            throw new Exception("缓存空间不足。预计至少需要 " + formatSize(requiredBytes)
                    + "，当前可用 " + formatSize(stat.getAvailableBytes()));
        }

        progress.update("正在预留分身编号", 10);
        CloneRegistry.Record record = registry.reserve(sourcePackage, sourceLabel,
                this::isPackageInstalled);
        String cloneLabel = sourceLabel + " · 分身 " + record.id;
        record.label = cloneLabel;
        File workDirectory = new File(context.getCacheDir(),
                "clone_" + record.id + "_" + System.currentTimeMillis());
        if (!workDirectory.mkdirs()) {
            registry.markFailed(record.id, "无法创建临时目录");
            throw new Exception("无法创建临时目录");
        }

        try {
            List<File> signedApks = new ArrayList<>();
            String marker = CloneInventory.MARKER_PREFIX + sourcePackage + "|" + record.id;
            for (int i = 0; i < sourceApks.size(); i++) {
                File sourceApk = sourceApks.get(i);
                int basePercent = 14 + (i * 48) / sourceApks.size();
                progress.update("正在读取 " + sourceApk.getName(), basePercent);
                byte[] originalManifest;
                try (ZipFile zip = new ZipFile(sourceApk)) {
                    ZipEntry manifest = zip.getEntry("AndroidManifest.xml");
                    if (manifest == null) throw new Exception("APK 缺少 AndroidManifest.xml：" + sourceApk.getName());
                    try (InputStream input = zip.getInputStream(manifest)) {
                        originalManifest = readAll(input);
                    }
                }
                String actualPackage = BinaryXml.readPackageName(originalManifest);
                if (!sourcePackage.equals(actualPackage)) {
                    throw new Exception("Split APK 包名不一致：" + actualPackage);
                }
                byte[] patchedManifest = i == 0
                        ? BinaryXml.patch(originalManifest, sourcePackage, record.clonePackage, cloneLabel, marker)
                        : BinaryXml.patchSplit(originalManifest, sourcePackage, record.clonePackage);

                File unsigned = new File(workDirectory, "unsigned_" + i + ".apk");
                progress.update("正在重建 " + (i == 0 ? "主 APK" : "Split " + i), basePercent + 8);
                ApkRepacker.repack(sourceApk, unsigned, patchedManifest);

                File signed = new File(workDirectory, i == 0 ? "base.apk" : "split_" + i + ".apk");
                progress.update("正在签名 " + (i == 0 ? "主 APK" : "Split " + i), basePercent + 20);
                CloneSigner.sign(context, unsigned, signed, sourceInfo.minSdkVersion);
                unsigned.delete();
                signedApks.add(signed);
            }

            progress.update("正在通过系统安装器安装", 74);
            boolean bypassLowTargetSdkBlock = Build.VERSION.SDK_INT >= 34 && sourceInfo.targetSdkVersion < 23;
            RootManager.Result result = installApks(signedApks, bypassLowTargetSdkBlock);
            if (!result.isSuccess()) {
                throw new Exception("系统安装失败：\n" + RootManager.cleanError(result.output));
            }

            progress.update("正在核验桌面组件与安装状态", 90);
            if (installationStateOf(record.clonePackage, 0)
                    != RootManager.InstallationState.PRESENT) {
                throw new Exception("安装命令返回成功，但系统中未找到分身");
            }
            registry.markActive(record.id, cloneLabel);
            progress.update("分身安装完成", 100);
            return record;
        } catch (Exception error) {
            String message = error.getMessage() == null ? error.toString() : error.getMessage();
            registry.markFailed(record.id, message);
            throw error;
        } finally {
            deleteRecursively(workDirectory);
        }
    }

    CloneRegistry.Record createShell(String sourcePackage, String sourceLabel, Progress progress)
            throws Exception {
        progress.update("正在检查安装权限与主用户空壳分身", 4);
        ensureInstallCapability();
        reconcile();

        ApplicationInfo sourceInfo = context.getPackageManager().getApplicationInfo(sourcePackage, 0);
        List<File> sourceApks = sourceApks(sourceInfo);
        Signature[] expectedSignatures = null;
        for (int i = 0; i < sourceApks.size(); i++) {
            File sourceApk = sourceApks.get(i);
            String actualPackage = BinaryXml.readPackageName(readManifest(sourceApk));
            if (!sourcePackage.equals(actualPackage)) {
                throw new Exception((i == 0 ? "APK" : "Split APK") + " 包名不一致："
                        + actualPackage + "（" + sourceApk.getName() + "）");
            }
            PackageInfo archiveInfo = context.getPackageManager().getPackageArchiveInfo(
                    sourceApk.getAbsolutePath(), PackageManager.GET_SIGNATURES);
            if (archiveInfo == null) {
                throw new Exception("无法读取 APK 签名：" + sourceApk.getName());
            }
            if (i == 0) {
                expectedSignatures = archiveInfo.signatures;
            } else if (!sameSignatures(expectedSignatures, archiveInfo.signatures)) {
                throw new Exception("Split APK 签名不一致：" + sourceApk.getName());
            }
        }
        Intent sourceLaunch = context.getPackageManager().getLaunchIntentForPackage(sourcePackage);
        if (sourceLaunch == null || sourceLaunch.getComponent() == null) {
            throw new Exception("原应用没有桌面启动组件，无法创建可运行的空壳分身");
        }
        File template = copyAsset("clonehost-template.apk",
                new File(context.getCacheDir(), "clonehost-template.apk"));
        byte[] templateManifest = readManifest(template);
        String templatePackage = BinaryXml.readPackageName(templateManifest);
        if (!"com.qodercn.multispace.clonehost".equals(templatePackage)) {
            throw new Exception("内置宿主模板无效：" + templatePackage);
        }

        long requiredBytes = 48L * 1024 * 1024 + template.length() * 3L;
        for (File sourceApk : sourceApks) requiredBytes += sourceApk.length() * 3L;
        StatFs stat = new StatFs(context.getCacheDir().getAbsolutePath());
        if (stat.getAvailableBytes() < requiredBytes) {
            throw new Exception("缓存空间不足。预计至少需要 " + formatSize(requiredBytes)
                    + "，当前可用 " + formatSize(stat.getAvailableBytes()));
        }

        progress.update("正在预留主用户分身编号", 10);
        CloneRegistry.Record record = registry.reserveShell(sourcePackage, sourceLabel,
                this::isPackageInstalled);
        String cloneLabel = sourceLabel + " · 分身 " + record.id;
        record.label = cloneLabel;
        File workDirectory = new File(context.getCacheDir(),
                "shell_" + record.id + "_" + System.currentTimeMillis());
        if (!workDirectory.mkdirs()) {
            registry.markFailed(record.id, "无法创建临时目录");
            throw new Exception("无法创建临时目录");
        }

        try {
            String marker = CloneInventory.SHELL_MARKER_PREFIX + sourcePackage + "|" + record.id;
            progress.update("正在修改宿主包名与分身信息", 22);
            byte[] patchedManifest = BinaryXml.patchShell(templateManifest, templatePackage,
                    record.clonePackage, cloneLabel, marker);
            Map<String, File> assets = shellPayloadAssets(sourceApks);

            File unsigned = new File(workDirectory, "unsigned.apk");
            progress.update(sourceApks.size() == 1 ? "正在内嵌原 APK"
                    : "正在内嵌主 APK 与 " + (sourceApks.size() - 1) + " 个 Split", 40);
            ApkRepacker.repack(template, unsigned, patchedManifest, assets);
            File signed = new File(workDirectory, "shell.apk");
            progress.update("正在签名宿主 APK", 62);
            CloneSigner.sign(context, unsigned, signed, 26);
            unsigned.delete();

            android.content.pm.PackageInfo signedInfo = context.getPackageManager()
                    .getPackageArchiveInfo(signed.getAbsolutePath(), 0);
            if (signedInfo == null || !record.clonePackage.equals(signedInfo.packageName)) {
                throw new Exception("生成的空壳 APK 包名核验失败");
            }

            progress.update("正在安装到主用户", 78);
            RootManager.Result installed = installApks(
                    java.util.Collections.singletonList(signed), false);
            if (!installed.isSuccess()) {
                throw new Exception("主用户安装失败：\n" + RootManager.cleanError(installed.output));
            }
            RootManager.InstallationState state = installationStateOf(record.clonePackage, 0);
            if (state != RootManager.InstallationState.PRESENT) {
                throw new Exception(state == RootManager.InstallationState.UNKNOWN
                        ? "无法确认空壳分身的安装状态"
                        : "安装命令返回成功，但主用户中未找到空壳分身");
            }
            String launcher = launcherComponentOf(record.clonePackage, 0);
            if (launcher == null) throw new Exception("空壳分身缺少桌面启动组件");
            grantStorageAccess(record.clonePackage);
            registry.markActive(record.id, cloneLabel);
            progress.update("主用户空壳分身安装完成", 100);
            return record;
        } catch (Exception error) {
            String failure = message(error);
            registry.markFailed(record.id, failure);
            throw error;
        } finally {
            deleteRecursively(workDirectory);
        }
    }

    CloneRegistry.Record updateShell(CloneRegistry.Record record, Progress progress) throws Exception {
        if (!CloneRegistry.MODE_SHELL.equals(record.mode)) {
            throw new Exception("只有主用户空壳分身支持更新内核");
        }
        progress.update("正在检查安装权限与原应用", 4);
        ensureInstallCapability();
        ApplicationInfo sourceInfo = context.getPackageManager().getApplicationInfo(record.sourcePackage, 0);
        List<File> sourceApks = sourceApks(sourceInfo);
        Signature[] expectedSignatures = null;
        for (int i = 0; i < sourceApks.size(); i++) {
            File sourceApk = sourceApks.get(i);
            String actualPackage = BinaryXml.readPackageName(readManifest(sourceApk));
            if (!record.sourcePackage.equals(actualPackage)) {
                throw new Exception("原 APK 包名不一致：" + actualPackage);
            }
            PackageInfo archiveInfo = context.getPackageManager().getPackageArchiveInfo(
                    sourceApk.getAbsolutePath(), PackageManager.GET_SIGNATURES);
            if (archiveInfo == null) throw new Exception("无法读取 APK 签名：" + sourceApk.getName());
            if (i == 0) {
                expectedSignatures = archiveInfo.signatures;
            } else if (!sameSignatures(expectedSignatures, archiveInfo.signatures)) {
                throw new Exception("Split APK 签名不一致：" + sourceApk.getName());
            }
        }
        Intent sourceLaunch = context.getPackageManager().getLaunchIntentForPackage(record.sourcePackage);
        if (sourceLaunch == null || sourceLaunch.getComponent() == null) {
            throw new Exception("原应用没有桌面启动组件，无法更新空壳分身");
        }

        File template = copyAsset("clonehost-template.apk",
                new File(context.getCacheDir(), "clonehost-template.apk"));
        byte[] templateManifest = readManifest(template);
        String templatePackage = BinaryXml.readPackageName(templateManifest);
        if (!"com.qodercn.multispace.clonehost".equals(templatePackage)) {
            throw new Exception("内置宿主模板无效：" + templatePackage);
        }
        long requiredBytes = 48L * 1024 * 1024 + template.length() * 3L;
        for (File sourceApk : sourceApks) requiredBytes += sourceApk.length() * 3L;
        StatFs stat = new StatFs(context.getCacheDir().getAbsolutePath());
        if (stat.getAvailableBytes() < requiredBytes) {
            throw new Exception("缓存空间不足，无法更新空壳内核");
        }

        CharSequence sourceLabel = context.getPackageManager().getApplicationLabel(sourceInfo);
        String cloneLabel = record.label;
        if (cloneLabel == null || cloneLabel.trim().isEmpty()) {
            cloneLabel = sourceLabel + " · 分身 " + record.id;
        }
        File workDirectory = new File(context.getCacheDir(),
                "shell_update_" + record.id + "_" + System.currentTimeMillis());
        if (!workDirectory.mkdirs()) throw new Exception("无法创建更新临时目录");
        try {
            String marker = CloneInventory.SHELL_MARKER_PREFIX + record.sourcePackage + "|" + record.id;
            progress.update("正在更新宿主内核与分身信息", 20);
            byte[] patchedManifest = BinaryXml.patchShell(templateManifest, templatePackage,
                    record.clonePackage, cloneLabel, marker);
            Map<String, File> assets = shellPayloadAssets(sourceApks);
            File unsigned = new File(workDirectory, "unsigned.apk");
            progress.update("正在内嵌原 APK 与 Split", 42);
            ApkRepacker.repack(template, unsigned, patchedManifest, assets);
            File signed = new File(workDirectory, "shell.apk");
            progress.update("正在签名更新包", 64);
            CloneSigner.sign(context, unsigned, signed, 26);
            unsigned.delete();
            android.content.pm.PackageInfo signedInfo = context.getPackageManager()
                    .getPackageArchiveInfo(signed.getAbsolutePath(), 0);
            if (signedInfo == null || !record.clonePackage.equals(signedInfo.packageName)) {
                throw new Exception("更新包名核验失败");
            }
            progress.update("正在原位更新空壳分身", 80);
            RootManager.Result installed = installApks(
                    java.util.Collections.singletonList(signed), false);
            if (!installed.isSuccess()) {
                throw new Exception("空壳更新失败：" + RootManager.cleanError(installed.output));
            }
            if (installationStateOf(record.clonePackage, 0)
                    != RootManager.InstallationState.PRESENT) {
                throw new Exception("更新命令返回成功，但未找到空壳分身");
            }
            launcherComponentOf(record.clonePackage, 0);
            grantStorageAccess(record.clonePackage);
            registry.markActive(record.id, cloneLabel);
            record.label = cloneLabel;
            record.status = CloneRegistry.ACTIVE;
            progress.update("空壳内核更新完成", 100);
            return record;
        } finally {
            deleteRecursively(workDirectory);
        }
    }

    CloneRegistry.Record createSystemClone(String sourcePackage, String sourceLabel, Progress progress)
            throws Exception {
        progress.update("正在检查系统分身权限与限额", 4);
        if (!RootManager.isRootAvailable()) {
            throw new Exception("系统分身（工作资料 / 第二用户）需要 Root 权限。"
                    + "当前设备未 Root，请改用“主用户空壳分身”。");
        }
        RootManager.requireRoot();
        reconcile();
        RootManager.InstallationState sourceState = RootManager.installationState(sourcePackage, 0);
        if (sourceState != RootManager.InstallationState.PRESENT) {
            throw new Exception(sourceState == RootManager.InstallationState.UNKNOWN
                    ? "无法确认主用户中的原应用安装状态" : "原应用未安装在主用户中，无法创建系统分身");
        }
        Intent launchIntent = context.getPackageManager().getLaunchIntentForPackage(sourcePackage);
        if (launchIntent == null || launchIntent.getComponent() == null) {
            throw new Exception("原应用没有桌面启动组件，无法创建带桌面入口的系统分身");
        }
        String label = (sourceLabel == null || sourceLabel.trim().isEmpty()
                ? sourcePackage : sourceLabel.trim()) + " · 系统分身";
        progress.update("正在预留分身编号", 10);
        CloneRegistry.Record record = registry.reserveSystem(sourcePackage, label);
        int userId = -1;
        boolean userCreated = false;
        String mode = CloneRegistry.MODE_PROFILE;
        String userName = systemUserName(sourceLabel, record.id);
        registry.setSystemUserName(record.id, userName);
        try {
            progress.update("正在创建工作资料", 18);
            try {
                userId = RootManager.createManagedProfile(userName);
                mode = CloneRegistry.MODE_PROFILE;
            } catch (Exception profileError) {
                int existingId;
                try {
                    existingId = RootManager.findUserIdByName(userName);
                } catch (Exception lookupError) {
                    throw new RootManager.UnidentifiedCreatedUserException(userName, lookupError);
                }
                if (existingId > 0) {
                    userId = existingId;
                    mode = CloneRegistry.MODE_PROFILE;
                } else if (profileError instanceof RootManager.UnidentifiedCreatedUserException) {
                    throw profileError;
                } else {
                    progress.update("工作资料不可用，正在尝试第二用户", 24);
                    mode = CloneRegistry.MODE_USER;
                    try {
                        userId = RootManager.createSecondaryUser(userName);
                    } catch (Exception userError) {
                        if (userError instanceof RootManager.UnidentifiedCreatedUserException) {
                            throw userError;
                        }
                        int secondaryId;
                        try {
                            secondaryId = RootManager.findUserIdByName(userName);
                        } catch (Exception lookupError) {
                            throw new RootManager.UnidentifiedCreatedUserException(userName, lookupError);
                        }
                        if (secondaryId <= 0) {
                            throw new Exception("无法创建工作资料：" + message(profileError)
                                    + "\n\n尝试创建第二用户也失败：" + message(userError));
                        }
                        userId = secondaryId;
                    }
                }
            }
            userCreated = true;
            registry.setSystemUser(record.id, userId, mode);
            progress.update("正在启动系统用户 " + userId, 36);
            RootManager.Result started = RootManager.startUser(userId);
            if (!started.isSuccess()) {
                throw new Exception("无法启动系统用户：" + RootManager.cleanError(started.output));
            }
            progress.update("正在安装原应用（保留签名）", 50);
            RootManager.Result installed = RootManager.installExisting(sourcePackage, userId);
            if (!installed.isSuccess()) {
                throw new Exception("系统分身安装失败：\n" + RootManager.cleanError(installed.output));
            }
            progress.update("正在核验用户 " + userId + " 中的安装状态", 90);
            RootManager.InstallationState cloneState = RootManager.installationState(sourcePackage, userId);
            if (cloneState != RootManager.InstallationState.PRESENT) {
                throw new Exception(cloneState == RootManager.InstallationState.UNKNOWN
                        ? "无法确认用户 " + userId + " 中的安装状态"
                        : "安装命令返回成功，但用户 " + userId + " 中未找到原应用");
            }
            record.mode = mode;
            record.userId = userId;
            record.label = label + " " + record.id;
            registry.markActive(record.id, record.label);
            progress.update("系统分身创建完成", 100);
            return record;
        } catch (Exception error) {
            String failure = message(error);
            if (!userCreated && error instanceof RootManager.UnidentifiedCreatedUserException) {
                String orphanMessage = failure + "\n\n系统用户可能已创建但编号未识别；记录和名额会保留，刷新后将按用户名重新关联。";
                registry.markOrphaned(record.id, -1, mode, orphanMessage);
                throw new Exception(orphanMessage, error);
            }
            if (userCreated) {
                boolean removed = false;
                try {
                    RootManager.Result cleanup = RootManager.removeUser(userId);
                    removed = cleanup.isSuccess();
                    if (!removed) failure += "\n\n清理系统用户 " + userId + " 失败："
                            + RootManager.cleanError(cleanup.output);
                } catch (Exception cleanupError) {
                    error.addSuppressed(cleanupError);
                    failure += "\n\n清理系统用户 " + userId + " 失败：" + message(cleanupError);
                }
                if (!removed) {
                    String orphanMessage = failure + "\n\n系统用户仍保留，记录不会释放名额；请稍后在分身卡片重试删除。";
                    registry.markOrphaned(record.id, userId, mode, orphanMessage);
                    throw new Exception(orphanMessage, error);
                }
            }
            registry.markFailed(record.id, failure);
            throw error;
        }
    }

    void launchSystem(CloneRegistry.Record record) throws Exception {
        if (!record.isSystem() || record.userId <= 0) {
            throw new Exception("系统分身用户编号无效");
        }
        String componentName = RootManager.resolveLauncher(record.sourcePackage, record.userId);
        RootManager.launchInUser(componentName, record.userId,
                CloneRegistry.MODE_USER.equals(record.mode));
    }

    void uninstall(CloneRegistry.Record record) throws Exception {
        if (record.isSystem()) {
            int userId = record.userId;
            if (userId <= 0 && record.systemUser != null && !record.systemUser.isEmpty()) {
                userId = RootManager.findUserIdByName(record.systemUser);
            }
            if (userId <= 0) {
                registry.markUninstalled(record.id);
                return;
            }
            RootManager.Result result = RootManager.removeUser(userId);
            if (!result.isSuccess()) {
                throw new Exception("删除系统用户失败：\n" + RootManager.cleanError(result.output));
            }
            registry.markUninstalled(record.id);
            return;
        }
        RootManager.InstallationState before = installationStateOf(record.clonePackage, 0);
        if (before == RootManager.InstallationState.ABSENT) {
            registry.markUninstalled(record.clonePackage);
            return;
        }
        RootManager.Result result = RootManager.isRootAvailable()
                ? RootManager.uninstall(record.clonePackage)
                : PackageInstallerBridge.uninstall(context, record.clonePackage);
        RootManager.InstallationState after = installationStateOf(record.clonePackage, 0);
        if (after == RootManager.InstallationState.ABSENT) {
            registry.markUninstalled(record.clonePackage);
            return;
        }
        if (!result.isSuccess() || before == RootManager.InstallationState.UNKNOWN) {
            throw new Exception("卸载失败：\n" + RootManager.cleanError(result.output));
        }
        throw new Exception("卸载命令已执行，但系统中仍找到该分身，请刷新后重试");
    }

    String readCrashLog(String clonePackage) throws Exception {
        if (!RootManager.isRootAvailable()) return localCrashLog(clonePackage);
        RootManager.requireRoot();
        RootManager.Result crash = RootManager.run("logcat -d -b crash -t 500", 131_072);
        RootManager.Result main = RootManager.run("logcat -d -b main -t 5000", 131_072);
        if (!crash.isSuccess() && !main.isSuccess()) {
            throw new Exception("无法读取系统日志：\n" + RootManager.cleanError(main.output));
        }

        String crashText = crash.output == null || crash.output.trim().isEmpty()
                ? "（Crash 缓冲区为空）" : tail(crash.output, 48_000);
        String related = relatedLog(main.output, clonePackage);
        String time = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA)
                .format(new java.util.Date());
        return "克隆包名: " + clonePackage + "\n采集时间: " + time
                + "\n\n=== Crash 缓冲区 ===\n" + crashText
                + "\n\n=== 主日志中的相关内容 ===\n"
                + (related.isEmpty() ? "（未找到匹配行）" : tail(related, 16_000));
    }

    /**
     * 未 Root 时读不到系统 logcat，硬报“无法读取系统日志”对用户毫无帮助。
     * 这里改为输出管理器自己能确定的设备与分身信息，并告诉用户去分身里导出自带日志。
     */
    private String localCrashLog(String clonePackage) {
        String time = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA)
                .format(new java.util.Date());
        StringBuilder builder = new StringBuilder();
        builder.append("分身包名: ").append(clonePackage).append('\n');
        builder.append("采集时间: ").append(time).append('\n');
        builder.append("Root 状态: 未取得，无法读取系统 logcat / tombstone\n\n");
        builder.append("=== 设备信息 ===\n");
        builder.append("机型: ").append(android.os.Build.MANUFACTURER).append(' ')
                .append(android.os.Build.MODEL).append('\n');
        builder.append("系统: Android ").append(android.os.Build.VERSION.RELEASE)
                .append("（API ").append(android.os.Build.VERSION.SDK_INT).append("）\n");
        builder.append("ABI: ").append(java.util.Arrays.toString(android.os.Build.SUPPORTED_ABIS))
                .append('\n');
        try {
            builder.append("页大小: ")
                    .append(android.system.Os.sysconf(android.system.OsConstants._SC_PAGESIZE))
                    .append(" 字节\n");
        } catch (Throwable ignored) {
            builder.append("页大小: 未知\n");
        }
        builder.append('\n').append("=== 想拿到真正的崩溃原因，请这样做 ===\n");
        builder.append("1. 在桌面上点开这个分身，等它出现“启动失败”；\n");
        builder.append("2. 点失败页上的“保存日志”→ 选一个位置保存；\n");
        builder.append("3. 把保存出来的 txt 发出来即可，里面含内核初始化、内嵌包安装、\n");
        builder.append("   启动、崩溃与设备信息，足以定位问题。\n\n");
        builder.append("Root 设备上点“日志”会直接抓 logcat 与 tombstone。\n");
        return builder.toString();
    }

    private static String relatedLog(String output, String clonePackage) {
        if (output == null || clonePackage == null) return "";
        String packageNeedle = clonePackage.toLowerCase(Locale.ROOT);
        ArrayDeque<String> matches = new ArrayDeque<>();
        for (String line : output.split("\\r?\\n")) {
            String lower = line.toLowerCase(Locale.ROOT);
            if (lower.contains(packageNeedle)
                    || lower.contains("fatal exception")
                    || lower.contains("androidruntime")
                    || lower.contains("blackboxcore")
                    || lower.startsWith("--------- beginning")
                    || lower.contains("process:")
                    || lower.contains("signal ")
                    || lower.contains("backtrace")
                    || lower.contains("abort message")) {
                matches.add(line);
                while (matches.size() > 240) matches.removeFirst();
            }
        }
        return String.join("\n", matches);
    }

    private static String tail(String value, int maxCharacters) {
        if (value == null) return "";
        return value.length() <= maxCharacters
                ? value : value.substring(value.length() - maxCharacters);
    }

    void discoverInstalled() {
        registry.importDiscovered(CloneInventory.discover(context));
    }

    private void discoverRootInstalled() {
        try {
            RootManager.Result result = RootManager.run("pm list packages -f", 262_144);
            if (!result.isSuccess() || result.output == null) return;
            List<CloneInventory.Discovered> discovered = new ArrayList<>();
            for (File apk : CloneInventory.parsePackagePaths(result.output)) {
                File parent = apk.getParentFile();
                if (parent == null || !ClonePackageName.looksLikeClone(parent.getName())) continue;
                CloneInventory.Discovered item = CloneInventory.discoverApk(apk);
                if (item != null) discovered.add(item);
            }
            registry.importDiscovered(discovered);
        } catch (Exception ignored) {
            // PackageManager scanning remains available when a ROM limits pm output.
        }
    }

    void reconcile() throws Exception {
        boolean root = RootManager.isRootAvailable();
        if (root) {
            for (CloneRegistry.Record record : registry.snapshot()) {
                if (record.isSystem() && record.userId <= 0
                        && record.systemUser != null && !record.systemUser.isEmpty()
                        && (CloneRegistry.PREPARING.equals(record.status)
                        || CloneRegistry.ORPHANED.equals(record.status))) {
                    int userId = RootManager.findUserIdByName(record.systemUser);
                    if (userId > 0) registry.setSystemUser(record.id, userId, record.mode);
                }
            }
        }
        registry.reconcile(record -> {
            if (CloneRegistry.ORPHANED.equals(record.status)) {
                if (!root) throw new IOException("无 Root 时无法确认系统分身状态");
                return record.userId > 0
                        ? RootManager.userExists(record.userId)
                        : RootManager.findUserIdByName(record.systemUser) > 0;
            }
            if (!record.isSystem()) {
                try {
                    context.getPackageManager().getPackageInfo(record.clonePackage, 0);
                    return true;
                } catch (PackageManager.NameNotFoundException notInstalled) {
                    return false;
                }
            }
            if (!root) throw new IOException("无 Root 时无法确认系统分身状态");
            RootManager.InstallationState state =
                    RootManager.installationState(record.sourcePackage, record.userId);
            if (state == RootManager.InstallationState.UNKNOWN) {
                throw new IOException("无法确认安装状态");
            }
            return state == RootManager.InstallationState.PRESENT;
        });
        if (root) discoverRootInstalled();
        discoverInstalled();
    }

    private static String message(Exception error) {
        return error.getMessage() == null ? error.toString() : error.getMessage();
    }

    /**
     * Root gives silent installs; without Root every clone goes through the system
     * installer, so the manager must be allowed to request package installs.
     */
    private void ensureInstallCapability() throws Exception {
        if (RootManager.isRootAvailable()) return;
        if (!PackageInstallerBridge.isAvailable(context)) {
            throw new Exception("当前系统既没有 Root，也不支持应用安装会话，无法创建分身。");
        }
        if (!PackageInstallerBridge.canRequestInstalls(context)) {
            throw new Exception("请先在“设置 → 应用 → 木易多开 → 安装未知应用”中允许安装，"
                    + "再回到这里重新创建分身。");
        }
    }

    private RootManager.Result installApks(List<File> apks, boolean bypassLowTargetSdkBlock)
            throws Exception {
        if (RootManager.isRootAvailable()) {
            return RootManager.install(apks, bypassLowTargetSdkBlock);
        }
        return PackageInstallerBridge.install(context, apks);
    }

    private RootManager.InstallationState installationStateOf(String packageName, int userId) {
        if (RootManager.isRootAvailable() && userId > 0) {
            try {
                return RootManager.installationState(packageName, userId);
            } catch (Exception error) {
                return RootManager.InstallationState.UNKNOWN;
            }
        }
        if (userId > 0) return RootManager.InstallationState.UNKNOWN;
        // PackageManager caches may lag a little right after an install commit.
        for (int attempt = 0; attempt < 4; attempt++) {
            try {
                context.getPackageManager().getPackageInfo(packageName, 0);
                return RootManager.InstallationState.PRESENT;
            } catch (PackageManager.NameNotFoundException absent) {
                if (attempt == 3) return RootManager.InstallationState.ABSENT;
                sleepQuietly(250L);
            } catch (RuntimeException error) {
                return RootManager.InstallationState.UNKNOWN;
            }
        }
        return RootManager.InstallationState.UNKNOWN;
    }

    private boolean isPackageInstalled(String packageName) {
        return installationStateOf(packageName, 0) != RootManager.InstallationState.ABSENT;
    }

    private String launcherComponentOf(String packageName, int userId) throws Exception {
        if (RootManager.isRootAvailable() && userId > 0) {
            return RootManager.resolveLauncher(packageName, userId);
        }
        Intent launch = context.getPackageManager().getLaunchIntentForPackage(packageName);
        if (launch == null || launch.getComponent() == null) {
            throw new Exception("用户 " + userId + " 中未找到可启动的桌面组件");
        }
        return launch.getComponent().flattenToShortString();
    }

    private void grantStorageAccess(String packageName) {
        // Without Root the user grants "所有文件访问" manually from system settings.
        if (!RootManager.isRootAvailable()) return;
        RootManager.grantShellStorageAccess(packageName);
    }

    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private static String systemUserName(String sourceLabel, int id) {
        String base = sourceLabel == null || sourceLabel.trim().isEmpty() ? "App" : sourceLabel.trim();
        String name = "分身" + id + "-" + Long.toHexString(System.currentTimeMillis()) + " " + base;
        return name.length() <= 48 ? name : name.substring(0, 48);
    }

    private File copyAsset(String name, File output) throws Exception {
        File temporary = new File(output.getParentFile(), output.getName() + ".tmp");
        try (InputStream input = context.getAssets().open(name);
             FileOutputStream stream = new FileOutputStream(temporary)) {
            byte[] buffer = new byte[128 * 1024];
            int read;
            while ((read = input.read(buffer)) != -1) stream.write(buffer, 0, read);
            stream.getFD().sync();
        }
        if (!temporary.renameTo(output)) {
            if (output.exists() && !output.delete()) throw new Exception("无法更新宿主模板");
            if (!temporary.renameTo(output)) throw new Exception("无法保存宿主模板");
        }
        return output;
    }

    private static byte[] readManifest(File apk) throws Exception {
        try (ZipFile zip = new ZipFile(apk)) {
            ZipEntry manifest = zip.getEntry("AndroidManifest.xml");
            if (manifest == null) throw new Exception("宿主模板缺少 AndroidManifest.xml");
            try (InputStream input = zip.getInputStream(manifest)) {
                return readAll(input);
            }
        }
    }

    private static boolean sameSignatures(Signature[] first, Signature[] second) {
        if (first == null || second == null || first.length != second.length) return false;
        for (int i = 0; i < first.length; i++) {
            if (!first[i].equals(second[i])) return false;
        }
        return true;
    }

    static Map<String, File> shellPayloadAssets(List<File> sourceApks) throws Exception {
        if (sourceApks == null || sourceApks.isEmpty()) {
            throw new Exception("原应用没有可内嵌的 APK");
        }
        Map<String, File> assets = new LinkedHashMap<>();
        assets.put("assets/payload/base.apk", sourceApks.get(0));
        for (int i = 1; i < sourceApks.size(); i++) {
            File split = sourceApks.get(i);
            if (!split.isFile() || !split.canRead()) {
                throw new Exception("无法读取 Split APK：" + split);
            }
            String safeName = split.getName().replaceAll("[^A-Za-z0-9._-]", "_");
            if (safeName.isEmpty()) safeName = "split.apk";
            String assetName = String.format(Locale.ROOT, "assets/payload/splits/split_%03d_%s",
                    i, safeName);
            assets.put(assetName, split);
        }
        return assets;
    }

    private static List<File> sourceApks(ApplicationInfo info) throws Exception {
        List<File> result = new ArrayList<>();
        if (info.sourceDir == null) throw new Exception("无法读取原应用 APK 路径");
        addApk(result, info.sourceDir);
        if (info.splitSourceDirs != null) {
            for (String path : info.splitSourceDirs) addApk(result, path);
        }
        return result;
    }

    private static void addApk(List<File> result, String path) throws Exception {
        File file = new File(path);
        if (!file.isFile() || !file.canRead()) throw new Exception("无法读取 APK：" + path);
        result.add(file);
    }

    private static byte[] readAll(InputStream input) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[64 * 1024];
        int read;
        while ((read = input.read(buffer)) != -1) out.write(buffer, 0, read);
        return out.toByteArray();
    }

    private static String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.CHINA, "%.1f KB", bytes / 1024.0);
        if (bytes < 1024L * 1024 * 1024) return String.format(Locale.CHINA, "%.1f MB", bytes / 1024.0 / 1024);
        return String.format(Locale.CHINA, "%.2f GB", bytes / 1024.0 / 1024 / 1024);
    }

    private static void deleteRecursively(File file) {
        if (file == null || !file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) for (File child : children) deleteRecursively(child);
        file.delete();
    }
}
