package com.qodercn.multispace;

import android.content.Context;
import android.security.KeyPairGeneratorSpec;

import com.android.apksig.ApkSigner;

import java.io.File;
import java.math.BigInteger;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.concurrent.TimeUnit;

final class CloneSigner {
    private static final String ALIAS = "multispace_clone";
    private static final String KEYSTORE = "AndroidKeyStore";

    private CloneSigner() { }

    static void sign(Context context, File unsigned, File signed, int minSdkVersion) throws Exception {
        synchronized (CloneSigner.class) {
            KeyStore keyStore = KeyStore.getInstance(KEYSTORE);
            keyStore.load(null);
            if (!keyStore.containsAlias(ALIAS)) {
                createSigningKey(context);
            }
            KeyStore.PrivateKeyEntry entry = (KeyStore.PrivateKeyEntry) keyStore.getEntry(ALIAS, null);
            if (entry == null || entry.getPrivateKey() == null || entry.getCertificate() == null) {
                throw new Exception("分身签名密钥不可用，请清除管理器数据后重新创建分身");
            }
            PrivateKey privateKey = entry.getPrivateKey();
            X509Certificate certificate = (X509Certificate) entry.getCertificate();
            sign(unsigned, signed, privateKey, Collections.singletonList(certificate), minSdkVersion);
        }
    }

    private static void createSigningKey(Context context) throws Exception {
        Date start = new Date(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1));
        Date end = new Date(System.currentTimeMillis() + TimeUnit.DAYS.toMillis(36500));
        KeyPairGeneratorSpec specification = new KeyPairGeneratorSpec.Builder(context)
                .setAlias(ALIAS)
                .setKeyType(android.security.keystore.KeyProperties.KEY_ALGORITHM_RSA)
                .setKeySize(2048)
                .setSubject(new javax.security.auth.x500.X500Principal("CN=MultiSpace Clone"))
                .setSerialNumber(BigInteger.ONE)
                .setStartDate(start)
                .setEndDate(end)
                .build();
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA", KEYSTORE);
        generator.initialize(specification);
        generator.generateKeyPair();
    }

    static void sign(File unsigned, File signed, PrivateKey privateKey,
                     List<X509Certificate> certificates, int minSdkVersion) throws Exception {
        if (signed.exists() && !signed.delete()) throw new Exception("无法覆盖旧签名文件");
        ApkSigner.SignerConfig signerConfig = new ApkSigner.SignerConfig.Builder(
                "MultiSpace Clone", privateKey, certificates).build();
        ApkSigner signer = new ApkSigner.Builder(Collections.singletonList(signerConfig))
                .setInputApk(unsigned)
                .setOutputApk(signed)
                .setMinSdkVersion(Math.max(26, minSdkVersion))
                .setV1SigningEnabled(true)
                .setV2SigningEnabled(true)
                .setV3SigningEnabled(true)
                .setV4SigningEnabled(false)
                .setAlignmentPreserved(true)
                .build();
        signer.sign();
        if (!signed.isFile() || signed.length() == 0) throw new Exception("APK 签名失败");
    }
}
