package com.qodercn.clonehost;

import android.app.Application;
import android.content.Context;
import android.content.pm.PackageManager;

import java.io.File;

import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.app.configuration.ClientConfiguration;
import top.niunaijun.blackbox.core.env.BEnvironment;

public final class CloneHostApplication extends Application {
    private BlackBoxCore blackBox;
    private Exception initializationError;
    private boolean corePrepared;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        try {
            blackBox = BlackBoxCore.get();
            blackBox.doAttachBaseContext(this, new ClientConfiguration() {
                @Override
                public String getHostPackageName() {
                    return CloneHostApplication.this.getPackageName();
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
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        if (blackBox != null && initializationError == null) {
            try {
                if (!blackBox.isMainProcess()) {
                    blackBox.doCreate();
                }
                // Main-process native and ActivityThread hooks are prepared by the
                // launch worker, after the loading UI is visible.
            } catch (Throwable error) {
                initializationError = error instanceof Exception
                        ? (Exception) error : new RuntimeException(error);
            }
        }
    }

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
