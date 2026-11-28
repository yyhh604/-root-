package com.qodercn.multispace;

import static org.junit.Assert.*;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

public class ShellPayloadTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    @Test
    public void mapsBaseAndSplitsInSourceOrder() throws Exception {
        File base = apk("base.apk");
        File first = apk("config.arm64_v8a.apk");
        File second = apk("feature 模块.apk");
        Map<String, File> assets = CloneEngine.shellPayloadAssets(Arrays.asList(base, first, second));

        assertEquals(3, assets.size());
        assertSame(base, assets.get("assets/payload/base.apk"));
        assertSame(first, assets.get("assets/payload/splits/split_001_config.arm64_v8a.apk"));
        assertSame(second, assets.get("assets/payload/splits/split_002_feature___.apk"));
        assertEquals(Arrays.asList("assets/payload/base.apk",
                "assets/payload/splits/split_001_config.arm64_v8a.apk",
                "assets/payload/splits/split_002_feature___.apk"),
                new ArrayList<>(assets.keySet()));
    }

    @Test
    public void rejectsMissingPayload() {
        try {
            CloneEngine.shellPayloadAssets(new ArrayList<>());
            fail("Expected empty payload to be rejected");
        } catch (Exception expected) {
            assertTrue(expected.getMessage().contains("没有可内嵌"));
        }
    }

    private File apk(String name) throws Exception {
        File file = new File(temporary.getRoot(), name);
        Files.write(file.toPath(), new byte[] { 1, 2, 3 });
        return file;
    }
}
