package com.qodercn.multispace;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * 工作资料内的安装入口：把用户选中的 APK 复制到本资料的缓存，再交给系统安装器。
 *
 * <p>为什么不直接从主用户“推”进来：跨资料传文件要靠跨资料意图授权，各家 ROM 支持度差别很大；
 * 而“在工作资料里自己选一个安装包”不依赖任何跨资料能力，只要文件选得到就一定能装上。
 * 微信、QQ 装进来后仍是原包名原签名，应用自己看不出这是第二份。
 */
public final class ProfileInstallActivity extends Activity {
    private static final int PICK_APK = 3101;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!WorkProfile.insideProfile(this)) {
            Toast.makeText(this, "这个界面只在工作资料里使用", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        Uri incoming = getIntent() == null ? null : getIntent().getData();
        if (incoming != null) {
            installFrom(incoming);
            return;
        }
        Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
        pick.setType("application/vnd.android.package-archive");
        pick.addCategory(Intent.CATEGORY_OPENABLE);
        try {
            startActivityForResult(pick, PICK_APK);
        } catch (Exception error) {
            Toast.makeText(this, "本机没有可用的文件选择界面", Toast.LENGTH_LONG).show();
            finish();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_APK) return;
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            finish();
            return;
        }
        installFrom(data.getData());
    }

    private void installFrom(Uri uri) {
        try {
            File target = copyToProfileCache(uri);
            Uri local = ApkProvider.uriFor(target);
            Intent install = new Intent(Intent.ACTION_VIEW);
            install.setDataAndType(local, "application/vnd.android.package-archive");
            install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(install);
            Toast.makeText(this, "已交给系统安装器，请在弹出的界面点“安装”", Toast.LENGTH_LONG).show();
        } catch (Exception error) {
            Toast.makeText(this, "打开安装器失败：" + error.getMessage(), Toast.LENGTH_LONG).show();
        } finally {
            finish();
        }
    }

    private File copyToProfileCache(Uri uri) throws Exception {
        ContentResolver resolver = getContentResolver();
        File dir = new File(getCacheDir(), "apk-share");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new Exception("无法创建临时目录");
        File target = new File(dir, "install-" + System.currentTimeMillis() + ".apk");
        try (InputStream in = resolver.openInputStream(uri);
             OutputStream out = new FileOutputStream(target)) {
            if (in == null) throw new Exception("读不到所选文件");
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) out.write(buffer, 0, read);
            out.flush();
        }
        if (target.length() < 1024) throw new Exception("所选文件不是有效的 APK");
        return target;
    }
}
