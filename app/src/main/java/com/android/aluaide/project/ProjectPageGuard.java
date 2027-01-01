package com.android.aluaide.project;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Injects a package-name guard into each page's main.lua inside the temporary packaging
 * copy only; the source project is never modified.
 */
public final class ProjectPageGuard {

    private static final String MARKER = "-- FusionApp package guard";
    private static final byte[] MARKER_BYTES = MARKER.getBytes(StandardCharsets.UTF_8);

    private ProjectPageGuard() {
    }

    /** @return number of page Lua files that received the guard. */
    public static int injectPages(File assetsDir, String packageName) {
        if (assetsDir == null || packageName == null || packageName.isEmpty()) {
            return 0;
        }
        try {
            File root = assetsDir.getCanonicalFile();
            if (!root.isDirectory()) {
                return 0;
            }
            int count = 0;
            File pages = new File(root, "pages");
            if (pages.isDirectory() && isInside(root, pages)) {
                File[] pageDirs = pages.listFiles();
                if (pageDirs != null) {
                    for (File pageDir : pageDirs) {
                        if (!pageDir.isDirectory() || !isInside(root, pageDir)) {
                            continue;
                        }
                        File mainLua = new File(pageDir, "main.lua");
                        if (mainLua.isFile() && isInside(root, mainLua)) {
                            count += injectFile(mainLua, packageName);
                        }
                    }
                }
            }
            return count;
        } catch (Throwable error) {
            return 0;
        }
    }

    private static int injectFile(File file, String packageName) {
        try {
            byte[] data = Util.readAll(file);
            int markerOffset = hasBom(data) ? 3 : 0;
            if (startsWith(data, markerOffset, MARKER_BYTES)) {
                return 0;
            }
            String guard = MARKER + "\n"
                    + "pcall(function()\n"
                    + "  if activity.getPackageName() ~= \""
                    + escapeLua(packageName) + "\" then\n"
                    + "    activity.finish()\n"
                    + "    os.exit()\n"
                    + "    return\n"
                    + "  end\n"
                    + "end)\n";
            byte[] guardBytes = guard.getBytes(StandardCharsets.UTF_8);
            ByteArrayOutputStream output = new ByteArrayOutputStream(data.length + guardBytes.length);
            if (hasBom(data)) {
                output.write(data, 0, 3);
            }
            output.write(guardBytes);
            output.write(data, markerOffset, data.length - markerOffset);
            try (FileOutputStream out = new FileOutputStream(file)) {
                out.write(output.toByteArray());
            }
            return 1;
        } catch (Throwable error) {
            return 0;
        }
    }

    private static boolean isInside(File root, File file) throws Exception {
        String rootPath = root.getCanonicalPath();
        String filePath = file.getCanonicalPath();
        return filePath.equals(rootPath) || filePath.startsWith(rootPath + File.separator);
    }

    private static boolean hasBom(byte[] data) {
        return data.length >= 3 && (data[0] & 0xFF) == 0xEF
                && (data[1] & 0xFF) == 0xBB && (data[2] & 0xFF) == 0xBF;
    }

    private static boolean startsWith(byte[] data, int offset, byte[] prefix) {
        if (data.length - offset < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if (data[offset + i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    private static String escapeLua(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\r", "\\r").replace("\n", "\\n");
    }
}
