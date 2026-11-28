package com.qodercn.clonehost;

import android.app.Activity;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.graphics.Color;
import android.os.Bundle;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import com.qodercn.multispace.clonehost.R;
import top.niunaijun.blackbox.entity.pm.InstallResult;

public final class LaunchActivity extends Activity {
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private CloneHostApplication application;
    private TextView status;
    private ProgressBar progress;
    private Button retry;
    private volatile boolean running;
    private volatile boolean destroyed;
    private volatile int launchAttempt;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Color.rgb(247, 248, 250));
        getWindow().setNavigationBarColor(Color.WHITE);
        application = (CloneHostApplication) getApplication();
        buildUi();
        startLaunch();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(Color.rgb(247, 248, 250));
        root.setPadding(dp(24), dp(32), dp(24), dp(32));

        ImageView icon = new ImageView(this);
        icon.setImageResource(R.mipmap.ic_launcher);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(80), dp(80));
        iconParams.bottomMargin = dp(24);
        icon.setLayoutParams(iconParams);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        root.addView(icon);

        TextView title = text(getString(R.string.clone_host_name), 22, Color.rgb(27, 31, 38), true);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleParams.bottomMargin = dp(10);
        title.setLayoutParams(titleParams);
        root.addView(title);

        status = text("正在准备运行环境", 14, Color.rgb(91, 98, 110), false);
        status.setGravity(Gravity.CENTER);
        root.addView(status, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(
                Color.rgb(45, 101, 211)));
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(8));
        progressParams.topMargin = dp(24);
        progress.setLayoutParams(progressParams);
        root.addView(progress);

        retry = new Button(this);
        retry.setText("重新加载");
        retry.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        retry.setAllCaps(false);
        retry.setVisibility(View.GONE);
        retry.setOnClickListener(view -> startLaunch());
        LinearLayout.LayoutParams retryParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        retryParams.topMargin = dp(24);
        retry.setLayoutParams(retryParams);
        root.addView(retry);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(scroll);
    }

    private void startLaunch() {
        if (running || destroyed) return;
        running = true;
        int attempt = ++launchAttempt;
        retry.setVisibility(View.GONE);
        progress.setVisibility(View.VISIBLE);
        progress.setIndeterminate(true);
        status.setText("正在准备运行环境");
        status.setTextColor(Color.rgb(91, 98, 110));
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        executor.execute(() -> {
            long started = System.currentTimeMillis();
            try {
                String sourcePackage = application.sourcePackage();
                updateStatus("正在准备虚拟运行内核");
                application.prepareForLaunch();
                updateStatus("正在启动虚拟运行内核");
                application.requireBlackBox().initializeServicesAsync();
                long serviceStarted = System.currentTimeMillis();
                updateStatus("正在校验并读取内嵌应用");
                File directory = new File(getFilesDir(), "virtual-payload");
                if (!directory.isDirectory() && !directory.mkdirs()) {
                    throw new IOException("无法创建虚拟应用目录");
                }
                PackageInfo host = getPackageManager().getPackageInfo(getPackageName(), 0);
                String identity = sourcePackage + "|" + host.lastUpdateTime + "|"
                        + host.versionCode + "|" + new File(getPackageCodePath()).length();
                String fingerprint = LaunchPayloadCache.fingerprint(
                        new File(getPackageCodePath()), identity);
                LaunchPayloadCache cache = new LaunchPayloadCache(
                        new File(directory, "launch-receipt.properties"));
                List<File> payloads = expectedPayloads(directory);
                if (!cache.payloadsValid(fingerprint, payloads)) {
                    payloads = extractPayloads(directory);
                    try {
                        cache.markPayloads(fingerprint, payloads);
                    } catch (IOException error) {
                        Log.w("CloneHost", "Unable to save payload cache", error);
                    }
                }
                long remainingServiceTime = 20_000L - (System.currentTimeMillis() - serviceStarted);
                if (remainingServiceTime <= 0L
                        || !application.requireBlackBox().waitForServicesAvailable(remainingServiceTime)) {
                    throw new Exception("虚拟服务启动超时，请重试或重新启动手机");
                }
                boolean installed = cache.installedValid(fingerprint)
                        && application.requireBlackBox().isInstalled(sourcePackage, 0);
                if (!installed && !isPayloadInstalled(sourcePackage, payloads)) {
                    updateStatus(payloads.size() == 1 ? "正在安装虚拟应用"
                            : "正在安装虚拟应用与 " + (payloads.size() - 1) + " 个分包");
                    InstallResult result = application.requireBlackBox()
                            .installPackageAsUser(payloads, 0);
                    if (result == null || !result.success) {
                        String detail = result == null ? "内核没有返回安装结果" : result.msg;
                        throw new Exception("虚拟应用安装失败：" + detail);
                    }
                }
                try {
                    cache.markInstalled(fingerprint);
                } catch (IOException error) {
                    Log.w("CloneHost", "Unable to save installation cache", error);
                }
                updateStatus("正在启动应用");
                if (!application.requireBlackBox().launchApk(sourcePackage, 0)) {
                    throw new Exception("应用已加载，但找不到可启动的桌面组件");
                }
                Log.i("CloneHost", "Clone launched in "
                        + (System.currentTimeMillis() - started) + "ms");
                if (isCurrentAttempt(attempt)) ui(this::finish);
            } catch (Throwable error) {
                Log.e("CloneHost", "Virtual application launch failed", error);
                String detail = error.getMessage() == null ? error.toString() : error.getMessage();
                if (isCurrentAttempt(attempt)) ui(() -> showError(detail));
            } finally {
                if (isCurrentAttempt(attempt)) running = false;
            }
        });
    }

    private boolean isCurrentAttempt(int attempt) {
        return !destroyed && attempt == launchAttempt;
    }

    @Override
    protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        startLaunch();
    }

    private List<File> expectedPayloads(File directory) throws IOException {
        if (hasAssetPayload()) {
            List<File> payloads = new ArrayList<>();
            payloads.add(new File(directory, "base.apk"));
            String[] splitAssets = getAssets().list("payload/splits");
            if (splitAssets != null) {
                List<String> orderedSplits = new ArrayList<>(Arrays.asList(splitAssets));
                Collections.sort(orderedSplits);
                for (String asset : orderedSplits) {
                    if (asset.endsWith(".apk")) {
                        payloads.add(new File(new File(directory, "splits"), asset));
                    }
                }
            }
            return payloads;
        }
        try (ZipFile apk = new ZipFile(getPackageCodePath())) {
            if (apk.getEntry("payload/base.apk") == null) {
                throw new IOException("空壳缺少内嵌应用：payload/base.apk");
            }
            List<File> payloads = new ArrayList<>();
            payloads.add(new File(directory, "base.apk"));
            List<String> splitNames = new ArrayList<>();
            java.util.Enumeration<? extends ZipEntry> entries = apk.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.getName().startsWith("payload/splits/")
                        && entry.getName().endsWith(".apk")) {
                    splitNames.add(entry.getName());
                }
            }
            Collections.sort(splitNames);
            File splitDir = new File(directory, "splits");
            for (String splitName : splitNames) {
                payloads.add(new File(splitDir,
                        splitName.substring(splitName.lastIndexOf('/') + 1)));
            }
            return payloads;
        }
    }

    private List<File> extractPayloads(File directory) throws IOException {
        boolean hasAssetPayload;
        try (InputStream ignored = getAssets().open("payload/base.apk")) {
            hasAssetPayload = true;
        } catch (IOException missingAsset) {
            hasAssetPayload = false;
        }
        return hasAssetPayload ? extractAssetPayloads(directory) : extractLegacyPayloads(directory);
    }

    private boolean hasAssetPayload() {
        try (InputStream ignored = getAssets().open("payload/base.apk")) {
            return true;
        } catch (IOException missingAsset) {
            return false;
        }
    }

    private List<File> extractAssetPayloads(File directory) throws IOException {
        List<File> payloads = new ArrayList<>();
        payloads.add(extractPayload("payload/base.apk", new File(directory, "base.apk"),
                () -> getAssets().open("payload/base.apk")));

        String[] splitAssets = getAssets().list("payload/splits");
        if (splitAssets != null && splitAssets.length > 0) {
            List<String> orderedSplits = new ArrayList<>(Arrays.asList(splitAssets));
            Collections.sort(orderedSplits);
            File splitDir = new File(directory, "splits");
            if (!splitDir.isDirectory() && !splitDir.mkdirs()) {
                throw new IOException("无法创建分包目录");
            }
            for (String asset : orderedSplits) {
                if (!asset.endsWith(".apk")) continue;
                String assetName = "payload/splits/" + asset;
                payloads.add(extractPayload(assetName, new File(splitDir, asset),
                        () -> getAssets().open(assetName)));
            }
        }
        return payloads;
    }

    private List<File> extractLegacyPayloads(File directory) throws IOException {
        try (ZipFile apk = new ZipFile(getPackageCodePath())) {
            ZipEntry base = apk.getEntry("payload/base.apk");
            if (base == null) {
                throw new IOException("空壳缺少内嵌应用：payload/base.apk");
            }
            List<File> payloads = new ArrayList<>();
            payloads.add(extractPayload(base.getName(), new File(directory, "base.apk"),
                    () -> apk.getInputStream(base)));

            List<String> splitNames = new ArrayList<>();
            java.util.Enumeration<? extends ZipEntry> entries = apk.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName();
                if (name.startsWith("payload/splits/") && name.endsWith(".apk")) {
                    splitNames.add(name);
                }
            }
            if (!splitNames.isEmpty()) {
                Collections.sort(splitNames);
                File splitDir = new File(directory, "splits");
                if (!splitDir.isDirectory() && !splitDir.mkdirs()) {
                    throw new IOException("无法创建分包目录");
                }
                for (String splitName : splitNames) {
                    ZipEntry split = apk.getEntry(splitName);
                    File target = new File(splitDir,
                            splitName.substring(splitName.lastIndexOf('/') + 1));
                    payloads.add(extractPayload(splitName, target,
                            () -> apk.getInputStream(split)));
                }
            }
            return payloads;
        }
    }

    private File extractPayload(String payloadName, File payload, PayloadSource source)
            throws IOException {
        File temporary = new File(payload.getParentFile(), payload.getName() + ".tmp");
        try (InputStream copySource = source.open();
             FileOutputStream output = new FileOutputStream(temporary)) {
            byte[] buffer = new byte[131072];
            int read;
            while ((read = copySource.read(buffer)) != -1) output.write(buffer, 0, read);
            output.getFD().sync();
        }
        if (!temporary.renameTo(payload)) {
            if (payload.exists() && !payload.delete()) {
                throw new IOException("无法替换虚拟应用文件：" + payloadName);
            }
            if (!temporary.renameTo(payload)) {
                throw new IOException("无法保存虚拟应用文件：" + payloadName);
            }
        }
        return payload;
    }

    private interface PayloadSource {
        InputStream open() throws IOException;
    }

    private boolean isPayloadInstalled(String packageName, List<File> payloads) throws Exception {
        if (!application.requireBlackBox().isInstalled(packageName, 0)) return false;
        ApplicationInfo installed = application.requireBlackBox()
                .getApplicationInfo(packageName, 0, 0);
        if (installed == null || installed.sourceDir == null) return false;
        String[] installedSplits = installed.splitSourceDirs;
        int installedSplitCount = installedSplits == null ? 0 : installedSplits.length;
        if (installedSplitCount != payloads.size() - 1) return false;
        if (!sameContent(new File(installed.sourceDir), payloads.get(0))) return false;
        for (int i = 0; i < installedSplitCount; i++) {
            if (!sameContent(new File(installedSplits[i]), payloads.get(i + 1))) return false;
        }
        return true;
    }

    private static boolean sameContent(File first, File second) throws IOException {
        return first.isFile() && second.isFile()
                && MessageDigest.isEqual(digest(first), digest(second));
    }

    private static byte[] digest(File file) throws IOException {
        try (InputStream input = new java.io.FileInputStream(file)) {
            return digest(input);
        }
    }

    private static byte[] digest(InputStream input) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[131072];
            int read;
            while ((read = input.read(buffer)) != -1) digest.update(buffer, 0, read);
            return digest.digest();
        } catch (NoSuchAlgorithmException error) {
            throw new IOException("系统不支持 SHA-256", error);
        }
    }

    private void updateStatus(String message) {
        ui(() -> {
            if (!destroyed) status.setText(message);
        });
    }

    private void showError(String detail) {
        if (destroyed) return;
        progress.setVisibility(View.GONE);
        retry.setVisibility(View.VISIBLE);
        status.setText("启动失败\n\n" + detail);
        status.setTextColor(Color.rgb(176, 42, 48));
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
    }

    private void ui(Runnable action) {
        runOnUiThread(action);
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        view.setTextColor(color);
        view.setTypeface(android.graphics.Typeface.DEFAULT, bold
                ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        return view;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        launchAttempt++;
        executor.shutdownNow();
        super.onDestroy();
    }
}
