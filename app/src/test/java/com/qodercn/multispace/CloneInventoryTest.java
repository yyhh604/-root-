package com.qodercn.multispace;

import static org.junit.Assert.*;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class CloneInventoryTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    @Test
    public void discoversShellByReadingApkManifestDirectly() throws Exception {
        String source = "com.example.messenger";
        String clone = ClonePackageName.create(source, 7);
        byte[] manifest = BinaryXml.patch(BinaryXmlTest.manifest(), source, clone,
                "App · 分身 7", "2|" + source + "|7");
        File apk = writeApk(manifest);

        CloneInventory.Discovered item = CloneInventory.discoverApk(apk);

        assertNotNull(item);
        assertEquals(source, item.sourcePackage);
        assertEquals(clone, item.clonePackage);
        assertEquals(7, item.id);
        assertEquals("App · 分身 7", item.label);
        assertEquals(CloneRegistry.MODE_SHELL, item.mode);
    }

    @Test
    public void ignoresApkWithoutCloneMarker() throws Exception {
        assertNull(CloneInventory.discoverApk(writeApk(BinaryXmlTest.manifest())));
    }

    @Test
    public void parsesRootPackagePathsAndIgnoresNoise() {
        java.util.List<File> paths = CloneInventory.parsePackagePaths(
                "package:/data/app/~~token/com.example.clone/base.apk=com.example.clone\n"
                        + "package:/system/app/SystemUI/SystemUI.apk=com.android.systemui\n"
                        + "warning: skipped\n");
        assertEquals(2, paths.size());
        assertEquals("/data/app/~~token/com.example.clone/base.apk",
                paths.get(0).getPath().replace('\\', '/'));
        assertEquals("/system/app/SystemUI/SystemUI.apk",
                paths.get(1).getPath().replace('\\', '/'));
    }

    private File writeApk(byte[] manifest) throws Exception {
        File apk = new File(temporary.getRoot(), "installed.apk");
        try (ZipOutputStream output = new ZipOutputStream(new FileOutputStream(apk))) {
            output.putNextEntry(new ZipEntry("AndroidManifest.xml"));
            output.write(manifest);
            output.closeEntry();
        }
        return apk;
    }
}
