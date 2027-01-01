package com.android.aluaide.project;

import com.reandroid.apk.ApkModule;
import com.reandroid.apk.xmlencoder.XMLEncodeSource;
import com.reandroid.arsc.chunk.PackageBlock;
import com.reandroid.arsc.chunk.TableBlock;
import com.reandroid.xml.source.XMLFileParserSource;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Compiles the project's editable AndroidManifest.xml text into the binary AXML that
 * is written into the packaged APK.
 *
 * <p>Uses ARSCLib (the same encoder as the reference FusionApp implementation). The
 * previous in-house AXML kit resolved {@code android:*} attribute names through a
 * hard-coded table that missed several framework attributes ({@code theme},
 * {@code value}, {@code resource}, {@code scheme}, ...), so those attributes were
 * emitted with application resource IDs or without any ID. The platform package parser
 * matches manifest attributes strictly by resource ID, so a manifest compiled that way
 * is rejected or misread by the system installer.</p>
 *
 * <p>ARSCLib resolves {@code android:*} attributes through the bundled framework
 * table ({@code frameworks/android/android-35.apk}, shipped at the root of this APK
 * so it is reachable through {@code Class.getResourceAsStream}) and project
 * references such as {@code @style/...} through the template's resources.arsc.</p>
 */
final class Axml {

    /** Template runs on targetSdk 34; framework 35 is the newest table ARSCLib ships. */
    private static final int FRAMEWORK_VERSION = 35;
    private static final String MANIFEST_NAME = "AndroidManifest.xml";

    private Axml() {
    }

    static byte[] compile(String xmlText, byte[] resourcesArsc, File workDir) throws Exception {
        if (xmlText == null || xmlText.trim().isEmpty()) {
            throw new IllegalStateException("AndroidManifest.xml 内容为空");
        }
        if (resourcesArsc == null || resourcesArsc.length == 0) {
            throw new IllegalStateException("模板缺少 resources.arsc，无法编译 AndroidManifest.xml");
        }
        // ARSCLib's text XML encoder emits an invalid AXML chunk tree for comments,
        // so compile a comment-free copy; the project file keeps its comments.
        String commentFree = xmlText.replaceAll("(?s)<!--.*?-->", "");
        File source = tempFile(workDir);
        try {
            write(source, commentFree.getBytes(StandardCharsets.UTF_8));
            try (ApkModule module = new ApkModule()) {
                TableBlock table = new TableBlock();
                table.readBytes(new ByteArrayInputStream(resourcesArsc));
                module.setTableBlock(table);
                module.initializeAndroidFramework(table, Integer.valueOf(FRAMEWORK_VERSION));
                PackageBlock packageBlock = table.pickOne();
                if (packageBlock == null) {
                    throw new IllegalStateException("模板 resources.arsc 中没有包数据");
                }
                XMLEncodeSource encoder = new XMLEncodeSource(packageBlock,
                        new XMLFileParserSource(MANIFEST_NAME, source));
                byte[] binary = encoder.getBytes();
                if (binary == null || binary.length == 0) {
                    throw new IllegalStateException("AndroidManifest.xml 编译结果为空");
                }
                return binary;
            }
        } catch (IllegalStateException e) {
            throw e;
        } catch (Throwable t) {
            throw new IllegalStateException("AndroidManifest.xml 编译失败: " + messageOf(t), t);
        } finally {
            //noinspection ResultOfMethodCallIgnored
            source.delete();
        }
    }

    private static File tempFile(File workDir) throws IOException {
        if (workDir != null && (workDir.isDirectory()
                || (workDir.mkdirs() && workDir.isDirectory()))) {
            return File.createTempFile("fusion-manifest-", ".xml", workDir);
        }
        return File.createTempFile("fusion-manifest-", ".xml");
    }

    private static void write(File file, byte[] bytes) throws IOException {
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(bytes);
            out.flush();
        }
    }

    private static String messageOf(Throwable error) {
        String message = error.getMessage();
        if (message == null || message.trim().isEmpty()) {
            return error.getClass().getSimpleName();
        }
        return message;
    }
}
