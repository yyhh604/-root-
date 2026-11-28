package com.qodercn.multispace;

import static org.junit.Assert.*;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

public class ApkRepackerTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    @Test
    public void stripsOldSignatureAndAlignsNativeLibrary() throws Exception {
        String source = "com.example.messenger";
        String clone = ClonePackageName.create(source, 3);
        byte[] patchedManifest = BinaryXml.patch(BinaryXmlTest.manifest(), source, clone,
                "Messenger · 分身 3", "1|" + source + "|3");
        File input = new File(temporary.getRoot(), "input.apk");
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(input))) {
            add(zip, "AndroidManifest.xml", BinaryXmlTest.manifest(), ZipEntry.DEFLATED);
            add(zip, "classes.dex", new byte[] { 1, 2, 3, 4 }, ZipEntry.DEFLATED);
            add(zip, "resources.arsc", new byte[] { 2, 0, 0, 0 }, ZipEntry.STORED);
            add(zip, "lib/x86_64/libsample.so", new byte[300], ZipEntry.STORED);
            add(zip, "META-INF/OLDSIG.RSA", new byte[] { 9, 9, 9 }, ZipEntry.DEFLATED);
        }

        File output = new File(temporary.getRoot(), "output.apk");
        ApkRepacker.repack(input, output, patchedManifest);
        try (ZipFile zip = new ZipFile(output)) {
            assertNull(zip.getEntry("META-INF/OLDSIG.RSA"));
            try (InputStream in = zip.getInputStream(zip.getEntry("AndroidManifest.xml"))) {
                byte[] bytes = readAll(in);
                assertEquals(clone, BinaryXml.readPackageName(bytes));
            }
        }
        assertTrue(isNativeDataAligned(output));
        assertTrue(isResourceTableAligned(output));
    }

    @Test
    public void embedsOriginalApkAndSplitAsHostAssets() throws Exception {
        String source = "com.example.messenger";
        String clone = ClonePackageName.create(source, 4);
        byte[] patchedManifest = BinaryXml.patch(BinaryXmlTest.manifest(), source, clone,
                "Messenger · 分身 4", "2|" + source + "|4");
        File input = new File(temporary.getRoot(), "host.apk");
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(input))) {
            add(zip, "AndroidManifest.xml", BinaryXmlTest.manifest(), ZipEntry.DEFLATED);
            add(zip, "classes.dex", new byte[] { 1, 2, 3, 4 }, ZipEntry.DEFLATED);
        }
        File payload = new File(temporary.getRoot(), "original.apk");
        Files.write(payload.toPath(), new byte[] { 8, 7, 6, 5, 4 });
        File split = new File(temporary.getRoot(), "config.arm64_v8a.apk");
        Files.write(split.toPath(), new byte[] { 3, 1, 4, 1, 5 });
        java.util.Map<String, File> assets = new java.util.LinkedHashMap<>();
        assets.put("assets/payload/base.apk", payload);
        assets.put("assets/payload/splits/split_001_config.arm64_v8a.apk", split);

        File output = new File(temporary.getRoot(), "shell.apk");
        ApkRepacker.repack(input, output, patchedManifest, assets);
        try (ZipFile zip = new ZipFile(output)) {
            assertNull(zip.getEntry("payload/base.apk"));
            assertNotNull(zip.getEntry("assets/payload/base.apk"));
            assertArrayEquals(new byte[] { 8, 7, 6, 5, 4 },
                    readAll(zip.getInputStream(zip.getEntry("assets/payload/base.apk"))));
            ZipEntry splitEntry = zip.getEntry("assets/payload/splits/split_001_config.arm64_v8a.apk");
            assertNotNull(splitEntry);
            assertArrayEquals(new byte[] { 3, 1, 4, 1, 5 },
                    readAll(zip.getInputStream(splitEntry)));
            try (InputStream in = zip.getInputStream(zip.getEntry("AndroidManifest.xml"))) {
                assertEquals(clone, BinaryXml.readPackageName(readAll(in)));
            }
        }
    }

    private static void add(ZipOutputStream zip, String name, byte[] bytes, int method) throws Exception {
        ZipEntry entry = new ZipEntry(name);
        entry.setMethod(method);
        if (method == ZipEntry.STORED) {
            java.util.zip.CRC32 crc = new java.util.zip.CRC32();
            crc.update(bytes);
            entry.setSize(bytes.length);
            entry.setCompressedSize(bytes.length);
            entry.setCrc(crc.getValue());
        }
        zip.putNextEntry(entry);
        zip.write(bytes);
        zip.closeEntry();
    }

    static boolean isNativeDataAligned(File apk) throws Exception {
        byte[] bytes = Files.readAllBytes(apk.toPath());
        ByteBuffer buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        int offset = 0;
        while (offset + 30 <= bytes.length && buffer.getInt(offset) == 0x04034b50) {
            int method = buffer.getShort(offset + 8) & 0xffff;
            int compressed = buffer.getInt(offset + 18);
            int nameLength = buffer.getShort(offset + 26) & 0xffff;
            int extraLength = buffer.getShort(offset + 28) & 0xffff;
            String name = new String(bytes, offset + 30, nameLength, StandardCharsets.UTF_8);
            if (name.endsWith(".so")) {
                if (method != ZipEntry.STORED) return false;
                long dataOffset = offset + 30L + nameLength + extraLength;
                if (dataOffset % (16 * 1024) != 0) return false;
            }
            offset += 30 + nameLength + extraLength + compressed;
        }
        return true;
    }

    static boolean isResourceTableAligned(File apk) throws Exception {
        byte[] bytes = Files.readAllBytes(apk.toPath());
        ByteBuffer buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        int offset = 0;
        while (offset + 30 <= bytes.length && buffer.getInt(offset) == 0x04034b50) {
            int method = buffer.getShort(offset + 8) & 0xffff;
            int compressed = buffer.getInt(offset + 18);
            int nameLength = buffer.getShort(offset + 26) & 0xffff;
            int extraLength = buffer.getShort(offset + 28) & 0xffff;
            String name = new String(bytes, offset + 30, nameLength, StandardCharsets.UTF_8);
            if (name.equals("resources.arsc")) {
                long dataOffset = offset + 30L + nameLength + extraLength;
                return method == ZipEntry.STORED && dataOffset % 4 == 0;
            }
            offset += 30 + nameLength + extraLength + compressed;
        }
        return false;
    }

    private static byte[] readAll(InputStream input) throws Exception {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int read;
        while ((read = input.read(buffer)) != -1) out.write(buffer, 0, read);
        return out.toByteArray();
    }
}
