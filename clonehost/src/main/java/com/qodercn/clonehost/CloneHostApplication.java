package com.qodercn.clonehost;

import android.app.Application;
import android.content.Context;
import android.content.pm.PackageManager;

import java.io.File;

import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.app.configuration.ClientConfiguration;
import top.niunaijun.blackbox.core.env.BEnvironment;

public final class CloneHostApplication extends Application
        implements Application.ActivityLifecycleCallbacks {
    private static final String CRASH_FILE = "last-crash.txt";
    private BlackBoxCore blackBox;
    private Exception initializationError;
    private boolean corePrepared;
    private volatile long lastGuestResumeAt;
    private volatile String lastGuestActivity = "";
    private volatile boolean guestForeground;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        StartupTrace.record("attachBaseContext 开始");
        try {
            blackBox = BlackBoxCore.get();
            blackBox.doAttachBaseContext(this, new ClientConfiguration() {
                @Override
                public String getHostPackageName() {
                    return CloneHostApplication.this.getPackageName();
                }

                /**
                 * The engine's own splash only shows the package name and never
                 * reports why a guest failed, so the launch screen stays ours.
                 */
                @Override
                public boolean isEnableLauncherActivity() {
                    return false;
                }

                @Override
                public boolean requestInstallPackage(File file, int userId) {
                    return false;
                }

                @Override
                public String getLogSenderChatId() {
                    // This build never uploads crash logs or logcat automatically.
                    return null;
                }
            });
        } catch (Throwable error) {
            initializationError = error instanceof Exception
                    ? (Exception) error : new RuntimeException(error);
            StartupTrace.record("内核 attach 失败: " + error);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        StartupTrace.record("Application.onCreate");
        registerActivityLifecycleCallbacks(this);
        installCrashRecorder();
        if (blackBox != null && initializationError == null) {
            try {
                if (!blackBox.isMainProcess()) {
                    blackBox.doCreate();
                    StartupTrace.record("内核 doCreate 完成");
                }
                // Main-process native and ActivityThread hooks are prepared by the
                // launch worker, after the loading UI is visible.
            } catch (Throwable error) {
                initializationError = error instanceof Exception
                        ? (Exception) error : new RuntimeException(error);
                StartupTrace.record("内核 onCreate 失败: " + error);
            }
        }
    }

    /** True once an activity of the cloned app (not our own shell UI) came up. */
    boolean guestActivityVisible() {
        return lastGuestResumeAt > 0L;
    }

    /** True while an activity of the cloned app is the one on screen. */
    boolean guestForeground() {
        return guestForeground;
    }

    long lastGuestResumeAt() {
        return lastGuestResumeAt;
    }

    String guestActivityName() {
        return lastGuestActivity;
    }

    private static boolean isGuestActivity(String name) {
        return !name.startsWith("com.qodercn.clonehost")
                && !name.startsWith("top.niunaijun.blackbox");
    }

    @Override
    public void onActivityResumed(android.app.Activity activity) {
        String name = activity.getClass().getName();
        // Our own launch screen and the engine's plumbing are not the guest app.
        if (!isGuestActivity(name)) {
            guestForeground = false;
            return;
        }
        lastGuestActivity = name;
        lastGuestResumeAt = System.currentTimeMillis();
        guestForeground = true;
        StartupTrace.record("分身界面已显示: " + name);
        requestHighRefreshRate(activity);
    }

    @Override
    public void onActivityPaused(android.app.Activity activity) {
        if (isGuestActivity(activity.getClass().getName())) guestForeground = false;
    }

    @Override
    public void onActivityStopped(android.app.Activity activity) {
        if (isGuestActivity(activity.getClass().getName())) guestForeground = false;
    }

    /**
     * Some ROMs pin third-party packages to 60Hz unless the app asks for more, so a
     * native 120Hz app turns into a stuttering 60Hz clone. Asking the window for the
     * panel maximum is harmless when the display cannot do it.
     */
    @SuppressWarnings("deprecation")
    private void requestHighRefreshRate(android.app.Activity activity) {
        try {
            float panelRate = 120f;
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R
                    && activity.getDisplay() != null) {
                panelRate = Math.max(panelRate,
                        activity.getDisplay().getMode().getRefreshRate());
            }
            android.view.WindowManager.LayoutParams attributes =
                    activity.getWindow().getAttributes();
            if (attributes.preferredRefreshRate < panelRate) {
                attributes.preferredRefreshRate = panelRate;
                activity.getWindow().setAttributes(attributes);
            }
        } catch (Throwable ignored) {
            // Frame rate is a hint; never let it break the launch.
        }
    }

    /**
     * A guest crash kills this process, so the report is written to disk first and
     * shown on the next launch instead of ending in an endless loading screen.
     */
    private void installCrashRecorder() {
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            StartupTrace.record("未捕获异常，线程 " + thread.getName() + "：" + error);
            try (java.io.PrintWriter out = new java.io.PrintWriter(
                    new java.io.FileWriter(new File(getFilesDir(), CRASH_FILE), false))) {
                out.println("线程：" + thread.getName());
                error.printStackTrace(out);
                out.flush();
            } catch (Throwable ignored) {
                // The crash report is best effort only.
            }
            if (previous != null) previous.uncaughtException(thread, error);
        });
    }

    @Override
    public void onActivityCreated(android.app.Activity activity, android.os.Bundle savedState) { }

    @Override
    public void onActivityStarted(android.app.Activity activity) { }

    @Override
    public void onActivitySaveInstanceState(android.app.Activity activity, android.os.Bundle outState) { }

    @Override
    public void onActivityDestroyed(android.app.Activity activity) { }

    BlackBoxCore requireBlackBox() throws Exception {
        if (initializationError != null) {
            throw new Exception("分身内核初始化失败：" + initializationError.getMessage(),
                    initializationError);
        }
        if (blackBox == null) throw new Exception("分身内核未初始化");
        return blackBox;
    }

    synchronized void prepareForLaunch() throws Exception {
        if (corePrepared) return;
        BEnvironment.load();
        requireBlackBox().doCreateWithoutServiceInit();
        corePrepared = true;
    }

    String sourcePackage() throws Exception {
        return parseSourcePackage(applicationMetadata("com.qodercn.multispace.source"));
    }

    private String applicationMetadata(String key) throws Exception {
        try {
            android.content.pm.ApplicationInfo info = getPackageManager().getApplicationInfo(
                    getPackageName(), PackageManager.GET_META_DATA);
            if (info.metaData == null) throw new Exception("宿主 APK 中缺少控制信息");
            String value = info.metaData.getString(key);
            if (value == null || value.isEmpty()) throw new Exception("宿主 APK 中缺少 " + key);
            return value;
        } catch (PackageManager.NameNotFoundException error) {
            throw new Exception("无法读取宿主 APK 信息", error);
        }
    }

    static String parseSourcePackage(String marker) throws Exception {
        if (marker == null) throw new Exception("宿主 APK 中缺少原应用信息");
        String payload = marker;
        if (marker.startsWith("1|") || marker.startsWith("2|")) {
            payload = marker.substring(2);
        }
        int separator = payload.indexOf('|');
        if (separator <= 0 || separator == payload.length() - 1) {
            throw new Exception("宿主 APK 中的原应用信息无效");
        }
        return payload.substring(0, separator);
    }
}
