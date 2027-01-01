package com.android.aluaide.project;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Performance-first APK layout: image/audio/video/font assets are stored uncompressed
 * and aligned to 4096-byte boundaries (controlled per project by
 * {@link BuildConfig#apkPerformance}).
 */
public final class ApkPerformanceOptimizer {

    public static final String PREF_KEY = "apk_performance_optimize";

    private static final Set<String> MEDIA_EXTENSIONS = new HashSet<>(Arrays.asList(
            "png", "jpg", "jpeg", "webp", "gif", "bmp", "ico", "tif", "tiff",
            "avif", "heic", "heif", "svg",
            "mp3", "ogg", "oga", "opus", "wav", "m4a", "aac", "flac", "amr",
            "mid", "midi", "wma", "ape",
            "mp4", "m4v", "webm", "mkv", "mov", "3gp", "avi", "flv",
            "ttf", "otf", "woff", "woff2"
    ));

    private ApkPerformanceOptimizer() {
    }

    /** True only for entries with one of the media/font extensions above. */
    static boolean isOptimizableName(String name) {
        if (name == null || name.isEmpty() || name.endsWith("/")
                || name.startsWith("META-INF/")) {
            return false;
        }
        int slash = name.lastIndexOf('/');
        int dot = name.lastIndexOf('.');
        if (dot <= slash + 1 || dot == name.length() - 1) {
            return false;
        }
        String extension = name.substring(dot + 1).toLowerCase(Locale.ROOT);
        return MEDIA_EXTENSIONS.contains(extension);
    }
}
