package com.qodercn.multispace;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.os.Build;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Installs and removes clones through the system PackageInstaller so the manager
 * works on devices without root. The user confirms each action in the system UI.
 */
final class PackageInstallerBridge {
    private static final String ACTION_INSTALL_RESULT =
            "com.qodercn.multispace.action.INSTALL_RESULT";
    private static final String ACTION_UNINSTALL_RESULT =
            "com.qodercn.multispace.action.UNINSTALL_RESULT";
    private static final long INSTALL_TIMEOUT_MS = 300_000L;
    private static final long UNINSTALL_TIMEOUT_MS = 120_000L;
    /**
     * PackageInstaller.EXTRA_INTENT is a hidden field, so the documented Intent key
     * is used. It carries the installer confirmation screen for
     * STATUS_PENDING_USER_ACTION on Android 12 and newer.
     */
    private static final String EXTRA_CONFIRMATION = Intent.EXTRA_INTENT;
    /** Legacy hidden key used by some ROM builds. */
    private static final String EXTRA_CONFIRMATION_LEGACY = "android.content.pm.extra.INTENT";

    private PackageInstallerBridge() { }

    static boolean isAvailable(Context context) {
        try {
            return context.getPackageManager().getPackageInstaller() != null;
        } catch (RuntimeException error) {
            return false;
        }
    }

    /** Whether this manager may currently ask the system to install packages. */
    static boolean canRequestInstalls(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false;
        try {
            return context.getPackageManager().canRequestPackageInstalls();
        } catch (RuntimeException error) {
            return false;
        }
    }

    static RootManager.Result install(Context context, List<File> apks) {
        if (apks == null || apks.isEmpty()) {
            return new RootManager.Result(1, "没有可安装的 APK");
        }
        PackageInstaller installer;
        try {
            installer = context.getPackageManager().getPackageInstaller();
        } catch (RuntimeException error) {
            return new RootManager.Result(1, "无法连接系统安装器：" + error.getMessage());
        }
        if (installer == null) return new RootManager.Result(1, "当前系统不支持安装会话");

        final CountDownLatch latch = new CountDownLatch(1);
        final int[] status = {PackageInstaller.STATUS_FAILURE};
        final String[] message = {""};
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context receiverContext, Intent intent) {
                if (intent == null || !ACTION_INSTALL_RESULT.equals(intent.getAction())) return;
                int reported = intent.getIntExtra(PackageInstaller.EXTRA_STATUS,
                        PackageInstaller.STATUS_FAILURE);
                if (reported == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                    // Some ROMs do not bring up the confirmation UI themselves; the
                    // installer hands the app an Intent that has to be launched.
                    Intent confirmation = pendingUserAction(intent);
                    if (confirmation == null && sendPendingIntentExtra(intent)) return;
                    if (confirmation == null) {
                        status[0] = PackageInstaller.STATUS_FAILURE;
                        android.util.Log.w("MultiSpaceInstaller",
                                "pending action without intent: " + describeExtras(intent));
                        message[0] = "系统没有提供安装确认界面（" + describeExtras(intent) + "）";
                        latch.countDown();
                        return;
                    }
                    android.util.Log.i("MultiSpaceInstaller", "launching confirmation screen");
                    if (!startConfirmation(context, confirmation)) {
                        status[0] = PackageInstaller.STATUS_FAILURE;
                        message[0] = "无法打开系统安装界面，请检查系统是否禁止了“后台弹出界面”";
                        latch.countDown();
                    }
                    return;
                }
                status[0] = reported;
                String detail = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                message[0] = detail == null ? "" : detail;
                latch.countDown();
            }
        };

        int sessionId = -1;
        boolean registered = false;
        try {
            PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                    PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            String packageName = archivePackageName(context, apks.get(0));
            if (packageName != null) params.setAppPackageName(packageName);
            sessionId = installer.createSession(params);
            register(context, receiver, new IntentFilter(ACTION_INSTALL_RESULT));
            registered = true;
            try (PackageInstaller.Session session = installer.openSession(sessionId)) {
                for (int i = 0; i < apks.size(); i++) {
                    File apk = apks.get(i);
                    String entry = i == 0 ? "base.apk" : "split_" + i + ".apk";
                    try (InputStream input = new FileInputStream(apk);
                         OutputStream output = session.openWrite(entry, 0, apk.length())) {
                        copy(input, output);
                        session.fsync(output);
                    }
                }
                session.commit(resultIntent(context, ACTION_INSTALL_RESULT).getIntentSender());
            }
            if (!latch.await(INSTALL_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                abandon(installer, sessionId);
                return new RootManager.Result(1, "等待安装确认超时，请重新点击创建");
            }
            return outcome(status[0], message[0]);
        } catch (SecurityException error) {
            return new RootManager.Result(1, "系统拒绝了安装请求，请允许“木易多开”安装未知应用后重试。\n\n"
                    + error.getMessage());
        } catch (Exception error) {
            return new RootManager.Result(1, "系统安装失败：" + describe(error));
        } finally {
            if (registered) {
                try {
                    context.unregisterReceiver(receiver);
                } catch (RuntimeException ignored) {
                    // The receiver is already gone when the process was re-created.
                }
            }
        }
    }

    static RootManager.Result uninstall(Context context, String packageName) {
        PackageInstaller installer;
        try {
            installer = context.getPackageManager().getPackageInstaller();
        } catch (RuntimeException error) {
            return new RootManager.Result(1, "无法连接系统安装器：" + error.getMessage());
        }
        if (installer == null) return new RootManager.Result(1, "当前系统不支持卸载会话");

        final CountDownLatch latch = new CountDownLatch(1);
        final int[] status = {PackageInstaller.STATUS_FAILURE};
        final String[] message = {""};
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context receiverContext, Intent intent) {
                if (intent == null || !ACTION_UNINSTALL_RESULT.equals(intent.getAction())) return;
                int reported = intent.getIntExtra(PackageInstaller.EXTRA_STATUS,
                        PackageInstaller.STATUS_FAILURE);
                if (reported == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                    Intent confirmation = pendingUserAction(intent);
                    if (confirmation == null && sendPendingIntentExtra(intent)) return;
                    if (confirmation == null || !startConfirmation(context, confirmation)) {
                        status[0] = PackageInstaller.STATUS_FAILURE;
                        message[0] = "无法打开系统卸载界面（" + describeExtras(intent) + "）";
                        latch.countDown();
                    }
                    return;
                }
                status[0] = reported;
                String detail = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                message[0] = detail == null ? "" : detail;
                latch.countDown();
            }
        };
        boolean registered = false;
        try {
            register(context, receiver, new IntentFilter(ACTION_UNINSTALL_RESULT));
            registered = true;
            installer.uninstall(packageName,
                    resultIntent(context, ACTION_UNINSTALL_RESULT).getIntentSender());
            if (!latch.await(UNINSTALL_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                return new RootManager.Result(1, "等待卸载确认超时，请重试");
            }
            if (status[0] == PackageInstaller.STATUS_SUCCESS) {
                return new RootManager.Result(0, "success");
            }
            if (status[0] == PackageInstaller.STATUS_FAILURE_ABORTED) {
                return new RootManager.Result(1, "已取消卸载");
            }
            return new RootManager.Result(1, "系统卸载失败：" + statusText(status[0], message[0]));
        } catch (Exception error) {
            return new RootManager.Result(1, "系统卸载失败：" + describe(error));
        } finally {
            if (registered) {
                try {
                    context.unregisterReceiver(receiver);
                } catch (RuntimeException ignored) {
                    // The receiver is already gone when the process was re-created.
                }
            }
        }
    }

    private static void register(Context context, BroadcastReceiver receiver, IntentFilter filter) {
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            context.registerReceiver(receiver, filter);
        }
    }

    private static android.app.PendingIntent resultIntent(Context context, String action) {
        Intent intent = new Intent(action).setPackage(context.getPackageName());
        int flags = android.app.PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            flags |= android.app.PendingIntent.FLAG_MUTABLE;
        }
        return android.app.PendingIntent.getBroadcast(context, action.hashCode(), intent, flags);
    }

    /**
     * The confirmation Intent carried by STATUS_PENDING_USER_ACTION. Not every ROM
     * launches the installer UI on its own, so the app has to start it.
     */
    private static Intent pendingUserAction(Intent intent) {
        Intent confirmation = readIntentExtra(intent, EXTRA_CONFIRMATION);
        if (confirmation == null) {
            confirmation = readIntentExtra(intent, EXTRA_CONFIRMATION_LEGACY);
        }
        if (confirmation == null) confirmation = firstIntentExtra(intent);
        return confirmation;
    }

    private static Intent readIntentExtra(Intent intent, String key) {
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                return intent.getParcelableExtra(key, Intent.class);
            }
            @SuppressWarnings("deprecation")
            Object value = intent.getParcelableExtra(key);
            return value instanceof Intent ? (Intent) value : null;
        } catch (RuntimeException error) {
            return null;
        }
    }

    /** A few builds wrap the confirmation screen in a PendingIntent instead. */
    private static boolean sendPendingIntentExtra(Intent intent) {
        try {
            android.os.Bundle extras = intent.getExtras();
            if (extras == null) return false;
            for (String key : extras.keySet()) {
                Object value = extras.get(key);
                if (value instanceof android.app.PendingIntent) {
                    try {
                        ((android.app.PendingIntent) value).send();
                        return true;
                    } catch (android.app.PendingIntent.CanceledException canceled) {
                        return false;
                    }
                }
            }
        } catch (RuntimeException ignored) {
            // Treated as a missing confirmation screen by the caller.
        }
        return false;
    }

    /** ROM builds disagree on the key, so the container is inspected as a whole. */
    private static Intent firstIntentExtra(Intent intent) {
        android.os.Bundle extras;
        try {
            extras = intent.getExtras();
        } catch (RuntimeException error) {
            return null;
        }
        if (extras == null) return null;
        try {
            for (String key : extras.keySet()) {
                Object value = extras.get(key);
                if (value instanceof Intent) return (Intent) value;
            }
        } catch (RuntimeException ignored) {
            // Unreadable bundle: reported as a missing confirmation screen.
        }
        return null;
    }

    /** Extra names and value types, used to explain a missing confirmation screen. */
    private static String describeExtras(Intent intent) {
        try {
            android.os.Bundle extras = intent.getExtras();
            if (extras == null || extras.isEmpty()) return "回调未携带任何数据";
            StringBuilder text = new StringBuilder();
            for (String key : extras.keySet()) {
                Object value = extras.get(key);
                if (text.length() > 0) text.append("，");
                text.append(key).append('=')
                        .append(value == null ? "null" : value.getClass().getSimpleName());
            }
            return text.toString();
        } catch (RuntimeException error) {
            return "回调数据无法读取";
        }
    }

    private static boolean startConfirmation(Context context, Intent confirmation) {
        final boolean[] started = {false};
        final CountDownLatch startedLatch = new CountDownLatch(1);
        Runnable launch = () -> {
            try {
                Intent intent = new Intent(confirmation);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(intent);
                started[0] = true;
            } catch (RuntimeException error) {
                // Reported to the caller as a failed confirmation.
                android.util.Log.w("MultiSpaceInstaller", "cannot start confirmation", error);
            } finally {
                startedLatch.countDown();
            }
        };
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            launch.run();
        } else {
            new android.os.Handler(android.os.Looper.getMainLooper()).post(launch);
        }
        try {
            startedLatch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
        return started[0];
    }

    private static String archivePackageName(Context context, File apk) {
        try {
            android.content.pm.PackageInfo info = context.getPackageManager()
                    .getPackageArchiveInfo(apk.getAbsolutePath(), 0);
            return info == null ? null : info.packageName;
        } catch (RuntimeException error) {
            return null;
        }
    }

    private static void copy(InputStream input, OutputStream output) throws IOException {
        byte[] buffer = new byte[128 * 1024];
        int read;
        while ((read = input.read(buffer)) != -1) output.write(buffer, 0, read);
    }

    private static void abandon(PackageInstaller installer, int sessionId) {
        if (sessionId < 0) return;
        try {
            installer.abandonSession(sessionId);
        } catch (RuntimeException ignored) {
            // The system already cleaned the abandoned session.
        }
    }

    private static RootManager.Result outcome(int status, String message) {
        if (status == PackageInstaller.STATUS_SUCCESS) return new RootManager.Result(0, "success");
        return new RootManager.Result(1, statusText(status, message));
    }

    private static String statusText(int status, String message) {
        String detail = message == null || message.trim().isEmpty() ? "" : "\n\n" + message.trim();
        switch (status) {
            case PackageInstaller.STATUS_FAILURE_ABORTED:
                return "已取消安装";
            case PackageInstaller.STATUS_FAILURE_BLOCKED:
                return "系统拦截了安装：请在“设置 → 应用 → 木易多开 → 安装未知应用”中允许后重试"
                        + "（部分系统还需关闭“未知来源应用受限设置”）" + detail;
            case PackageInstaller.STATUS_FAILURE_CONFLICT:
                return "安装冲突：系统中已存在同包名的不同签名版本，请先卸载后重试" + detail;
            case PackageInstaller.STATUS_FAILURE_INCOMPATIBLE:
                return "此分身与当前系统不兼容，无法安装" + detail;
            case PackageInstaller.STATUS_FAILURE_STORAGE:
                return "存储空间不足或存储不可用，请清理后重试" + detail;
            case PackageInstaller.STATUS_FAILURE_INVALID:
                return "安装包无效，请重新创建分身" + detail;
            case PackageInstaller.STATUS_PENDING_USER_ACTION:
                return "安装未完成：请在弹出的系统安装界面点击“安装”" + detail;
            default:
                return "系统安装失败（状态 " + status + "）" + detail;
        }
    }

    private static String describe(Exception error) {
        String message = error.getMessage();
        return message == null || message.trim().isEmpty() ? error.toString() : message;
    }
}
