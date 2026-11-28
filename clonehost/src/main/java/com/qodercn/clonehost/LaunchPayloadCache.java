package com.qodercn.clonehost;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

final class LaunchPayloadCache {
    private static final String FINGERPRINT = "fingerprint";
    private static final String COUNT = "count";
    private static final String INSTALLED = "installed";
    private final File receipt;
    private final Properties values = new Properties();

    LaunchPayloadCache(File receipt) {
        this.receipt = receipt;
        if (receipt.isFile()) {
            try (InputStream input = new FileInputStream(receipt)) {
                values.load(input);
            } catch (IOException ignored) {
                values.clear();
            }
        }
    }

    static String fingerprint(File hostApk, String identity) throws IOException {
        try (ZipFile apk = new ZipFile(hostApk)) {
            ZipEntry base = apk.getEntry("assets/payload/base.apk");
            String splitPrefix = "assets/payload/splits/";
            if (base == null) {
                base = apk.getEntry("payload/base.apk");
                splitPrefix = "payload/splits/";
            }
            if (base == null) throw new IOException("空壳缺少内嵌应用：payload/base.apk");

            List<ZipEntry> splits = new ArrayList<>();
            java.util.Enumeration<? extends ZipEntry> entries = apk.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (!entry.isDirectory() && entry.getName().startsWith(splitPrefix)
                        && entry.getName().endsWith(".apk")) {
                    splits.add(entry);
                }
            }
            Collections.sort(splits, (first, second) ->
                    first.getName().compareTo(second.getName()));

            MessageDigest digest = sha256();
            update(digest, identity);
            updateEntry(digest, base);
            for (ZipEntry split : splits) updateEntry(digest, split);
            return hex(digest.digest());
        }
    }

    boolean payloadsValid(String fingerprint, List<File> payloads) {
        if (payloads.isEmpty() || !fingerprint.equals(values.getProperty(FINGERPRINT))) {
            return false;
        }
        if (parseCount(values.getProperty(COUNT)) != payloads.size()) return false;
        for (int i = 0; i < payloads.size(); i++) {
            File payload = payloads.get(i);
            if (!payload.isFile()
                    || !payload.getAbsolutePath().equals(values.getProperty(pathKey(i)))
                    || payload.length() != parseSize(values.getProperty(sizeKey(i)))) {
                return false;
            }
        }
        return true;
    }

    boolean installedValid(String fingerprint) {
        return fingerprint.equals(values.getProperty(FINGERPRINT))
                && fingerprint.equals(values.getProperty(INSTALLED));
    }

    void markPayloads(String fingerprint, List<File> payloads) throws IOException {
        for (int i = 0; i < parseCount(values.getProperty(COUNT)); i++) {
            values.remove(pathKey(i));
            values.remove(sizeKey(i));
        }
        values.setProperty(FINGERPRINT, fingerprint);
        values.setProperty(COUNT, Integer.toString(payloads.size()));
        for (int i = 0; i < payloads.size(); i++) {
            values.setProperty(pathKey(i), payloads.get(i).getAbsolutePath());
            values.setProperty(sizeKey(i), Long.toString(payloads.get(i).length()));
        }
        values.remove(INSTALLED);
        save();
    }

    void markInstalled(String fingerprint) throws IOException {
        if (!fingerprint.equals(values.getProperty(FINGERPRINT))
                || fingerprint.equals(values.getProperty(INSTALLED))) return;
        values.setProperty(INSTALLED, fingerprint);
        save();
    }

    private void save() throws IOException {
        File parent = receipt.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new IOException("无法创建启动缓存目录");
        }
        File temporary = new File(parent, receipt.getName() + ".tmp");
        try (FileOutputStream output = new FileOutputStream(temporary)) {
            values.store(output, null);
            output.getFD().sync();
        }
        if (!temporary.renameTo(receipt)) {
            if (receipt.exists() && !receipt.delete()) {
                throw new IOException("无法更新启动缓存");
            }
            if (!temporary.renameTo(receipt)) throw new IOException("无法保存启动缓存");
        }
    }

    private static void update(MessageDigest digest, String value) {
        if (value == null) return;
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        digest.update(bytes, 0, bytes.length);
        digest.update((byte) 0);
    }

    private static void updateEntry(MessageDigest digest, ZipEntry entry) {
        update(digest, entry.getName());
        update(digest, Long.toString(entry.getSize()));
        update(digest, Long.toString(entry.getCrc()));
    }

    private static MessageDigest sha256() throws IOException {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException error) {
            throw new IOException("系统不支持 SHA-256", error);
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder result = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) result.append(String.format("%02x", value & 0xff));
        return result.toString();
    }

    private static int parseCount(String value) {
        try {
            return Integer.parseInt(value);
        } catch (RuntimeException error) {
            return -1;
        }
    }

    private static long parseSize(String value) {
        try {
            return Long.parseLong(value);
        } catch (RuntimeException error) {
            return -1;
        }
    }

    private static String pathKey(int index) {
        return "payload." + index + ".path";
    }

    private static String sizeKey(int index) {
        return "payload." + index + ".size";
    }
}
