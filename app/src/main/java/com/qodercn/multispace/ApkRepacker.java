package com.qodercn.multispace;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Rebuilds an APK without its old signatures and preserves 16 KiB native-library alignment. */
final class ApkRepacker {
    private static final int STORED = ZipEntry.STORED;
    private static final int DEFLATED = ZipEntry.DEFLATED;
    private static final int NATIVE_ALIGNMENT = 16 * 1024;
    private static final int ALIGNMENT_EXTRA_ID = 0xd935;

    private ApkRepacker() { }

    static void repack(File input, File output, byte[] patchedManifest) throws IOException {
        repack(input, output, patchedManifest, java.util.Collections.emptyMap());
    }

    static void repack(File input, File output, byte[] patchedManifest,
                       Map<String, File> additionalEntries) throws IOException {
        File parent = output.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("无法创建输出目录");
        }
        File tempOutput = new File(parent, output.getName() + ".rewrite");
        List<PreparedEntry> entries = new ArrayList<>();
        try (ZipFile zip = new ZipFile(input)) {
            for (ZipEntry source : Collections.list(zip.entries())) {
                String name = source.getName();
                if (isSignatureEntry(name) || additionalEntries.containsKey(name)) continue;
                int method = name.endsWith(".so") || name.equals("resources.arsc")
                        ? STORED : DEFLATED;
                boolean replaceManifest = "AndroidManifest.xml".equals(name);
                if (replaceManifest && patchedManifest == null) {
                    throw new IOException("缺少修改后的 Manifest");
                }
                try (InputStream raw = replaceManifest
                        ? new java.io.ByteArrayInputStream(patchedManifest)
                        : new BufferedInputStream(zip.getInputStream(source))) {
                    entries.add(prepareEntry(name, method, raw, source.getTime(), parent));
                }
            }
            for (Map.Entry<String, File> additional : additionalEntries.entrySet()) {
                String name = additional.getKey();
                File file = additional.getValue();
                if (name == null || name.isEmpty() || name.startsWith("/")
                        || isSignatureEntry(name) || "AndroidManifest.xml".equals(name)) {
                    throw new IOException("无效的附加 APK 条目：" + name);
                }
                if (!file.isFile()) throw new IOException("附加 APK 条目不存在：" + file);
                try (InputStream raw = new BufferedInputStream(new FileInputStream(file))) {
                    entries.add(prepareEntry(name, DEFLATED, raw, file.lastModified(), parent));
                }
            }
        } catch (IOException | RuntimeException error) {
            cleanupEntries(entries);
            throw error;
        }

        try (RandomAccessOutput out = new RandomAccessOutput(tempOutput)) {
            for (PreparedEntry entry : entries) {
                entry.localOffset = out.position();
                byte[] name = entry.name.getBytes(StandardCharsets.UTF_8);
                byte[] localExtra = alignmentExtra(entry, out.position(), name.length);
                out.writeInt(0x04034b50);
                out.writeShort(20);
                out.writeShort(0x0800);
                out.writeShort(entry.method);
                out.writeShort(entry.time);
                out.writeShort(entry.date);
                out.writeInt(entry.crc);
                out.writeInt(entry.compressedSize);
                out.writeInt(entry.size);
                out.writeShort(name.length);
                out.writeShort(localExtra.length);
                out.write(name);
                out.write(localExtra);
                try (InputStream in = new FileInputStream(entry.cache)) {
                    byte[] buffer = new byte[128 * 1024];
                    int read;
                    while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
                }
            }
            long centralOffset = out.position();
            for (PreparedEntry entry : entries) {
                byte[] name = entry.name.getBytes(StandardCharsets.UTF_8);
                out.writeInt(0x02014b50);
                out.writeShort(20);
                out.writeShort(20);
                out.writeShort(0x0800);
                out.writeShort(entry.method);
                out.writeShort(entry.time);
                out.writeShort(entry.date);
                out.writeInt(entry.crc);
                out.writeInt(entry.compressedSize);
                out.writeInt(entry.size);
                out.writeShort(name.length);
                out.writeShort(0);
                out.writeShort(0);
                out.writeShort(0);
                out.writeShort(0);
                out.writeInt(0);
                if (entry.localOffset > 0xffffffffL) {
                    throw new IOException("APK 超过当前 Zip32 偏移限制");
                }
                out.writeInt((int) entry.localOffset);
                out.write(name);
            }
            long centralSize = out.position() - centralOffset;
            if (entries.size() > 0xffff || centralSize > 0xffffffffL || centralOffset > 0xffffffffL) {
                throw new IOException("APK 超过当前 Zip32 写入器限制");
            }
            out.writeInt(0x06054b50);
            out.writeShort(0);
            out.writeShort(0);
            out.writeShort(entries.size());
            out.writeShort(entries.size());
            out.writeInt((int) centralSize);
            out.writeInt((int) centralOffset);
            out.writeShort(0);
        } catch (IOException | RuntimeException error) {
            tempOutput.delete();
            throw error;
        } finally {
            cleanupEntries(entries);
        }
        try {
            Files.move(tempOutput.toPath(), output.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException error) {
            tempOutput.delete();
            throw error;
        }
    }

    private static PreparedEntry prepareEntry(String name, int method, InputStream raw,
                                               long time, File parent) throws IOException {
        File cached = File.createTempFile("multispace_entry_", ".bin", parent);
        boolean added = false;
        try {
            CRC32 crc = new CRC32();
            long size = 0;
            try (OutputStream buffered = new BufferedOutputStream(new FileOutputStream(cached))) {
                OutputStream cachedOut = method == DEFLATED
                        ? new DeflaterOutputStream(buffered, new Deflater(Deflater.DEFAULT_COMPRESSION, true))
                        : buffered;
                byte[] buffer = new byte[128 * 1024];
                int read;
                while ((read = raw.read(buffer)) != -1) {
                    crc.update(buffer, 0, read);
                    size += read;
                    cachedOut.write(buffer, 0, read);
                }
                cachedOut.close();
            }
            if (size > 0xffffffffL || cached.length() > 0xffffffffL) {
                throw new IOException("APK 条目超过 4 GiB，当前版本不支持 Zip64：" + name);
            }
            PreparedEntry entry = new PreparedEntry(name, method, cached.length(), size,
                    (int) crc.getValue(), dosTime(time), cached);
            added = true;
            return entry;
        } finally {
            if (!added) cached.delete();
        }
    }

    private static void cleanupEntries(List<PreparedEntry> entries) {
        for (PreparedEntry entry : entries) entry.cache.delete();
    }

    private static boolean isSignatureEntry(String name) {
        String upper = name.toUpperCase(Locale.ROOT);
        return upper.equals("META-INF/MANIFEST.MF")
                || upper.endsWith(".RSA") || upper.endsWith(".DSA")
                || upper.endsWith(".EC") || upper.endsWith(".SF");
    }

    private static byte[] alignmentExtra(PreparedEntry entry, long localOffset, int nameLength) {
        if (entry.method != STORED) return new byte[0];
        int alignment = entry.name.endsWith(".so") ? NATIVE_ALIGNMENT : 4;
        long dataOffset = localOffset + 30 + nameLength;
        int remainder = (int) (dataOffset % alignment);
        int padding = remainder == 0 ? 0 : alignment - remainder;
        if (padding > 0 && padding < 4) padding += alignment;
        if (padding == 0) return new byte[0];
        if (padding > 65_535) throw new IllegalArgumentException("ZIP 对齐填充过大");
        byte[] extra = new byte[padding];
        extra[0] = (byte) ALIGNMENT_EXTRA_ID;
        extra[1] = (byte) (ALIGNMENT_EXTRA_ID >>> 8);
        int payload = padding - 4;
        extra[2] = (byte) payload;
        extra[3] = (byte) (payload >>> 8);
        return extra;
    }

    private static int dosTime(long millis) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(millis < 0 ? 0 : millis);
        int year = Math.max(1980, calendar.get(Calendar.YEAR));
        int date = ((Math.min(2107, year) - 1980) << 9)
                | ((calendar.get(Calendar.MONTH) + 1) << 5) | calendar.get(Calendar.DAY_OF_MONTH);
        int time = (calendar.get(Calendar.HOUR_OF_DAY) << 11)
                | (calendar.get(Calendar.MINUTE) << 5) | (calendar.get(Calendar.SECOND) / 2);
        return (time << 16) | date;
    }

    private static final class PreparedEntry {
        final String name;
        final int method;
        final int compressedSize;
        final int size;
        final int crc;
        final int time;
        final int date;
        final File cache;
        long localOffset;

        PreparedEntry(String name, int method, long compressedSize, long size, int crc,
                      int dosTime, File cache) {
            this.name = name;
            this.method = method;
            this.compressedSize = (int) compressedSize;
            this.size = (int) size;
            this.crc = crc;
            this.date = dosTime & 0xffff;
            this.time = (dosTime >>> 16) & 0xffff;
            this.cache = cache;
        }
    }

    private static final class RandomAccessOutput implements AutoCloseable {
        private final FileOutputStream stream;

        RandomAccessOutput(File file) throws IOException {
            stream = new FileOutputStream(file);
        }

        long position() throws IOException {
            return stream.getChannel().position();
        }

        void write(byte[] bytes) throws IOException {
            stream.write(bytes);
        }

        void write(byte[] bytes, int offset, int length) throws IOException {
            stream.write(bytes, offset, length);
        }

        void writeShort(int value) throws IOException {
            stream.write(value & 0xff);
            stream.write((value >>> 8) & 0xff);
        }

        void writeInt(int value) throws IOException {
            stream.write(value & 0xff);
            stream.write((value >>> 8) & 0xff);
            stream.write((value >>> 16) & 0xff);
            stream.write((value >>> 24) & 0xff);
        }

        @Override
        public void close() throws IOException {
            stream.close();
        }
    }
}
