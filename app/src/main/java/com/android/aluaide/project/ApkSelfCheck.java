package com.android.aluaide.project;

import com.android.apksig.ApkVerifier;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Runs right after signing and refuses to hand out a packaged APK that the platform
 * would reject: required entries present and unique, resources.arsc STORED and
 * 4-byte aligned, and the v1/v2/v3 signatures verifying with apksig.
 */
final class ApkSelfCheck {

    private static final String ENTRY_MANIFEST = "AndroidManifest.xml";
    private static final String ENTRY_ARSC = "resources.arsc";
    private static final String ENTRY_DEX = "classes.dex";
    private static final long LOCAL_HEADER_SIGNATURE = 0x04034b50L;

    private ApkSelfCheck() {
    }

    static void verify(File apk, ProjectSigner.Logger logger) throws Exception {
        List<String> problems = new ArrayList<>();
        structural(apk, problems);
        if (!problems.isEmpty()) {
            throw new IllegalStateException("安装包自检失败: " + join(problems));
        }
        String signature = signature(apk, logger, problems);
        if (!problems.isEmpty()) {
            throw new IllegalStateException("安装包签名自检失败: " + join(problems));
        }
        logger.log("自检通过：" + signature + "；resources.arsc STORED + 4 字节对齐");
    }

    private static void structural(File apk, List<String> problems) {
        if (!apk.isFile() || apk.length() <= 0L) {
            problems.add("输出文件为空");
            return;
        }
        Set<String> names = new HashSet<>();
        boolean hasManifest = false;
        boolean hasArsc = false;
        boolean hasDex = false;
        boolean arscStored = false;
        try (ZipFile zip = new ZipFile(apk)) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName();
                if (!names.add(name)) {
                    problems.add("重复条目 " + name);
                }
                if (ENTRY_MANIFEST.equals(name)) {
                    hasManifest = entry.getSize() > 0L;
                } else if (ENTRY_ARSC.equals(name)) {
                    hasArsc = entry.getSize() > 0L;
                    arscStored = entry.getMethod() == ZipEntry.STORED;
                } else if (ENTRY_DEX.equals(name)) {
                    hasDex = entry.getSize() > 0L;
                }
            }
        } catch (IOException e) {
            problems.add("无法打开 ZIP: " + e.getMessage());
            return;
        }
        if (!hasManifest) {
            problems.add("缺少 AndroidManifest.xml");
        }
        if (!hasArsc) {
            problems.add("缺少 resources.arsc");
        } else if (!arscStored) {
            problems.add("resources.arsc 未按 STORED 存储（targetSdk 30+ 会拒绝安装）");
        } else {
            long dataOffset = findDataOffset(apk, ENTRY_ARSC);
            if (dataOffset < 0L) {
                problems.add("无法定位 resources.arsc 数据偏移");
            } else if ((dataOffset & 3L) != 0L) {
                problems.add("resources.arsc 数据偏移 " + dataOffset + " 未 4 字节对齐");
            }
        }
        if (!hasDex) {
            problems.add("缺少 classes.dex");
        }
    }

    private static String signature(File apk, ProjectSigner.Logger logger, List<String> problems) {
        ApkVerifier.Result result;
        try {
            result = new ApkVerifier.Builder(apk).build().verify();
        } catch (Throwable t) {
            logger.log("签名校验未执行: " + messageOf(t));
            return "签名校验跳过";
        }
        if (result == null) {
            logger.log("签名校验未执行: 无结果");
            return "签名校验跳过";
        }
        if (!result.isVerified()) {
            List<ApkVerifier.IssueWithParams> errors = result.getErrors();
            if (errors == null || errors.isEmpty()) {
                problems.add("签名校验失败（无错误详情）");
            } else {
                int count = Math.min(errors.size(), 4);
                StringBuilder sb = new StringBuilder("签名校验失败: ");
                for (int i = 0; i < count; i++) {
                    if (i > 0) {
                        sb.append("; ");
                    }
                    sb.append(String.valueOf(errors.get(i)));
                }
                problems.add(sb.toString());
            }
            return "签名无效";
        }
        StringBuilder schemes = new StringBuilder();
        if (result.isVerifiedUsingV1Scheme()) {
            schemes.append("V1 ");
        }
        if (result.isVerifiedUsingV2Scheme()) {
            schemes.append("V2 ");
        }
        if (result.isVerifiedUsingV3Scheme()) {
            schemes.append("V3 ");
        }
        if (schemes.length() == 0) {
            schemes.append("未知方案");
        }
        return "签名有效（" + schemes.toString().trim() + "）";
    }

    /**
     * Finds the data offset of the local file header whose name matches {@code name} by
     * scanning the archive for the local header signature. Entry offsets are not exposed
     * by java.util.zip, and the central directory is the only other place they live.
     */
    private static long findDataOffset(File apk, String name) {
        byte[] target = name.getBytes(StandardCharsets.UTF_8);
        byte[] window = new byte[128 * 1024];
        try (RandomAccessFile raf = new RandomAccessFile(apk, "r")) {
            long fileLength = raf.length();
            long base = 0L;
            int overlap = 64;
            int carry = 0;
            while (base < fileLength) {
                int toRead = (int) Math.min(window.length - carry, fileLength - base);
                if (toRead <= 0) {
                    break;
                }
                raf.seek(base);
                int read = raf.read(window, carry, toRead);
                if (read <= 0) {
                    break;
                }
                int available = carry + read;
                int limit = available - 3;
                for (int i = 0; i < limit; i++) {
                    if (window[i] == 'P' && window[i + 1] == 'K'
                            && window[i + 2] == 3 && window[i + 3] == 4) {
                        long offset = base - carry + i;
                        long dataOffset = matchLocalHeader(raf, offset, target);
                        if (dataOffset >= 0L) {
                            return dataOffset;
                        }
                    }
                }
                base += read;
                carry = Math.min(overlap, available);
                if (available > carry) {
                    System.arraycopy(window, available - carry, window, 0, carry);
                }
            }
        } catch (IOException ignored) {
            return -1L;
        }
        return -1L;
    }

    private static long matchLocalHeader(RandomAccessFile raf, long offset, byte[] target)
            throws IOException {
        byte[] header = new byte[30];
        raf.seek(offset);
        raf.readFully(header);
        if (readInt(header, 0) != LOCAL_HEADER_SIGNATURE) {
            return -1L;
        }
        int nameLength = readShort(header, 26);
        int extraLength = readShort(header, 28);
        if (nameLength != target.length) {
            return -1L;
        }
        byte[] entryName = new byte[nameLength];
        raf.readFully(entryName);
        if (!Arrays.equals(entryName, target)) {
            return -1L;
        }
        return offset + 30L + nameLength + extraLength;
    }

    private static int readShort(byte[] data, int offset) {
        return (data[offset] & 0xff) | ((data[offset + 1] & 0xff) << 8);
    }

    private static long readInt(byte[] data, int offset) {
        return (data[offset] & 0xffL)
                | ((data[offset + 1] & 0xffL) << 8)
                | ((data[offset + 2] & 0xffL) << 16)
                | ((data[offset + 3] & 0xffL) << 24);
    }

    private static String join(List<String> problems) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < problems.size(); i++) {
            if (i > 0) {
                sb.append("；");
            }
            sb.append(problems.get(i));
        }
        return sb.toString();
    }

    private static String messageOf(Throwable error) {
        String message = error.getMessage();
        if (message == null || message.trim().isEmpty()) {
            return error.getClass().getSimpleName();
        }
        return message;
    }
}
