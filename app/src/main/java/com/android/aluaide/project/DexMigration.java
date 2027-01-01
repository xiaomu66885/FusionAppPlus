package com.android.aluaide.project;

import com.android.dex.Dex;
import com.android.dx.command.dexer.DxContext;
import com.android.dx.merge.CollisionPolicy;
import com.android.dx.merge.DexMerger;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Packaging-time DEX migration. Top-level {@code *.dex} files of the packaged
 * {@code assets/libs} directory are merged with AOSP dx's {@link DexMerger} into the next
 * free {@code classesN.dex} at the APK root. If merging fails, each dex is moved
 * separately as a fallback. The template's own classes.dex is never touched.
 */
public final class DexMigration {

    private static final Pattern ROOT_DEX = Pattern.compile("^classes(\\d*)\\.dex$");

    private DexMigration() {
    }

    /**
     * @return a human-readable summary (or null when nothing was migrated)
     */
    public static String migrate(File buildRoot, File assetsDir) {
        if (buildRoot == null || assetsDir == null) {
            return null;
        }
        try {
            File libs = new File(assetsDir, "libs");
            if (!libs.isDirectory()) {
                return null;
            }
            File[] children = libs.listFiles();
            if (children == null) {
                return null;
            }
            List<File> dexFiles = new ArrayList<>();
            for (File child : children) {
                if (child.isFile() && child.getName().toLowerCase(Locale.ROOT).endsWith(".dex")) {
                    dexFiles.add(child);
                }
            }
            if (dexFiles.isEmpty()) {
                return null;
            }
            Collections.sort(dexFiles, new Comparator<File>() {
                @Override
                public int compare(File left, File right) {
                    int a = dexIndex(left.getName());
                    int b = dexIndex(right.getName());
                    if (a != b) {
                        return a < b ? -1 : 1;
                    }
                    return left.getName().compareToIgnoreCase(right.getName());
                }
            });
            int next = nextDexIndex(buildRoot);
            StringBuilder summary = new StringBuilder();
            boolean merged = false;
            if (dexFiles.size() > 1) {
                merged = tryMergeDexFiles(buildRoot, dexFiles, next);
            }
            if (merged) {
                summary.append("合并 ").append(dexFiles.size())
                        .append(" 个项目 DEX 到 classes").append(next).append(".dex");
            } else {
                int migrated = 0;
                for (File dex : dexFiles) {
                    File target = new File(buildRoot, "classes" + next + ".dex");
                    if (!moveFile(dex, target)) {
                        continue;
                    }
                    migrated++;
                    summary.append("迁移 ").append(dex.getName())
                            .append(" -> ").append(target.getName()).append("; ");
                    next++;
                }
                if (migrated == 0) {
                    return null;
                }
                summary.append("共 ").append(migrated).append(" 个 DEX");
            }
            File[] remaining = libs.listFiles();
            if (remaining != null && remaining.length == 0) {
                //noinspection ResultOfMethodCallIgnored
                libs.delete();
            }
            return summary.toString();
        } catch (Throwable t) {
            return "DEX 迁移失败: " + t;
        }
    }

    private static int dexIndex(String name) {
        Matcher matcher = ROOT_DEX.matcher(name);
        if (matcher.matches()) {
            String digits = matcher.group(1);
            if (digits == null || digits.isEmpty()) {
                return 1;
            }
            try {
                return Integer.parseInt(digits);
            } catch (NumberFormatException ignored) {
                // fall through
            }
        }
        return Integer.MAX_VALUE;
    }

    private static boolean tryMergeDexFiles(File root, List<File> dexFiles, int next) {
        File target = new File(root, "classes" + next + ".dex");
        File temp = new File(root, "classes" + next + ".dex.merge-tmp");
        boolean wroteTarget = false;
        try {
            Dex[] inputs = new Dex[dexFiles.size()];
            for (int i = 0; i < dexFiles.size(); i++) {
                inputs[i] = new Dex(dexFiles.get(i));
            }
            DexMerger merger = new DexMerger(inputs, CollisionPolicy.FAIL, new DxContext());
            Dex merged = merger.merge();
            if (merged == null) {
                throw new IOException("DexMerger returned null");
            }
            if (temp.exists()) {
                //noinspection ResultOfMethodCallIgnored
                temp.delete();
            }
            try (FileOutputStream output = new FileOutputStream(temp)) {
                output.write(merged.getBytes());
            }
            if (target.exists()) {
                //noinspection ResultOfMethodCallIgnored
                target.delete();
            }
            if (!temp.renameTo(target)) {
                Util.copyFile(temp, target);
                //noinspection ResultOfMethodCallIgnored
                temp.delete();
            }
            wroteTarget = true;
            for (File dex : dexFiles) {
                //noinspection ResultOfMethodCallIgnored
                dex.delete();
            }
            return true;
        } catch (Throwable error) {
            if (temp.exists()) {
                //noinspection ResultOfMethodCallIgnored
                temp.delete();
            }
            if (wroteTarget && target.exists()) {
                //noinspection ResultOfMethodCallIgnored
                target.delete();
            }
            return false;
        }
    }

    private static int nextDexIndex(File root) {
        int max = 1;
        File[] files = root.listFiles();
        if (files != null) {
            for (File file : files) {
                if (!file.isFile()) {
                    continue;
                }
                Matcher matcher = ROOT_DEX.matcher(file.getName());
                if (!matcher.matches()) {
                    continue;
                }
                String digits = matcher.group(1);
                if (digits == null || digits.isEmpty()) {
                    max = Math.max(max, 1);
                    continue;
                }
                try {
                    max = Math.max(max, Integer.parseInt(digits));
                } catch (NumberFormatException ignored) {
                    // ignore
                }
            }
        }
        return max + 1;
    }

    private static boolean moveFile(File src, File dst) {
        if (src.renameTo(dst)) {
            return true;
        }
        try {
            Util.copyFile(src, dst);
            //noinspection ResultOfMethodCallIgnored
            src.delete();
            return true;
        } catch (IOException e) {
            //noinspection ResultOfMethodCallIgnored
            dst.delete();
            return false;
        }
    }
}
