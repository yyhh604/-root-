package com.qodercn.multispace;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.UserHandle;
import android.os.UserManager;
import android.provider.Settings;

import java.io.File;

/**
 * 跨机型、跨 Android 版本的能力探测与路线选择。
 *
 * <p>多开这件事在不同手机上可用手段完全不一样：有 Root 的可以直接建第二用户，没 Root 的要看
 * 系统有没有工作资料入口，再不行就只能落到厂商自带的应用分身，最后才是本应用的虚拟容器。
 * 这里把判断集中到一处，界面只按探测结果给出可用的那一条，不再靠“某品牌大概行/不行”的猜测。
 */
final class DeviceRoutes {

    /** 常见 su 路径，只做存在性探测，不主动执行任何命令。 */
    private static final String[] SU_PATHS = {
            "/system/bin/su", "/system/xbin/su", "/sbin/su", "/su/bin/su",
            "/system/sbin/su", "/vendor/bin/su", "/debug_ramdisk/su"
    };

    private DeviceRoutes() { }

    static boolean hasRoot() {
        try {
            for (String path : SU_PATHS) {
                if (new File(path).exists()) return true;
            }
            Process process = Runtime.getRuntime().exec(new String[]{"sh", "-c", "id"});
            java.io.BufferedReader reader = new java.io.BufferedReader(
                    new java.io.InputStreamReader(process.getInputStream()));
            String line = reader.readLine();
            reader.close();
            process.destroy();
            return line != null && line.contains("uid=0");
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 除自己之外还能看到的用户/资料数量：厂商应用分身、工作资料、第二用户都会出现在这里。 */
    static int otherProfiles(Context context) {
        UserManager users = (UserManager) context.getSystemService(Context.USER_SERVICE);
        if (users == null) return 0;
        int count = 0;
        try {
            for (UserHandle handle : users.getUserProfiles()) {
                if (!handle.equals(android.os.Process.myUserHandle())) count++;
            }
        } catch (Throwable ignored) {
            // 权限不足时当作没探测到。
        }
        return count;
    }

    /** 厂商的“应用分身 / 应用双开 / 克隆应用”设置页，找不到就退到系统设置。 */
    static Intent dualAppIntent(Context context) {
        String[][] candidates = {
                {"com.vivo.settings", "com.vivo.settings.Settings$AppCloneActivity"},
                {"com.vivo.settings", "com.vivo.settings.Settings$AppTwinActivity"},
                {"com.coloros.safecenter", "com.coloros.safecenter.apps.track.CloneAppActivity"},
                {"com.oplus.settings", "com.oplus.settings.Settings$CloneAppActivity"},
                {"com.miui.securitycenter", "com.miui.permcenter.apps.AppCloneActivity"},
                {"com.huawei.systemmanager", "com.huawei.systemmanager.appcontrol.activity.AppTwinActivity"},
                {"com.hihonor.systemmanager", "com.hihonor.systemmanager.appcontrol.activity.AppTwinActivity"},
                {"com.samsung.android.settings", "com.samsung.android.settings.appinfo.DualAppActivity"}
        };
        PackageManager manager = context.getPackageManager();
        for (String[] candidate : candidates) {
            Intent intent = new Intent();
            intent.setComponent(new ComponentName(candidate[0], candidate[1]));
            ResolveInfo resolved = manager.resolveActivity(intent, 0);
            if (resolved != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                return intent;
            }
        }
        Intent fallback = new Intent(Settings.ACTION_SETTINGS);
        fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return fallback;
    }

    /** 这台机器上微信 / QQ 最靠谱的一条路线。 */
    static String recommendedRoute(Context context) {
        if (WorkProfile.insideProfile(context)) return "工作资料内";
        if (hasRoot()) return "Root 系统分身（第二用户 / 克隆资料），可多份真实安装";
        if (WorkProfile.provisioningSupported(context)) return "工作资料真装（免 Root，一份真实安装）";
        if (otherProfiles(context) > 0) return "厂商自带应用分身（本机已有分身用户）";
        return "只能用虚拟容器跑轻量应用；微信 / QQ 请用厂商自带的应用分身";
    }

    /** 自检文本，直接贴给用户看。 */
    static String summary(Context context) {
        StringBuilder builder = new StringBuilder();
        builder.append("Android ").append(Build.VERSION.RELEASE)
                .append("（API ").append(Build.VERSION.SDK_INT).append("）")
                .append(" · ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n');
        builder.append("Root：").append(hasRoot() ? "有" : "无").append('\n');
        builder.append("工作资料入口：")
                .append(WorkProfile.provisioningSupported(context) ? "有" : "无").append('\n');
        builder.append("已有附加用户/分身：").append(otherProfiles(context)).append(" 个\n");
        builder.append("推荐路线：").append(recommendedRoute(context));
        return builder.toString();
    }
}
