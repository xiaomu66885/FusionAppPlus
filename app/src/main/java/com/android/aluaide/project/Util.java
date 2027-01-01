package com.android.aluaide.project;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/** Small IO helpers shared by the packaging pipeline. No third-party dependencies. */
public final class Util {

    private Util() {
    }

    static byte[] readAll(File file) throws IOException {
        try (FileInputStream in = new FileInputStream(file);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[16384];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        }
    }

    public static byte[] readAll(InputStream in) throws IOException {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[16384];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        } finally {
            in.close();
        }
    }

    public static String readText(File file) throws IOException {
        return new String(readAll(file), StandardCharsets.UTF_8);
    }

    static void writeAtomic(File file, byte[] bytes) throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs() && !parent.isDirectory()) {
            throw new IOException("无法创建目录: " + parent);
        }
        File temp = new File(parent, file.getName() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(temp)) {
            out.write(bytes);
            out.flush();
        }
        if (file.exists() && !file.delete()) {
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
            throw new IOException("无法替换文件: " + file);
        }
        if (!temp.renameTo(file)) {
            try (FileOutputStream out = new FileOutputStream(file)) {
                out.write(bytes);
                out.flush();
            }
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
        }
    }

    public static void writeText(File file, String text) throws IOException {
        writeAtomic(file, text.getBytes(StandardCharsets.UTF_8));
    }

    public static void deleteRecursive(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursive(child);
                }
            }
        }
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }

    /** Copy a directory tree, skipping entries whose simple name matches one of excludes. */
    static void copyDir(File src, File dst, String... excludes) throws IOException {
        if (src == null || !src.isDirectory()) {
            return;
        }
        if (!dst.exists() && !dst.mkdirs() && !dst.isDirectory()) {
            throw new IOException("无法创建目录: " + dst);
        }
        File[] children = src.listFiles();
        if (children == null) {
            return;
        }
        for (File child : children) {
            String name = child.getName();
            boolean skip = false;
            for (String exclude : excludes) {
                if (exclude.equals(name)) {
                    skip = true;
                    break;
                }
            }
            if (skip) {
                continue;
            }
            File target = new File(dst, name);
            if (child.isDirectory()) {
                copyDir(child, target, excludes);
            } else {
                copyFile(child, target);
            }
        }
    }

    static void copyFile(File src, File dst) throws IOException {
        File parent = dst.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs() && !parent.isDirectory()) {
            throw new IOException("无法创建目录: " + parent);
        }
        try (InputStream in = new FileInputStream(src);
             OutputStream out = new FileOutputStream(dst)) {
            byte[] buffer = new byte[65536];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
        }
    }

    static void unzip(File zipFile, File destDir) throws IOException {
        if (!destDir.exists() && !destDir.mkdirs() && !destDir.isDirectory()) {
            throw new IOException("无法创建目录: " + destDir);
        }
        String destPath = destDir.getCanonicalPath();
        try (ZipFile zip = new ZipFile(zipFile)) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName();
                if (name.contains("..")) {
                    throw new IOException("非法压缩条目: " + name);
                }
                File target = new File(destDir, name);
                String targetPath = target.getCanonicalPath();
                if (!targetPath.equals(destPath) && !targetPath.startsWith(destPath + File.separator)) {
                    throw new IOException("非法压缩条目: " + name);
                }
                if (entry.isDirectory()) {
                    //noinspection ResultOfMethodCallIgnored
                    target.mkdirs();
                } else {
                    File parent = target.getParentFile();
                    if (parent != null && !parent.isDirectory()) {
                        //noinspection ResultOfMethodCallIgnored
                        parent.mkdirs();
                    }
                    try (InputStream in = zip.getInputStream(entry);
                         OutputStream out = new FileOutputStream(target)) {
                        byte[] buffer = new byte[65536];
                        int read;
                        while ((read = in.read(buffer)) != -1) {
                            out.write(buffer, 0, read);
                        }
                    }
                }
            }
        }
    }

    /** Zip every file below rootDir. META-INF entries are skipped (the signer writes them). */
    static void zipDir(File rootDir, File outputZip) throws IOException {
        File parent = outputZip.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs() && !parent.isDirectory()) {
            throw new IOException("无法创建输出目录: " + parent);
        }
        String rootPath = rootDir.getCanonicalPath();
        List<File> files = new ArrayList<>();
        collectFiles(rootDir, files);
        try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(outputZip))) {
            byte[] buffer = new byte[65536];
            for (File file : files) {
                String rel = file.getCanonicalPath().substring(rootPath.length() + 1)
                        .replace(File.separatorChar, '/');
                if (rel.startsWith("META-INF/")) {
                    continue;
                }
                ZipEntry entry = new ZipEntry(rel);
                entry.setTime(file.lastModified());
                out.putNextEntry(entry);
                try (InputStream in = new FileInputStream(file)) {
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        out.write(buffer, 0, read);
                    }
                }
                out.closeEntry();
            }
        }
    }

    private static void collectFiles(File dir, List<File> out) {
        File[] children = dir.listFiles();
        if (children == null) {
            return;
        }
        java.util.Arrays.sort(children, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        for (File child : children) {
            if (child.isDirectory()) {
                collectFiles(child, out);
            } else if (child.isFile()) {
                out.add(child);
            }
        }
    }

    static long dirSize(File dir) {
        if (dir == null || !dir.exists()) {
            return 0L;
        }
        if (dir.isFile()) {
            return dir.length();
        }
        long total = 0L;
        File[] children = dir.listFiles();
        if (children != null) {
            for (File child : children) {
                total += dirSize(child);
            }
        }
        return total;
    }

    public static String humanSize(long bytes) {
        if (bytes < 1024L) {
            return bytes + " B";
        }
        if (bytes < 1024L * 1024L) {
            return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        }
        return String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0));
    }

    static String hex(byte[] data, int length) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < length && i < data.length; i++) {
            sb.append(String.format(Locale.US, "%02x", data[i] & 0xFF));
        }
        return sb.toString();
    }

    static long crcOf(byte[] data) {
        CRC32 crc = new CRC32();
        crc.update(data);
        return crc.getValue();
    }

    static String projectRoot(Context context) {
        File dir = context.getExternalFilesDir("projects");
        return dir == null ? new File(context.getFilesDir(), "projects").getAbsolutePath()
                : dir.getAbsolutePath();
    }

    static File projectsDir(Context context) {
        File dir = context.getExternalFilesDir("projects");
        if (dir == null) {
            dir = new File(context.getFilesDir(), "projects");
        }
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        return dir;
    }
}
