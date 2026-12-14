package com.qodercn.multispace;

import android.content.Context;
import android.content.pm.ApplicationInfo;

import java.io.File;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 创建分身前的兼容性预检。
 *
 * <p>有两类应用注定跑不起来，而这两件事都可以在创建之前判断出来，避免用户白等 45 秒：
 * <ul>
 *     <li>应用自身在运行时检测“我在别的应用进程里”，然后主动退出（虚拟运行环境换谁都一样）；</li>
 *     <li>应用被加固过，加固的 native 库只认真实安装，加载后直接 SIGSEGV。</li>
 * </ul>
 */
final class AppCompatibility {

    /** 已实测确认禁止分身的应用（连系统自带的应用双开都会被拦下）。 */
    private static final Map<String, String> BLOCKED = new LinkedHashMap<>();

    static {
        // vivo 自带分身（user 999）里启动后，应用自己弹「[0013] 检测到当前环境暂不支持本应用正常运行」并退出。
        BLOCKED.put("com.sinovatech.unicom.ui",
                "中国联通会在启动时检测分身环境，实测连系统自带的应用双开会弹「[0013]」并自动退出");
    }

    /**
     * 加固特征：原生库文件名 → 加固厂商。
     * 只有文件名本身会变的情况才用 {@code *} 通配，其余一律精确匹配，避免把
     * {@code libexecutor.so} 这类普通库误判成爱加密。
     */
    private static final String[][] HARDENING = {
            {"libdexhelper.so", "360加固"},
            {"libjiagu*", "360加固"},
            {"libshella*", "腾讯乐固"},
            {"libshellx*", "腾讯乐固"},
            {"libsecshell.so", "梆梆加固"},
            {"libsecexe.so", "梆梆加固"},
            {"libsecmain.so", "梆梆加固"},
            {"libexec.so", "爱加密"},
            {"libexecmain.so", "爱加密"},
            {"libmobisec.so", "阿里聚安全"},
            {"libnesec.so", "网易易盾"},
            {"libbaiduprotect.so", "百度加固"},
            {"libchaosvmp.so", "娜迦加固"},
            {"libddog.so", "娜迦加固"},
            {"libfdog.so", "娜迦加固"},
    };

    static final class Report {
        final String blockedReason;
        final String hardening;

        Report(String blockedReason, String hardening) {
            this.blockedReason = blockedReason;
            this.hardening = hardening;
        }

        boolean blocked() {
            return blockedReason != null;
        }

        boolean hardened() {
            return hardening != null;
        }

        /** 拼在“选择分身方式”弹窗里的提示，没有风险时返回空串。 */
        String warning() {
            StringBuilder builder = new StringBuilder();
            if (blockedReason != null) {
                builder.append("\n\n⚠ 已知不支持分身：").append(blockedReason)
                        .append("。\n这类限制由应用自己实现，换成系统分身或其它多开工具结果一样，继续创建大概率只能看到应用自己退出。");
            }
            if (hardening != null) {
                builder.append("\n\n⚠ 已检测到加固：").append(hardening)
                        .append("。\n加固的原生库经常只认真实安装，在虚拟内核里可能直接崩溃或一直白屏。\n建议优先试「系统分身」，或使用系统自带的应用双开。");
            }
            return builder.toString();
        }
    }

    private AppCompatibility() { }

    static Report inspect(Context context, String packageName) {
        return new Report(blockedReason(packageName), detectHardening(context, packageName));
    }

    static boolean isBlocked(String packageName) {
        return blockedReason(packageName) != null;
    }

    static String blockedReason(String packageName) {
        if (packageName == null) return null;
        return BLOCKED.get(packageName);
    }

    /** 扫 APK（含 Split）里的原生库名，识别常见加固；读不到就当没有。 */
    static String detectHardening(Context context, String packageName) {
        if (context == null || packageName == null) return null;
        try {
            ApplicationInfo info = context.getPackageManager().getApplicationInfo(packageName, 0);
            Set<String> paths = new LinkedHashSet<>();
            if (info.sourceDir != null) paths.add(info.sourceDir);
            if (info.splitSourceDirs != null) Collections.addAll(paths, info.splitSourceDirs);
            for (String path : paths) {
                String found = scanApk(new File(path));
                if (found != null) return found;
            }
        } catch (Throwable ignored) {
            // 读不到包信息（已卸载、权限受限）时不阻断创建流程。
        }
        return null;
    }

    private static String scanApk(File apk) {
        if (apk == null || !apk.isFile()) return null;
        try (ZipFile zip = new ZipFile(apk)) {
            java.util.Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                String name = entries.nextElement().getName().toLowerCase(Locale.ROOT);
                if (!name.startsWith("lib/")) continue;
                int slash = name.lastIndexOf('/');
                String base = slash < 0 ? name : name.substring(slash + 1);
                String vendor = hardeningOf(base);
                if (vendor != null) return vendor;
            }
        } catch (Throwable ignored) {
            // 损坏或加密的 zip 直接跳过。
        }
        return null;
    }

    private static String hardeningOf(String baseName) {
        for (String[] row : HARDENING) {
            String signature = row[0];
            if (signature.endsWith("*")) {
                if (baseName.startsWith(signature.substring(0, signature.length() - 1))) {
                    return row[1];
                }
            } else if (baseName.equals(signature)) {
                return row[1];
            }
        }
        return null;
    }
}
