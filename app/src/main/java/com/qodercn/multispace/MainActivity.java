package com.qodercn.multispace;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Environment;
import android.provider.Settings;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int PICK_APP_REQUEST = 100;
    private static final int STORAGE_PERMISSION_REQUEST = 101;
    private static final int ALL_FILES_ACCESS_REQUEST = 102;
    private static final int UNKNOWN_SOURCES_REQUEST = 103;
    private static final int CREATE_SHELL = 0;
    private static final int CREATE_SYSTEM = 1;
    private static final int CREATE_APK = 2;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private CloneRegistry registry;
    private CloneEngine engine;
    private boolean rootReady;
    private boolean busy;
    private ProgressDialog activeProgress;

    private TextView rootStatus;
    private View rootDot;
    private TextView quotaText;
    private ProgressBar quotaProgress;
    private LinearLayout cloneContainer;
    private ScrollView scrollView;
    private android.widget.Button createButton;
    private android.widget.Button refreshButton;
    private LinearLayout clonePage;
    private View settingsPage;
    private android.widget.Button cloneTab;
    private android.widget.Button settingsTab;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        registry = new CloneRegistry(new File(getFilesDir(), "clones.json"));
        engine = new CloneEngine(this, registry);
        buildUi();
        render(registry.snapshot());
        if (!requestRequiredPermissions()) showAnnouncementIfNeeded();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(new WatermarkDrawable(this));
        Ui.safeInsets(root, 20, 16);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.mipmap.ic_launcher);
        LinearLayout.LayoutParams logoParams = new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48));
        logoParams.rightMargin = Ui.dp(this, 12);
        logo.setLayoutParams(logoParams);
        logo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        header.addView(logo);

        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        titleBox.setLayoutParams(titleParams);
        TextView title = text(getString(R.string.app_name), 24, R.color.text, true);
        titleBox.addView(title);
        TextView subtitle = text("主用户空壳分身 · 系统分身 · APK 分身", 13, R.color.muted, false);
        subtitle.setPadding(0, Ui.dp(this, 2), 0, 0);
        titleBox.addView(subtitle);
        header.addView(titleBox);

        TextView version = text(getString(R.string.version_label), 12, R.color.muted, false);
        version.setPadding(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 6));
        header.addView(version);
        root.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout pages = new FrameLayout(this);
        pages.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        clonePage = new LinearLayout(this);
        clonePage.setOrientation(LinearLayout.VERTICAL);
        clonePage.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        pages.addView(clonePage);

        LinearLayout statusCard = Ui.card(this);
        statusCard.setOrientation(LinearLayout.HORIZONTAL);
        statusCard.setGravity(Gravity.CENTER_VERTICAL);
        View dot = new View(this);
        GradientDrawable dotBackground = new GradientDrawable();
        dotBackground.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        dotBackground.setColor(Ui.color(this, R.color.muted));
        dot.setBackground(dotBackground);
        LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(Ui.dp(this, 10), Ui.dp(this, 10));
        dotParams.rightMargin = Ui.dp(this, 10);
        dot.setLayoutParams(dotParams);
        rootDot = dot;
        statusCard.addView(dot);
        rootStatus = text("正在检测运行环境…", 14, R.color.text, true);
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        statusParams.rightMargin = Ui.dp(this, 8);
        rootStatus.setLayoutParams(statusParams);
        statusCard.addView(rootStatus);
        android.widget.Button rootRetry = Ui.button(this, "重新检测", false, false);
        rootRetry.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        rootRetry.setOnClickListener(v -> {
            RootManager.invalidateRootCache();
            refresh();
        });
        statusCard.addView(rootRetry);
        clonePage.addView(statusCard);

        LinearLayout quotaCard = Ui.card(this);
        quotaCard.setTag("quota_card");
        LinearLayout quotaRow = new LinearLayout(this);
        quotaRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView quotaTitle = text("分身容量", 16, R.color.text, true);
        LinearLayout.LayoutParams quotaTitleParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        quotaTitle.setLayoutParams(quotaTitleParams);
        quotaRow.addView(quotaTitle);
        quotaText = text("0 / 50", 16, R.color.accent, true);
        quotaRow.addView(quotaText);
        quotaCard.addView(quotaRow);
        quotaProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        quotaProgress.setMax(CloneRegistry.MAX_CLONES);
        quotaProgress.setProgress(0);
        quotaProgress.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.color(this, R.color.accent)));
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 8));
        progressParams.topMargin = Ui.dp(this, 12);
        quotaProgress.setLayoutParams(progressParams);
        quotaCard.addView(quotaProgress);
        TextView quotaHint = text("所有分身合计最多 50 个。主用户空壳分身每个都是可独立安装、可被其他应用枚举的普通 APK。", 13, R.color.muted, false);
        LinearLayout.LayoutParams hintParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hintParams.topMargin = Ui.dp(this, 8);
        quotaHint.setLayoutParams(hintParams);
        quotaCard.addView(quotaHint);
        clonePage.addView(quotaCard);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        createButton = Ui.button(this, "创建分身", true, false);
        LinearLayout.LayoutParams createParams = new LinearLayout.LayoutParams(0, Ui.dp(this, 50), 1);
        createParams.rightMargin = Ui.dp(this, 10);
        createButton.setLayoutParams(createParams);
        createButton.setOnClickListener(v -> pickApplication());
        actions.addView(createButton);
        refreshButton = Ui.button(this, "刷新", false, false);
        refreshButton.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 88), Ui.dp(this, 50)));
        refreshButton.setOnClickListener(v -> refresh());
        actions.addView(refreshButton);
        LinearLayout.LayoutParams actionsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        actionsParams.bottomMargin = Ui.dp(this, 12);
        clonePage.addView(actions, actionsParams);

        TextView section = text("我的分身", 18, R.color.text, true);
        LinearLayout.LayoutParams sectionParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sectionParams.bottomMargin = Ui.dp(this, 10);
        clonePage.addView(section, sectionParams);

        cloneContainer = new LinearLayout(this);
        cloneContainer.setOrientation(LinearLayout.VERTICAL);
        scrollView = new ScrollView(this);
        scrollView.setFillViewport(true);
        scrollView.addView(cloneContainer, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
        scrollParams.bottomMargin = Ui.dp(this, 8);
        clonePage.addView(scrollView, scrollParams);

        settingsPage = buildSettingsPage();
        pages.addView(settingsPage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(pages);

        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tabsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tabsParams.topMargin = Ui.dp(this, 8);
        tabs.setLayoutParams(tabsParams);
        cloneTab = Ui.button(this, "分身", false, false);
        settingsTab = Ui.button(this, "设置", false, false);
        LinearLayout.LayoutParams cloneTabParams = new LinearLayout.LayoutParams(0, Ui.dp(this, 52), 1);
        cloneTabParams.rightMargin = Ui.dp(this, 8);
        cloneTab.setLayoutParams(cloneTabParams);
        settingsTab.setLayoutParams(new LinearLayout.LayoutParams(0, Ui.dp(this, 52), 1));
        cloneTab.setOnClickListener(v -> showPage(false));
        settingsTab.setOnClickListener(v -> showPage(true));
        tabs.addView(cloneTab);
        tabs.addView(settingsTab);
        root.addView(tabs);

        setContentView(root);
        showPage(false);
    }

    private ScrollView buildSettingsPage() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 12));
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        content.addView(text("设置", 22, R.color.text, true));
        TextView subtitle = text("关于、公告与权限", 13, R.color.muted, false);
        LinearLayout.LayoutParams subtitleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subtitleParams.topMargin = Ui.dp(this, 4);
        subtitleParams.bottomMargin = Ui.dp(this, 16);
        subtitle.setLayoutParams(subtitleParams);
        content.addView(subtitle);

        LinearLayout aboutCard = Ui.card(this);
        aboutCard.addView(text("关于木易多开", 17, R.color.text, true));
        TextView version = text(getString(R.string.version_label)
                + " · MSK-1.6.1（BlackBox 定制版）", 13, R.color.muted, false);
        LinearLayout.LayoutParams versionParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        versionParams.topMargin = Ui.dp(this, 8);
        version.setLayoutParams(versionParams);
        aboutCard.addView(version);
        TextView info = text("木易多开是一个 Android 多开管理器，上限 50 个分身，提供四种方式：\n"
                + "· 主用户空壳分身：原 APK 不修改、不重签名，内嵌在独立宿主中运行，桌面和 LSPosed 都能看到宿主包；\n"
                + "· APK 分身：改为新包名和新签名，作为普通应用独立安装，运行速度为原生；\n"
                + "· 工作资料 / 系统多用户分身：保留原包名与签名，但需要 Root。\n\n"
                + "两种运行模式都完整可用：已 Root 时通过 su 静默安装分身，创建和更新都是一步到位；未 Root 时自动改用系统安装器，"
                + "每个分身需要在系统弹窗里确认一次，其余功能不受影响。设置页的“获取 Root 权限”会主动向面具一类的超级用户管理器发起授权请求。\n\n"
                + "空壳分身跑在虚拟内核里，重 dex 的应用（如抖音）会受执行方式和刷新率限制，追求原生流畅度可用 APK 分身或系统自带的应用双开。", 13, R.color.muted, false);
        info.setLineSpacing(Ui.dp(this, 3), 1);
        LinearLayout.LayoutParams infoParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        infoParams.topMargin = Ui.dp(this, 12);
        info.setLayoutParams(infoParams);
        aboutCard.addView(info);
        content.addView(aboutCard);

        LinearLayout actionCard = Ui.card(this);
        android.widget.Button rootButton = Ui.button(this, "获取 Root 权限", false, false);
        rootButton.setOnClickListener(v -> confirmRootRequest());
        actionCard.addView(rootButton);
        android.widget.Button announcementButton = Ui.button(this, "查看软件公告", false, false);
        LinearLayout.LayoutParams announcementParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        announcementParams.topMargin = Ui.dp(this, 10);
        announcementButton.setLayoutParams(announcementParams);
        announcementButton.setOnClickListener(v -> showAnnouncement());
        actionCard.addView(announcementButton);
        android.widget.Button permissionButton = Ui.button(this, "系统权限设置", false, false);
        LinearLayout.LayoutParams permissionParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        permissionParams.topMargin = Ui.dp(this, 10);
        permissionButton.setLayoutParams(permissionParams);
        permissionButton.setOnClickListener(v -> openAppDetailsSettings());
        actionCard.addView(permissionButton);
        android.widget.Button appreciationButton = Ui.button(this, "赞赏支持", false, false);
        LinearLayout.LayoutParams appreciationParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        appreciationParams.topMargin = Ui.dp(this, 10);
        appreciationButton.setLayoutParams(appreciationParams);
        appreciationButton.setOnClickListener(v -> showAppreciationDialog());
        actionCard.addView(appreciationButton);
        android.widget.Button feedbackButton = Ui.button(this, "反馈", false, false);
        LinearLayout.LayoutParams feedbackParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        feedbackParams.topMargin = Ui.dp(this, 10);
        feedbackButton.setLayoutParams(feedbackParams);
        feedbackButton.setOnClickListener(v -> showFeedbackDialog());
        actionCard.addView(feedbackButton);
        content.addView(actionCard);

        LinearLayout legalCard = Ui.card(this);
        legalCard.addView(text("许可与署名", 15, R.color.text, true));
        TextView legal = text("MultiSpace 原作者：yyhh604\n项目原创部分采用 MultiSpace 非商业许可 1.0，禁止收费、广告和付费服务；允许用户自愿、无回报的赞赏。第三方组件保留各自许可证，完整文本见 APK 内 assets/legal/。", 13, R.color.muted, false);
        LinearLayout.LayoutParams legalParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        legalParams.topMargin = Ui.dp(this, 8);
        legal.setLayoutParams(legalParams);
        legalCard.addView(legal);
        content.addView(legalCard);
        return scroll;
    }

    private void showPage(boolean settings) {
        clonePage.setVisibility(settings ? View.GONE : View.VISIBLE);
        settingsPage.setVisibility(settings ? View.VISIBLE : View.GONE);
        styleTab(cloneTab, !settings);
        styleTab(settingsTab, settings);
    }

    private void styleTab(android.widget.Button button, boolean selected) {
        button.setSelected(selected);
        button.setTextColor(Ui.color(this, selected ? R.color.on_accent : R.color.text));
        android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
        GradientDrawable pressed = new GradientDrawable();
        pressed.setColor(Ui.color(this, R.color.accent_soft));
        pressed.setCornerRadius(Ui.dp(this, 13));
        states.addState(new int[] { android.R.attr.state_pressed }, pressed);
        GradientDrawable active = new GradientDrawable();
        active.setColor(Ui.color(this, R.color.accent));
        active.setCornerRadius(Ui.dp(this, 13));
        states.addState(new int[] { android.R.attr.state_selected }, active);
        GradientDrawable normal = new GradientDrawable();
        normal.setColor(Ui.color(this, R.color.surface));
        normal.setCornerRadius(Ui.dp(this, 13));
        normal.setStroke(Ui.dp(this, 1), Ui.color(this, R.color.border));
        states.addState(new int[0], normal);
        button.setBackground(states);
    }

    private void showAppreciationDialog() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER);
        int padding = Ui.dp(this, 20);
        content.setPadding(padding, padding / 2, padding, 0);
        content.addView(text("感谢使用木易多开", 16, R.color.text, true));
        ImageView appreciationQr = new ImageView(this);
        appreciationQr.setImageResource(R.drawable.appreciation_qr);
        appreciationQr.setAdjustViewBounds(true);
        appreciationQr.setScaleType(ImageView.ScaleType.FIT_CENTER);
        appreciationQr.setContentDescription("赞赏码");
        int qrWidth = Math.min(Ui.dp(this, 280),
                getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 96));
        LinearLayout.LayoutParams qrParams = new LinearLayout.LayoutParams(
                Math.max(Ui.dp(this, 160), qrWidth), ViewGroup.LayoutParams.WRAP_CONTENT);
        qrParams.topMargin = Ui.dp(this, 16);
        appreciationQr.setLayoutParams(qrParams);
        content.addView(appreciationQr);
        new AlertDialog.Builder(this)
                .setTitle("赞赏支持")
                .setView(content)
                .setPositiveButton("关闭", null)
                .show();
    }

    private void showFeedbackDialog() {
        new AlertDialog.Builder(this)
                .setTitle("反馈")
                .setMessage("反馈信息请发送至邮箱：498460887@qq.com")
                .setPositiveButton("知道了", null)
                .show();
    }

    private void openAppDetailsSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName())));
        } catch (ActivityNotFoundException error) {
            Toast.makeText(this, "当前系统没有提供应用设置页", Toast.LENGTH_LONG).show();
        }
    }

    private void confirmRootRequest() {
        if (busy) return;
        new AlertDialog.Builder(this)
                .setTitle("获取 Root 权限")
                .setMessage("将向超级用户管理器（面具 Magisk / KernelSU / APatch）发起授权请求，"
                        + "请在随后弹出的对话框里点“允许”。\n\n"
                        + "授权后管理器会改用 su 静默安装分身，不再逐个弹系统安装确认。\n"
                        + "没有 Root 也能正常使用：未授权时会自动退回系统安装器模式。")
                .setPositiveButton("开始申请", (dialog, which) -> performRootRequest())
                .setNegativeButton("取消", null)
                .show();
    }

    private void performRootRequest() {
        final ProgressDialog progress = new ProgressDialog(this);
        progress.setTitle("正在申请 Root 权限");
        progress.setMessage("请在超级用户弹窗中点“允许”…");
        progress.setCancelable(true);
        progress.setOnCancelListener(dialog ->
                setRootState(false, "未 Root · 系统安装器确认安装"));
        progress.show();
        setRootState(false, "正在申请 Root 权限…");
        executor.execute(() -> {
            RootManager.invalidateRootCache();
            RootManager.RootRequest result = RootManager.requestRoot(60_000L);
            ui(() -> {
                progress.dismiss();
                if (isFinishing()) return;
                if (result.isGranted()) {
                    rootReady = true;
                    setRootState(true, "Root 已连接 · 静默安装");
                    new AlertDialog.Builder(this)
                            .setTitle("已获得 Root 权限")
                            .setMessage("超级用户管理器已授权，之后创建和更新分身都会静默完成。\n\n"
                                    + result.detail)
                            .setPositiveButton("知道了", (dialog, which) -> refresh())
                            .show();
                    refresh();
                } else {
                    setRootState(false, "未 Root · 系统安装器确认安装");
                    showRootFailure(result);
                }
            });
        });
    }

    private void showRootFailure(RootManager.RootRequest result) {
        StringBuilder message = new StringBuilder(result.detail).append("\n\n");
        if (result.state == RootManager.RootRequest.State.NO_SUPERUSER) {
            message.append("这台设备没有 Root，也没有装面具一类的超级用户管理器。"
                    + "未 Root 模式可以正常创建和使用分身，只是安装时需要点一次系统确认弹窗。"
                    + "若想启用 Root，请先用 Magisk / KernelSU 给设备刷入 Root 再回来点这个按钮。");
        } else {
            message.append("可以这样处理：\n"
                    + "1. 打开面具 / KernelSU，进入“超级用户”列表；\n"
                    + "2. 找到“木易多开”，把授权改成“允许”；\n"
                    + "3. 回到本页重新点“获取 Root 权限”。");
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle("未获得 Root 权限")
                .setMessage(message.toString())
                .setNegativeButton("关闭", null);
        if (openSuperuserManager(false)) {
            builder.setPositiveButton("打开超级用户管理器",
                    (dialog, which) -> openSuperuserManager(true));
        }
        builder.show();
    }

    /** Returns whether a known superuser manager is installed, optionally opening it. */
    private boolean openSuperuserManager(boolean launch) {
        String[] candidates = { "com.topjohnwu.magisk", "me.weishu.kernelsu",
                "me.bmax.apatch", "com.kingroot.kinguser", "eu.chainfire.supersu" };
        for (String candidate : candidates) {
            Intent intent = getPackageManager().getLaunchIntentForPackage(candidate);
            if (intent == null) continue;
            if (launch) {
                try {
                    startActivity(intent);
                    Toast.makeText(this, "请在超级用户列表里允许“木易多开”",
                            Toast.LENGTH_LONG).show();
                } catch (Exception error) {
                    Toast.makeText(this, "无法打开超级用户管理器", Toast.LENGTH_SHORT).show();
                }
            }
            return true;
        }
        if (launch) {
            Toast.makeText(this, "没有找到面具一类的超级用户管理器", Toast.LENGTH_SHORT).show();
        }
        return false;
    }

    private void showAnnouncementIfNeeded() {
        if (isFinishing()) return;
        String version = getString(R.string.version_label);
        String shown = getSharedPreferences("announcement", MODE_PRIVATE)
                .getString("shown_version", "");
        if (!version.equals(shown)) showAnnouncement();
    }

    private void showAnnouncement() {
        if (isFinishing()) return;
        getSharedPreferences("announcement", MODE_PRIVATE).edit()
                .putString("shown_version", getString(R.string.version_label)).apply();
        new AlertDialog.Builder(this)
                .setTitle("软件公告")
                .setMessage(getString(R.string.software_announcement))
                .setPositiveButton("知道了", null)
                .show();
    }

    private void postAnnouncement() {
        findViewById(android.R.id.content).post(this::showAnnouncementIfNeeded);
    }

    private boolean requestRequiredPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                showAllFilesAccessGuide();
                return true;
            }
            return false;
        }
        java.util.ArrayList<String> missing = new java.util.ArrayList<>();
        if (checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            missing.add(android.Manifest.permission.READ_EXTERNAL_STORAGE);
        }
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q
                && checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            missing.add(android.Manifest.permission.WRITE_EXTERNAL_STORAGE);
        }
        if (!missing.isEmpty()) {
            requestPermissions(missing.toArray(new String[0]), STORAGE_PERMISSION_REQUEST);
            return true;
        }
        return false;
    }

    private void showAllFilesAccessGuide() {
        new AlertDialog.Builder(this)
                .setTitle("需要文件访问权限")
                .setMessage("用于读取原应用 APK、Split APK 和分身日志。将打开系统设置，请允许“木易多开”访问所有文件。拒绝后 Root 核心功能仍可尝试使用，但部分 APK 与日志功能可能受限。")
                .setPositiveButton("去授权", (dialog, which) -> openAllFilesAccessSettings())
                .setNegativeButton("稍后", (dialog, which) -> postAnnouncement())
                .show();
    }

    private void openAllFilesAccessSettings() {
        Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:" + getPackageName()));
        if (intent.resolveActivity(getPackageManager()) == null) {
            intent = new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION);
        }
        try {
            startActivityForResult(intent, ALL_FILES_ACCESS_REQUEST);
        } catch (ActivityNotFoundException error) {
            Toast.makeText(this, "当前系统没有提供所有文件访问设置页", Toast.LENGTH_LONG).show();
            postAnnouncement();
        }
    }

    private void maybePromptInstallPermission() {
        if (isFinishing() || isDestroyed()) return;
        if (PackageInstallerBridge.canRequestInstalls(this)) return;
        android.content.SharedPreferences preferences =
                getSharedPreferences("installer", MODE_PRIVATE);
        if (preferences.getBoolean("prompted", false)) return;
        preferences.edit().putBoolean("prompted", true).apply();
        new AlertDialog.Builder(this)
                .setTitle("需要允许安装应用")
                .setMessage("未检测到 Root，分身将通过系统安装器逐个安装。请允许“木易多开”安装未知应用；"
                        + "之后每创建一个分身，系统都会弹出一次安装确认。")
                .setPositiveButton("去授权", (dialog, which) -> openUnknownSourcesSettings())
                .setNegativeButton("稍后", null)
                .show();
    }

    private void openUnknownSourcesSettings() {
        Intent intent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + getPackageName()));
        try {
            startActivityForResult(intent, UNKNOWN_SOURCES_REQUEST);
            return;
        } catch (ActivityNotFoundException ignored) {
            // Fall through to the global security settings page.
        }
        try {
            startActivityForResult(new Intent(Settings.ACTION_SECURITY_SETTINGS),
                    UNKNOWN_SOURCES_REQUEST);
        } catch (ActivityNotFoundException error) {
            Toast.makeText(this, "当前系统没有提供安装未知应用设置页", Toast.LENGTH_LONG).show();
        }
    }

    private void refresh() {
        if (busy) return;
        setRootState(false, "正在检测运行环境…");
        createButton.setEnabled(false);
        executor.execute(() -> {
            boolean root = RootManager.isRootAvailable();
            try {
                engine.reconcile();
                List<CloneRegistry.Record> records = registry.snapshot();
                ui(() -> {
                    rootReady = true;
                    setRootState(true, root ? "Root 已连接 · 静默安装"
                            : "未 Root · 系统安装器确认安装");
                    render(records);
                    if (!root) maybePromptInstallPermission();
                });
            } catch (Exception error) {
                ui(() -> {
                    rootReady = false;
                    setRootState(false, "运行环境未就绪");
                    render(registry.snapshot());
                    createButton.setEnabled(false);
                    Toast.makeText(this, error.getMessage() == null ? "刷新失败" : error.getMessage(),
                            Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void setRootState(boolean ready, String label) {
        rootStatus.setText(label);
        rootStatus.setTextColor(Ui.color(this, ready ? R.color.success : R.color.danger));
        if (rootDot != null) {
            GradientDrawable background = new GradientDrawable();
            background.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            background.setColor(Ui.color(this, ready ? R.color.success : R.color.danger));
            rootDot.setBackground(background);
        }
    }

    private void render(List<CloneRegistry.Record> records) {
        cloneContainer.removeAllViews();
        int occupied = registry.occupiedCount();
        quotaText.setText(getString(R.string.quota_format, occupied, CloneRegistry.MAX_CLONES));
        quotaProgress.setProgress(Math.min(occupied, CloneRegistry.MAX_CLONES));
        createButton.setEnabled(rootReady && !busy && occupied < CloneRegistry.MAX_CLONES);
        refreshButton.setEnabled(!busy);
        createButton.setAlpha(createButton.isEnabled() ? 1f : 0.45f);
        refreshButton.setAlpha(refreshButton.isEnabled() ? 1f : 0.45f);

        boolean any = false;
        for (CloneRegistry.Record record : records) {
            if (CloneRegistry.UNINSTALLED.equals(record.status)) continue;
            any = true;
            cloneContainer.addView(recordCard(record));
        }
        if (!any) {
            cloneContainer.addView(emptyCard());
        }
    }

    private View recordCard(CloneRegistry.Record record) {
        LinearLayout card = Ui.card(this);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon = new ImageView(this);
        icon.setImageDrawable(CloneInventory.icon(this, record.clonePackage));
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 52));
        iconParams.rightMargin = Ui.dp(this, 12);
        icon.setLayoutParams(iconParams);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(icon);
        LinearLayout textBox = new LinearLayout(this);
        textBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        textBox.setLayoutParams(textParams);
        textBox.addView(text(record.label == null ? record.clonePackage : record.label, 16, R.color.text, true));
        String state;
        if (CloneRegistry.ACTIVE.equals(record.status) && CloneRegistry.MODE_SHELL.equals(record.mode)) {
            state = "主用户空壳分身 · 原 APK 内嵌";
        } else if (CloneRegistry.ACTIVE.equals(record.status) && record.isSystem()) {
            state = (CloneRegistry.MODE_PROFILE.equals(record.mode) ? "工作资料分身" : "第二用户分身")
                    + " · 用户 " + record.userId;
        } else if (CloneRegistry.ORPHANED.equals(record.status)) {
            state = record.userId > 0 ? "清理失败 · 用户 " + record.userId : "清理失败 · 等待重新关联";
        } else {
            state = CloneRegistry.ACTIVE.equals(record.status) ? "已安装 · 分身 " + record.id
                    : CloneRegistry.PREPARING.equals(record.status) ? "正在创建" : "创建失败";
        }
        TextView stateView = text(state, 12, CloneRegistry.ACTIVE.equals(record.status)
                ? R.color.success : CloneRegistry.FAILED.equals(record.status)
                || CloneRegistry.ORPHANED.equals(record.status) ? R.color.danger : R.color.accent, true);
        LinearLayout.LayoutParams stateParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stateParams.topMargin = Ui.dp(this, 3);
        stateView.setLayoutParams(stateParams);
        textBox.addView(stateView);
        TextView pkg = text(record.isSystem() ? record.sourcePackage + " · 原签名" : record.clonePackage,
                11, R.color.muted, false);
        pkg.setSingleLine(true);
        pkg.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        textBox.addView(pkg);
        row.addView(textBox);
        card.addView(row);

        if ((CloneRegistry.FAILED.equals(record.status) || CloneRegistry.ORPHANED.equals(record.status))
                && !TextUtils.isEmpty(record.error)) {
            TextView error = text(record.error, 12, R.color.danger, false);
            error.setLineSpacing(Ui.dp(this, 2), 1);
            LinearLayout.LayoutParams errorParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            errorParams.topMargin = Ui.dp(this, 10);
            error.setLayoutParams(errorParams);
            card.addView(error);
        }

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.END);
        android.widget.Button launch = Ui.button(this, "启动", false, false);
        launch.setEnabled(CloneRegistry.ACTIVE.equals(record.status) && !busy);
        launch.setAlpha(launch.isEnabled() ? 1f : 0.45f);
        launch.setOnClickListener(v -> launch(record));
        LinearLayout.LayoutParams launchParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 46));
        launchParams.rightMargin = Ui.dp(this, 8);
        launch.setLayoutParams(launchParams);
        buttons.addView(launch);
        boolean shellUpdate = needsShellUpdate(record);
        android.widget.Button logs = Ui.button(this, shellUpdate ? "更新" : "日志", false, false);
        logs.setEnabled(CloneRegistry.ACTIVE.equals(record.status) && !busy);
        logs.setAlpha(logs.isEnabled() ? 1f : 0.45f);
        logs.setOnClickListener(v -> {
            if (shellUpdate) confirmShellUpdate(record);
            else readCrashLog(record);
        });
        LinearLayout.LayoutParams logsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 46));
        logsParams.rightMargin = Ui.dp(this, 8);
        logs.setLayoutParams(logsParams);
        buttons.addView(logs);
        android.widget.Button uninstall = Ui.button(this, "卸载", false, true);
        uninstall.setEnabled(!busy && !CloneRegistry.PREPARING.equals(record.status));
        uninstall.setAlpha(uninstall.isEnabled() ? 1f : 0.45f);
        uninstall.setOnClickListener(v -> confirmUninstall(record));
        uninstall.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 46)));
        buttons.addView(uninstall);
        LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        buttonParams.topMargin = Ui.dp(this, 12);
        buttons.setLayoutParams(buttonParams);
        card.addView(buttons);
        return card;
    }

    private View emptyCard() {
        LinearLayout card = Ui.card(this);
        card.setGravity(Gravity.CENTER);
        card.setPadding(Ui.dp(this, 24), Ui.dp(this, 28), Ui.dp(this, 24), Ui.dp(this, 28));
        card.addView(text("还没有分身", 17, R.color.text, true));
        TextView hint = text("点击“创建分身”，选择应用后可使用主用户空壳分身、系统分身或 APK 分身。", 13, R.color.muted, false);
        hint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = Ui.dp(this, 8);
        hint.setLayoutParams(params);
        card.addView(hint);
        return card;
    }

    private void pickApplication() {
        if (!rootReady) {
            Toast.makeText(this, "运行环境尚未就绪，请稍候或点击“重新检测”", Toast.LENGTH_SHORT).show();
            return;
        }
        if (registry.occupiedCount() >= CloneRegistry.MAX_CLONES) {
            Toast.makeText(this, "已达到 50 个分身上限", Toast.LENGTH_LONG).show();
            return;
        }
        startActivityForResult(new Intent(this, AppPickerActivity.class), PICK_APP_REQUEST);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == ALL_FILES_ACCESS_REQUEST) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R
                    || !Environment.isExternalStorageManager()) {
                Toast.makeText(this, "未授予所有文件访问权限，部分 APK 与日志功能可能受限",
                        Toast.LENGTH_LONG).show();
            }
            postAnnouncement();
            return;
        }
        if (requestCode == UNKNOWN_SOURCES_REQUEST) {
            if (!PackageInstallerBridge.canRequestInstalls(this)) {
                Toast.makeText(this, "未允许安装未知应用，创建分身会失败", Toast.LENGTH_LONG).show();
            }
            return;
        }
        if (requestCode != PICK_APP_REQUEST || resultCode != RESULT_OK || data == null) return;
        String packageName = data.getStringExtra(AppPickerActivity.EXTRA_PACKAGE);
        String label = data.getStringExtra(AppPickerActivity.EXTRA_LABEL);
        if (packageName == null) return;
        String[] modes = {
                "主用户空壳分身（推荐）",
                "系统分身（工作资料 / 第二用户）",
                "APK 重打包分身"
        };
        int[] selectedMode = {CREATE_SHELL};
        new AlertDialog.Builder(this)
                .setTitle("选择分身方式")
                .setMessage("主用户空壳分身会安装为普通应用，桌面、PackageManager 和 LSPosed 都能看到宿主包；原 APK 以原签名内嵌运行，支持同签名 Split APK。部分第三方加固仍可能不兼容当前安卓版本。\n\n未 Root 时会通过系统安装器安装，每个分身需要在弹窗中确认一次；系统分身/工作资料仍需要 Root。\n\n选择后点击“继续”。")
                .setSingleChoiceItems(modes, CREATE_SHELL, (dialog, which) -> selectedMode[0] = which)
                .setPositiveButton("继续", (dialog, which) ->
                        createClone(packageName, label, selectedMode[0]))
                .setNegativeButton("取消", null)
                .show();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != STORAGE_PERMISSION_REQUEST) return;
        for (int result : grantResults) {
            if (result != PackageManager.PERMISSION_GRANTED) {
                Toast.makeText(this, "未授予存储权限，部分 APK 与日志功能可能受限",
                        Toast.LENGTH_LONG).show();
                postAnnouncement();
                return;
            }
        }
        postAnnouncement();
    }

    private void createClone(String packageName, String label, int mode) {
        if (busy) {
            Toast.makeText(this, "已有任务正在执行，请稍后再试", Toast.LENGTH_SHORT).show();
            return;
        }
        if (mode < CREATE_SHELL || mode > CREATE_APK) {
            Toast.makeText(this, "请选择有效的分身方式", Toast.LENGTH_SHORT).show();
            return;
        }
        busy = true;
        createButton.setEnabled(false);
        refreshButton.setEnabled(false);
        ProgressDialog progress = new ProgressDialog(this);
        progress.setTitle(mode == CREATE_SHELL ? "正在创建主用户空壳分身"
                : mode == CREATE_SYSTEM ? "正在创建系统分身" : "正在创建 APK 分身");
        progress.setMessage("准备中…");
        progress.setIndeterminate(false);
        progress.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        progress.setMax(100);
        progress.setCancelable(false);
        progress.show();
        activeProgress = progress;
        executor.execute(() -> {
            try {
                CloneRegistry.Record created;
                if (mode == CREATE_SHELL) {
                    created = engine.createShell(packageName, label, (message, percent) -> ui(() -> {
                        progress.setMessage(message);
                        progress.setProgress(percent);
                    }));
                } else if (mode == CREATE_SYSTEM) {
                    created = engine.createSystemClone(packageName, label, (message, percent) -> ui(() -> {
                        progress.setMessage(message);
                        progress.setProgress(percent);
                    }));
                } else {
                    created = engine.create(packageName, label, (message, percent) -> ui(() -> {
                        progress.setMessage(message);
                        progress.setProgress(percent);
                    }));
                }
                ui(() -> {
                    progress.dismiss();
                    busy = false;
                    new AlertDialog.Builder(this)
                            .setTitle("创建完成")
                            .setMessage(createdMessage(created))
                            .setPositiveButton("知道了", null)
                            .show();
                    refresh();
                });
            } catch (Exception error) {
                ui(() -> {
                    progress.dismiss();
                    busy = false;
                    render(registry.snapshot());
                    new AlertDialog.Builder(this)
                            .setTitle("创建失败")
                            .setMessage(error.getMessage() == null ? error.toString() : error.getMessage())
                            .setPositiveButton("知道了", null)
                            .show();
                });
            }
        });
    }

    private String createdMessage(CloneRegistry.Record record) {
        String installerNote = RootManager.isRootAvailable()
                ? "" : "\n\n本次通过系统安装器安装；之后每创建一个分身，都需要在系统弹窗中确认一次。";
        if (CloneRegistry.MODE_SHELL.equals(record.mode)) {
            return "主用户空壳分身已作为普通 APK 安装。请回到桌面查看图标。\n\n其他应用可通过 PackageManager 枚举和启动它；LSPosed 会看到空壳宿主进程。若模块只按原包名匹配，请在模块中选择分身宿主包名。首次启动会解包并加载内嵌主 APK 和 Split APK，可能需要几秒。\n\n若原应用提示“使用的加固技术还没有适配当前安卓系统版本”，说明其加固组件未适配当前系统或虚拟运行环境；这不是分包安装错误。可尝试系统分身，或向应用开发者反馈。"
                    + installerNote;
        }
        if (!record.isSystem()) {
            return "APK 分身已作为普通应用安装。请回到安卓桌面查看新图标；如果桌面未立即刷新，可重启桌面。\n\n其他应用也可通过 PackageManager 启动分身，或查询 content://com.qodercn.multispace.clones 读取分身列表。"
                    + installerNote;
        }
        if (CloneRegistry.MODE_PROFILE.equals(record.mode)) {
            return "系统工作资料分身已创建，原 APK、包名和签名均未修改。请回到桌面查看带工作资料角标的图标；如果桌面未显示，可点击分身卡片的“启动”。\n\n系统分身数量由 Android 和 ROM 限制，无法保证达到 50 个。";
        }
        return "第二用户分身已创建，原 APK、包名和签名均未修改。点击分身卡片的“启动”会切换到该用户；也可从系统用户菜单切换。\n\n系统分身数量由 Android 和 ROM 限制，无法保证达到 50 个。";
    }

    private boolean needsShellUpdate(CloneRegistry.Record record) {
        if (!CloneRegistry.MODE_SHELL.equals(record.mode)) return false;
        if (!CloneRegistry.ACTIVE.equals(record.status)) return false;
        try {
            return getPackageManager().getPackageInfo(record.clonePackage, 0).versionCode
                    < CloneEngine.SHELL_HOST_VERSION_CODE;
        } catch (PackageManager.NameNotFoundException error) {
            return true;
        }
    }

    private void confirmShellUpdate(CloneRegistry.Record record) {
        if (busy) return;
        new AlertDialog.Builder(this)
                .setTitle("更新空壳内核")
                .setMessage("将使用当前管理器的内核原位更新这个空壳，保留分身数据和桌面图标。"
                        + (rootReady ? "" : "未 Root 时会弹出系统安装确认界面，请点击安装。")
                        + "原应用仍需安装在手机中；若管理器签名密钥已丢失，更新会失败。")
                .setPositiveButton("更新", (dialog, which) -> updateShellClone(record))
                .setNegativeButton("取消", null)
                .show();
    }

    private void updateShellClone(CloneRegistry.Record record) {
        if (busy) return;
        busy = true;
        createButton.setEnabled(false);
        refreshButton.setEnabled(false);
        ProgressDialog progress = new ProgressDialog(this);
        progress.setTitle("正在更新空壳内核");
        progress.setMessage("准备中…");
        progress.setIndeterminate(false);
        progress.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        progress.setMax(100);
        progress.setCancelable(false);
        progress.show();
        activeProgress = progress;
        executor.execute(() -> {
            try {
                engine.updateShell(record, (message, percent) -> ui(() -> {
                    progress.setMessage(message);
                    progress.setProgress(percent);
                }));
                ui(() -> {
                    progress.dismiss();
                    busy = false;
                    new AlertDialog.Builder(this)
                            .setTitle("更新完成")
                            .setMessage("空壳内核已原位更新，分身数据已保留。请重新打开分身。")
                            .setPositiveButton("知道了", null)
                            .show();
                    refresh();
                });
            } catch (Exception error) {
                ui(() -> {
                    progress.dismiss();
                    busy = false;
                    render(registry.snapshot());
                    new AlertDialog.Builder(this)
                            .setTitle("更新失败")
                            .setMessage(error.getMessage() == null ? error.toString() : error.getMessage())
                            .setPositiveButton("知道了", null)
                            .show();
                });
            }
        });
    }

    private void launch(CloneRegistry.Record record) {
        if (!record.isSystem()) {
            startInstalledClone(record);
            return;
        }
        if (busy) return;
        busy = true;
        createButton.setEnabled(false);
        refreshButton.setEnabled(false);
        ProgressDialog progress = new ProgressDialog(this);
        progress.setMessage(CloneRegistry.MODE_USER.equals(record.mode)
                ? "正在切换系统用户…" : "正在启动工作资料分身…");
        progress.setIndeterminate(true);
        progress.setCancelable(false);
        progress.show();
        executor.execute(() -> {
            try {
                engine.launchSystem(record);
                ui(() -> {
                    progress.dismiss();
                    busy = false;
                    render(registry.snapshot());
                });
            } catch (Exception error) {
                ui(() -> {
                    progress.dismiss();
                    busy = false;
                    render(registry.snapshot());
                    Toast.makeText(this, error.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void startInstalledClone(CloneRegistry.Record record) {
        Intent intent = getPackageManager().getLaunchIntentForPackage(record.clonePackage);
        if (intent == null || intent.getComponent() == null) {
            Toast.makeText(this, "未找到桌面启动组件", Toast.LENGTH_LONG).show();
            return;
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            startActivity(intent);
        } catch (Exception error) {
            Toast.makeText(this, "启动失败：" + error.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void readCrashLog(CloneRegistry.Record record) {
        if (busy) return;
        busy = true;
        createButton.setEnabled(false);
        refreshButton.setEnabled(false);
        ProgressDialog progress = new ProgressDialog(this);
        progress.setTitle("正在读取闪退日志");
        progress.setMessage("请先重现一次闪退，再点击“日志”…");
        progress.setIndeterminate(true);
        progress.setCancelable(false);
        progress.show();
        activeProgress = progress;
        executor.execute(() -> {
            try {
                String log = engine.readCrashLog(record.clonePackage);
                ui(() -> {
                    progress.dismiss();
                    busy = false;
                    render(registry.snapshot());
                    showCrashLog(record.label, log);
                });
            } catch (Exception error) {
                ui(() -> {
                    progress.dismiss();
                    busy = false;
                    render(registry.snapshot());
                    new AlertDialog.Builder(this)
                            .setTitle("日志读取失败")
                            .setMessage(error.getMessage() == null ? error.toString() : error.getMessage())
                            .setPositiveButton("知道了", null)
                            .show();
                });
            }
        });
    }

    private void showCrashLog(String label, String log) {
        TextView content = text(log, 12, R.color.text, false);
        content.setTypeface(Typeface.MONOSPACE);
        content.setTextIsSelectable(true);
        int padding = Ui.dp(this, 16);
        content.setPadding(padding, padding, padding, padding);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(this)
                .setTitle((label == null ? "分身" : label) + " · 闪退日志")
                .setView(scroll)
                .setPositiveButton("复制", (dialog, which) -> copyCrashLog(log))
                .setNegativeButton("关闭", null)
                .show();
    }

    private void copyCrashLog(String log) {
        android.content.ClipboardManager clipboard =
                (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (clipboard == null) {
            Toast.makeText(this, "无法访问剪贴板", Toast.LENGTH_SHORT).show();
            return;
        }
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("分身闪退日志", log));
        Toast.makeText(this, "日志已复制", Toast.LENGTH_SHORT).show();
    }

    private void confirmUninstall(CloneRegistry.Record record) {
        String message = record.isSystem()
                ? "将删除“" + record.label + "”所在的整个系统用户/工作资料，其中的账号、应用和数据都会删除。主用户中的原应用不会受影响。"
                : "“" + record.label + "”的账号、聊天记录和本地数据都会被删除。原应用不会受影响。";
        new AlertDialog.Builder(this)
                .setTitle(record.isSystem() ? "删除系统分身？" : "卸载这个分身？")
                .setMessage(message)
                .setPositiveButton(record.isSystem() ? "删除" : "卸载", (dialog, which) -> uninstall(record))
                .setNegativeButton("取消", null)
                .show();
    }

    private void uninstall(CloneRegistry.Record record) {
        if (busy) return;
        busy = true;
        createButton.setEnabled(false);
        refreshButton.setEnabled(false);
        ProgressDialog progress = new ProgressDialog(this);
        progress.setMessage("正在卸载…");
        progress.setIndeterminate(true);
        progress.setCancelable(false);
        progress.show();
        activeProgress = progress;
        executor.execute(() -> {
            try {
                engine.uninstall(record);
                ui(() -> {
                    progress.dismiss();
                    busy = false;
                    render(registry.snapshot());
                    Toast.makeText(this, "分身已卸载", Toast.LENGTH_SHORT).show();
                });
            } catch (Exception error) {
                ui(() -> {
                    progress.dismiss();
                    busy = false;
                    render(registry.snapshot());
                    Toast.makeText(this, error.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void ui(Runnable action) {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            action.run();
        });
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        view.setTextColor(Ui.color(this, color));
        view.setLineSpacing(Ui.dp(this, 2), 1);
        if (bold) view.setTypeface(view.getTypeface(), Typeface.BOLD);
        return view;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!busy) refresh();
    }

    @Override
    protected void onDestroy() {
        if (activeProgress != null && activeProgress.isShowing()) activeProgress.dismiss();
        executor.shutdownNow();
        super.onDestroy();
    }
}
