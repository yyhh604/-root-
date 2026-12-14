package com.qodercn.multispace;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * 把缓存里的 APK 以 content:// 交给系统安装器。
 *
 * <p>只暴露 {@code cache/apk-share} 下的 {@code .apk} 文件，其余路径一律拒绝；内容本身就是
 * 用户自己装的公开应用安装包，不涉及隐私数据。
 */
public final class ApkProvider extends ContentProvider {
    static final String AUTHORITY = "com.qodercn.multispace.apks";
    private static final String MIME_APK = "application/vnd.android.package-archive";

    static Uri uriFor(File file) {
        return new Uri.Builder().scheme("content").authority(AUTHORITY)
                .appendPath(file.getName()).build();
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public String getType(Uri uri) {
        return MIME_APK;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("只允许读取");
        File file = resolve(uri);
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    private File resolve(Uri uri) throws FileNotFoundException {
        String name = uri.getLastPathSegment();
        if (name == null || name.contains("/") || name.contains("..") || !name.endsWith(".apk")) {
            throw new FileNotFoundException("不允许的文件名");
        }
        File dir = new File(getContext().getCacheDir(), "apk-share");
        File file = new File(dir, name);
        try {
            if (!file.getCanonicalPath().startsWith(dir.getCanonicalPath() + File.separator)) {
                throw new FileNotFoundException("越界访问");
            }
        } catch (java.io.IOException error) {
            throw new FileNotFoundException("路径无效");
        }
        if (!file.isFile()) throw new FileNotFoundException("文件不存在");
        return file;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs,
                        String sortOrder) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
