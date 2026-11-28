package com.qodercn.multispace;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

final class CloneInventory {
    static final String MARKER_KEY = "com.qodercn.multispace.source";
    static final String MARKER_PREFIX = "1|";
    static final String SHELL_MARKER_PREFIX = "2|";

    private CloneInventory() { }

    static final class Discovered {
        final String sourcePackage;
        final String clonePackage;
        final int id;
        final String label;
        final String mode;

        Discovered(String sourcePackage, String clonePackage, int id, String label, String mode) {
            this.sourcePackage = sourcePackage;
            this.clonePackage = clonePackage;
            this.id = id;
            this.label = label;
            this.mode = mode;
        }
    }

    static List<Discovered> discover(Context context) {
        List<Discovered> result = new ArrayList<>();
        PackageManager pm = context.getPackageManager();
        List<ApplicationInfo> apps = pm.getInstalledApplications(PackageManager.GET_META_DATA);
        for (ApplicationInfo info : apps) {
            Discovered item = discoverApplication(pm, info);
            if (item != null) result.add(item);
        }
        return result;
    }

    static List<Discovered> discoverShallow(Context context) {
        List<Discovered> result = new ArrayList<>();
        for (ApplicationInfo info : context.getPackageManager()
                .getInstalledApplications(PackageManager.GET_META_DATA)) {
            if (info.metaData == null) continue;
            Discovered item = parseDiscovered(info.packageName, null,
                    metadataString(info.metaData, MARKER_KEY));
            if (item != null) result.add(item);
        }
        return result;
    }

    static Discovered discoverApplication(PackageManager pm, ApplicationInfo info) {
        if (info == null || info.packageName == null) return null;
        String marker = info.metaData == null ? null : metadataString(info.metaData, MARKER_KEY);
        if (marker == null) {
            try {
                BinaryXml.ManifestInfo manifest = readApkManifest(new File(info.publicSourceDir));
                marker = manifest.metadata.get(MARKER_KEY);
            } catch (IOException | RuntimeException ignored) {
                // A malformed or unreadable unrelated APK must not block the scan.
            }
        }
        if (marker == null) return null;
        String label = null;
        try {
            CharSequence value = pm.getApplicationLabel(info);
            if (value != null) label = value.toString();
        } catch (RuntimeException ignored) {
            // The package name is still enough to restore a usable clone card.
        }
        return parseDiscovered(info.packageName, label, marker);
    }

    static Discovered discoverApk(File apk) {
        if (apk == null || !apk.isFile()) return null;
        try {
            BinaryXml.ManifestInfo manifest = readApkManifest(apk);
            return parseDiscovered(manifest.packageName, manifest.label,
                    manifest.metadata.get(MARKER_KEY));
        } catch (IOException | RuntimeException ignored) {
            return null;
        }
    }

    static List<File> parsePackagePaths(String output) {
        List<File> paths = new ArrayList<>();
        if (output == null) return paths;
        for (String line : output.split("\\r?\\n")) {
            String value = line.trim();
            if (!value.startsWith("package:")) continue;
            int separator = value.lastIndexOf('=');
            if (separator <= "package:".length() || separator == value.length() - 1) continue;
            paths.add(new File(value.substring("package:".length(), separator)));
        }
        return paths;
    }

    private static Discovered parseDiscovered(String clonePackage, String label, String marker) {
        if (marker == null || clonePackage == null || clonePackage.isEmpty()) return null;
        final String mode;
        if (marker.startsWith(MARKER_PREFIX)) {
            mode = CloneRegistry.MODE_APK;
        } else if (marker.startsWith(SHELL_MARKER_PREFIX)) {
            mode = CloneRegistry.MODE_SHELL;
        } else {
            return null;
        }
        String[] parts = marker.split("\\|", -1);
        if (parts.length != 3 || parts[1].isEmpty()) return null;
        try {
            int id = Integer.parseInt(parts[2]);
            if (id < 1 || id > CloneRegistry.MAX_CLONES) return null;
            return new Discovered(parts[1], clonePackage, id,
                    label == null || label.isEmpty() ? clonePackage : label, mode);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static BinaryXml.ManifestInfo readApkManifest(File apk) throws IOException {
        try (ZipFile zip = new ZipFile(apk)) {
            ZipEntry entry = zip.getEntry("AndroidManifest.xml");
            if (entry == null) throw new IOException("APK 缺少 AndroidManifest.xml");
            try (InputStream input = zip.getInputStream(entry);
                 ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = input.read(buffer)) != -1) output.write(buffer, 0, read);
                return BinaryXml.readManifestInfo(output.toByteArray());
            }
        }
    }

    static Drawable icon(Context context, String packageName) {
        try {
            return context.getPackageManager().getApplicationIcon(packageName);
        } catch (Exception ignored) {
            return context.getDrawable(android.R.drawable.sym_def_app_icon);
        }
    }

    private static String metadataString(android.os.Bundle metadata, String key) {
        try {
            Object value = metadata.get(key);
            return value instanceof CharSequence ? value.toString() : null;
        } catch (RuntimeException ignored) {
            return null;
        }
    }
}
