package com.android.aluaide.project;

import com.android.apksig.ApkSigner;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Aligns the packaged APK for targetSdk 34+ and signs it with either the IDE default key
 * or the project-local JKS/PKCS12 configured in {@code .signing/}, honouring the selected
 * V1/V2/V3 scheme combination.
 */
public final class ProjectSigner {

    public interface Logger {
        void log(String message);
    }

    private ProjectSigner() {
    }

    public static void sign(File input, File output, File projectDir, boolean performance,
                            Logger logger) throws Exception {
        File aligned = new File(input.getParentFile(), input.getName() + ".aligned");
        //noinspection ResultOfMethodCallIgnored
        aligned.delete();
        try {
            ApkAligner.alignForTarget34(input, aligned, performance);
            logger.log("APK 已对齐：resources.arsc STORED + 4 字节对齐"
                    + (performance ? "；媒体资源 STORED + 4K 对齐" : ""));

            ProjectSigningConfig.Data signing = ProjectSigningConfig.load(projectDir);
            ProjectSigningConfig.Scheme scheme = signing.schemeEnum();
            boolean v1 = scheme.v1;
            boolean v2 = scheme.v2;
            boolean v3 = scheme.v3;
            // The template targets SDK 34: Android 11+ rejects APKs that only carry a
            // v1 (JAR) signature with INSTALL_PARSE_FAILED_NO_CERTIFICATES. Never emit
            // such a file even if the user picked "V1" in the signing page.
            if (!v2 && !v3) {
                v2 = true;
                logger.log("签名方案 " + scheme.label
                        + " 在 Android 11+ 无法安装（targetSdk 34 要求 V2/V3），已自动启用 V2");
            }
            boolean useJks = signing.isJks();
            PrivateKey privateKey;
            List<X509Certificate> certificates = new ArrayList<>();
            if (useJks) {
                ProjectSigningConfig.readKeystore(projectDir);
                ProjectSigningKeyLoader.LoadedKey loaded = ProjectSigningKeyLoader.load(
                        ProjectSigningConfig.readKeystore(projectDir),
                        signing.storePassword, signing.keyAlias, signing.keyPassword);
                privateKey = loaded.privateKey;
                certificates.addAll(loaded.certificates);
                logger.log("签名密钥：项目 JKS（alias=" + signing.keyAlias + "，"
                        + certificates.size() + " 张证书）");
            } else {
                privateKey = loadDefaultKey();
                certificates.add(loadDefaultCertificate());
                logger.log("签名密钥：IDE 默认签名");
            }

            ApkSigner.SignerConfig.Builder signerBuilder =
                    new ApkSigner.SignerConfig.Builder("CERT", privateKey, certificates);
            List<ApkSigner.SignerConfig> signerConfigs =
                    Collections.singletonList(signerBuilder.build());
            new ApkSigner.Builder(signerConfigs)
                    .setInputApk(aligned)
                    .setOutputApk(output)
                    .setMinSdkVersion(23)
                    .setV1SigningEnabled(v1)
                    .setV2SigningEnabled(v2)
                    .setV3SigningEnabled(v3)
                    .setV4SigningEnabled(false)
                    .setCreatedBy("1.0 (Android SignApk)")
                    .build()
                    .sign();
            logger.log("签名方案：" + scheme.label + "（V1=" + (v1 ? "开" : "关")
                    + " V2=" + (v2 ? "开" : "关")
                    + " V3=" + (v3 ? "开" : "关") + "）");

            ApkSelfCheck.verify(output, logger);
        } catch (Throwable error) {
            // Never leave a half-written or unverified APK where the caller expects the
            // finished package: the installer would only report it as corrupted.
            //noinspection ResultOfMethodCallIgnored
            output.delete();
            if (error instanceof Exception) {
                throw (Exception) error;
            }
            throw new IllegalStateException(error);
        } finally {
            //noinspection ResultOfMethodCallIgnored
            aligned.delete();
        }
    }

    private static PrivateKey loadDefaultKey() throws Exception {
        try (InputStream in = com.android.aluaide.project.i.e.a.a()) {
            byte[] bytes = readAll(in);
            return KeyFactory.getInstance("RSA")
                    .generatePrivate(new PKCS8EncodedKeySpec(bytes));
        }
    }

    private static X509Certificate loadDefaultCertificate() throws Exception {
        try (InputStream in = com.android.aluaide.project.i.e.c.a()) {
            return (X509Certificate) CertificateFactory.getInstance("X.509")
                    .generateCertificate(in);
        }
    }

    private static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int read;
        while ((read = in.read(buffer)) != -1) {
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }
}
