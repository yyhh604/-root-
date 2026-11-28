package com.qodercn.multispace;

import static org.junit.Assert.*;

import com.android.apksig.ApkVerifier;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.util.Collections;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class CloneSignerTest {
    private static final char[] PASSWORD = "multispace-clone-2026".toCharArray();

    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    @Test
    public void signsAndVerifiesRebuiltApk() throws Exception {
        String source = "com.example.messenger";
        String clone = ClonePackageName.create(source, 5);
        File input = new File(temporary.getRoot(), "unsigned.apk");
        byte[] patchedManifest = BinaryXml.patch(BinaryXmlTest.manifest(), source, clone,
                "Messenger · 分身 5", "1|" + source + "|5");
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(input))) {
            add(zip, "AndroidManifest.xml", patchedManifest);
            add(zip, "classes.dex", new byte[] { 1, 2, 3, 4 });
            ZipEntry nativeLibrary = new ZipEntry("lib/x86_64/libsample.so");
            nativeLibrary.setMethod(ZipEntry.STORED);
            nativeLibrary.setSize(300);
            nativeLibrary.setCompressedSize(300);
            java.util.zip.CRC32 crc = new java.util.zip.CRC32();
            crc.update(new byte[300]);
            nativeLibrary.setCrc(crc.getValue());
            zip.putNextEntry(nativeLibrary);
            zip.write(new byte[300]);
            zip.closeEntry();
        }
        File aligned = new File(temporary.getRoot(), "aligned.apk");
        ApkRepacker.repack(input, aligned, patchedManifest);
        File output = new File(temporary.getRoot(), "signed.apk");
        KeyStore store = KeyStore.getInstance("PKCS12");
        try (InputStream in = getClass().getResourceAsStream("/clone_signing.p12")) {
            assertNotNull(in);
            store.load(in, PASSWORD);
        }
        PrivateKey key = (PrivateKey) store.getKey("multispace_clone", PASSWORD);
        X509Certificate certificate = (X509Certificate) store.getCertificate("multispace_clone");
        CloneSigner.sign(aligned, output, key, Collections.singletonList(certificate), 26);
        ApkVerifier.Result result = new ApkVerifier.Builder(output)
                .setMinCheckedPlatformVersion(26)
                .setMaxCheckedPlatformVersion(35)
                .build()
                .verify();
        StringBuilder diagnostics = new StringBuilder("verified=" + result.isVerified());
        for (ApkVerifier.Result.V1SchemeSignerInfo signer : result.getV1SchemeSigners()) {
            diagnostics.append(" v1Errors=").append(signer.getErrors());
        }
        for (ApkVerifier.Result.V2SchemeSignerInfo signer : result.getV2SchemeSigners()) {
            diagnostics.append(" v2Errors=").append(signer.getErrors());
        }
        for (ApkVerifier.Result.V3SchemeSignerInfo signer : result.getV3SchemeSigners()) {
            diagnostics.append(" v3Errors=").append(signer.getErrors());
        }
        diagnostics.append(" warnings=").append(result.getWarnings());
        assertTrue(diagnostics.toString(), result.isVerified());
        assertTrue(ApkRepackerTest.isNativeDataAligned(output));
    }

    private static void add(ZipOutputStream zip, String name, byte[] bytes) throws Exception {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(bytes);
        zip.closeEntry();
    }
}
