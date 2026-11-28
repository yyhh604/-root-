package com.qodercn.clonehost;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class LaunchPayloadCacheTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    @Test
    public void fingerprintsAssetsAndLegacyPayloads() throws Exception {
        File assets = hostApk("assets.apk", true);
        File legacy = hostApk("legacy.apk", false);
        String assetsFingerprint = LaunchPayloadCache.fingerprint(assets, "clone");
        String legacyFingerprint = LaunchPayloadCache.fingerprint(legacy, "clone");

        assertNotEquals(assetsFingerprint, legacyFingerprint);
        assertEquals(assetsFingerprint, LaunchPayloadCache.fingerprint(assets, "clone"));
        assertNotEquals(assetsFingerprint, LaunchPayloadCache.fingerprint(assets, "updated"));
    }

    @Test
    public void acceptsOnlyMatchingUntruncatedPayloads() throws Exception {
        File base = temporary.newFile("base.apk");
        File split = temporary.newFile("split.apk");
        Files.write(base.toPath(), new byte[] { 1, 2, 3 });
        Files.write(split.toPath(), new byte[] { 4, 5 });
        List<File> payloads = Arrays.asList(base, split);
        File receipt = new File(temporary.getRoot(), "receipt.properties");
        LaunchPayloadCache cache = new LaunchPayloadCache(receipt);

        cache.markPayloads("fingerprint", payloads);
        cache.markInstalled("fingerprint");
        LaunchPayloadCache restored = new LaunchPayloadCache(receipt);
        assertTrue(restored.payloadsValid("fingerprint", payloads));
        assertTrue(restored.installedValid("fingerprint"));
        assertFalse(restored.payloadsValid("other", payloads));

        Files.write(split.toPath(), new byte[] { 4 });
        restored = new LaunchPayloadCache(receipt);
        assertFalse(restored.payloadsValid("fingerprint", payloads));
        assertFalse(restored.installedValid("other"));
    }

    private File hostApk(String name, boolean assets) throws Exception {
        File file = temporary.newFile(name);
        String prefix = assets ? "assets/payload/" : "payload/";
        try (ZipOutputStream output = new ZipOutputStream(new FileOutputStream(file))) {
            addEntry(output, prefix + "base.apk", "base");
            addEntry(output, prefix + "splits/split_001_feature.apk", "feature");
            addEntry(output, prefix + "splits/ignored.txt", "ignored");
        }
        return file;
    }

    private void addEntry(ZipOutputStream output, String name, String value) throws Exception {
        output.putNextEntry(new ZipEntry(name));
        output.write(value.getBytes(StandardCharsets.UTF_8));
        output.closeEntry();
    }
}
