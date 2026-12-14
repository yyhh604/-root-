package com.qodercn.clonehost;

import android.content.Context;
import android.content.pm.PackageManager;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;

/**
 * 启动过程的内存日志。故意只存在内存里：分身崩溃会带走整个进程，落盘写到一半也可能
 * 被截断，而用户真正能拿走日志的时机是“启动失败页”还活着的时候，那时导出即可。
 */
final class StartupTrace {
    private static final int LIMIT = 240;
    private static final ArrayDeque<String> LINES = new ArrayDeque<>();
    private static final long START = System.currentTimeMillis();

    private StartupTrace() { }

    static synchronized void record(String message) {
        if (message == null) return;
        long elapsed = System.currentTimeMillis() - START;
        LINES.addLast(String.format(Locale.CHINA, "[%7.2fs] %s", elapsed / 1000.0, message));
        while (LINES.size() > LIMIT) LINES.removeFirst();
    }

    static synchronized String dump() {
        if (LINES.isEmpty()) return "（暂无记录）";
        StringBuilder builder = new StringBuilder();
        for (String line : LINES) builder.append(line).append('\n');
        return builder.toString();
    }

    /** 导出用的完整报告：设备信息 + 启动过程 + 失败详情。 */
    static String report(Context context, String failure) {
        StringBuilder builder = new StringBuilder();
        builder.append("MultiSpace 分身启动日志\n");
        builder.append("生成时间: ")
                .append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA)
                        .format(new Date())).append('\n');
        if (context != null) {
            builder.append("宿主包名: ").append(context.getPackageName()).append('\n');
            builder.append("宿主版本: ");
            try {
                android.content.pm.PackageInfo info = context.getPackageManager()
                        .getPackageInfo(context.getPackageName(), 0);
                builder.append(info.versionName).append("（").append(info.versionCode).append("）\n");
            } catch (PackageManager.NameNotFoundException error) {
                builder.append("未知\n");
            }
            String source = "未知";
            try {
                if (context.getApplicationContext() instanceof CloneHostApplication) {
                    source = ((CloneHostApplication) context.getApplicationContext()).sourcePackage();
                }
            } catch (Throwable ignored) {
                // 元数据缺失本身就是失败原因之一，下面会体现在启动过程里。
            }
            builder.append("原应用包名: ").append(source).append('\n');
        }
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
        builder.append("\n=== 启动过程 ===\n").append(dump());
        if (failure != null && !failure.isEmpty()) {
            builder.append("\n=== 失败详情 ===\n").append(failure).append('\n');
        }
        return builder.toString();
    }
}
