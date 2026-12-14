package com.qodercn.multispace;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 工作资料侧的桥接界面：主用户点一下，这里替用户把事做完。
 *
 * <p>为什么必须有这么一层：Android 不允许主用户的普通应用直接往工作资料里装东西或启动应用。
 * 但资料的所有者（也就是本应用在资料里的实例）可以。于是主用户发一条带 action 的意图，
 * 由系统转发到这里，由这里用资料自己的权限完成安装或启动。用户全程只需要点一次。
 */
public final class ProfileBridgeActivity extends Activity {

    private final Handler handler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!WorkProfile.insideProfile(this)) {
            // 主用户那份是空壳，什么都不做，避免误拦截。
            finish();
            return;
        }
        WorkProfile.enableBridge(this);
        WorkProfile.registerBridge(this);

        String op = getIntent() == null ? null : getIntent().getStringExtra(WorkProfile.EXTRA_OP);
        String packageName = getIntent() == null ? null
                : getIntent().getStringExtra(WorkProfile.EXTRA_PACKAGE);

        if (WorkProfile.OP_PREPARE.equals(op)) {
            finish();
            return;
        }
        if (WorkProfile.OP_LAUNCH.equals(op)) {
            launch(packageName);
            return;
        }
        install(packageName);
    }

    private void install(String packageName) {
        if (packageName == null) {
            show("没有指定要安装的应用", false);
            return;
        }
        show("正在把应用安装到工作资料…", true);
        final String result = WorkProfile.installIntoProfile(this, packageName);
        final boolean ok = result.startsWith("已安装");
        show(result, ok);
        handler.postDelayed(this::finish, ok ? 1600 : 2600);
    }

    private void launch(String packageName) {
        if (packageName == null) {
            finish();
            return;
        }
        Intent intent = getPackageManager().getLaunchIntentForPackage(packageName);
        if (intent == null) {
            show("工作资料里还没有这个应用，先安装", false);
            handler.postDelayed(this::finish, 2600);
            return;
        }
        try {
            startActivity(intent);
        } catch (Throwable error) {
            show("启动失败：" + error.getMessage(), false);
            handler.postDelayed(this::finish, 2600);
        }
        finish();
    }

    private void show(String message, boolean ok) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(Color.parseColor("#F5F6F8"));
        root.setPadding(Ui.dp(this, 28), Ui.dp(this, 28), Ui.dp(this, 28), Ui.dp(this, 28));

        TextView title = new TextView(this);
        title.setText("木易多开 · 工作资料");
        title.setTextSize(16f);
        title.setTextColor(Color.parseColor("#8A8F99"));
        root.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView body = new TextView(this);
        body.setText(message);
        body.setTextSize(15f);
        body.setTextColor(Color.parseColor(ok ? "#1F2329" : "#D93026"));
        LinearLayout.LayoutParams bodyParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bodyParams.topMargin = Ui.dp(this, 12);
        body.setLayoutParams(bodyParams);
        root.addView(body);

        setContentView(root);
        if (getWindow() != null) getWindow().setBackgroundDrawable(new ColorDrawable(0xFFF5F6F8));
    }
}
