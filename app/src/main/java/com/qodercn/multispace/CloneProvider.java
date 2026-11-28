package com.qodercn.multispace;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;

import java.io.File;
import java.util.List;

/** Read-only catalog so other apps can discover clones like other discoverable packages. */
public final class CloneProvider extends ContentProvider {
    public static final String AUTHORITY = "com.qodercn.multispace.clones";
    private static final String[] COLUMNS = {
            "_id", "source_package", "clone_package", "label", "status", "mode", "user_id"
    };

    private CloneRegistry registry;

    @Override
    public boolean onCreate() {
        registry = new CloneRegistry(new File(getContext().getFilesDir(), "clones.json"));
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        if (!AUTHORITY.equals(uri.getAuthority())) return null;
        MatrixCursor cursor = new MatrixCursor(projection == null ? COLUMNS : projection);
        registry = new CloneRegistry(new File(getContext().getFilesDir(), "clones.json"));
        List<CloneRegistry.Record> records = registry.snapshot();
        for (CloneRegistry.Record record : records) {
            if (!CloneRegistry.ACTIVE.equals(record.status)) continue;
            Object[] row = { record.id, record.sourcePackage, record.clonePackage,
                    record.label, record.status, record.mode, record.userId };
            cursor.addRow(projection == null ? row : project(row, projection));
        }
        return cursor;
    }

    private static Object[] project(Object[] fullRow, String[] projection) {
        Object[] result = new Object[projection.length];
        for (int i = 0; i < projection.length; i++) {
            for (int j = 0; j < COLUMNS.length; j++) {
                if (COLUMNS[j].equals(projection[i])) {
                    result[i] = fullRow[j];
                    break;
                }
            }
        }
        return result;
    }

    @Override public String getType(Uri uri) {
        return "vnd.android.cursor.dir/vnd.qodercn.multispace.clone";
    }

    @Override public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException("Clone catalog is read-only");
    }

    @Override public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("Clone catalog is read-only");
    }

    @Override public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("Clone catalog is read-only");
    }
}
