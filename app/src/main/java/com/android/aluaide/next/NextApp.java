package com.android.aluaide.next;

import androidx.appcompat.app.AppCompatDelegate;

/** 新应用入口 Application：初始化 Lua 运行框架，并交由 CrashRecorder 兜底。 */
public class NextApp extends com.androlua.LuaApplication {

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(base);
        CrashRecorder.init(base);
        CrashRecorder.mark("Application.attachBaseContext done");
    }

    @Override
    public void onCreate() {
        // 尽量早注册：后续任何初始化异常都不应影响运行页主题钩子。
        try {
            registerActivityLifecycleCallbacks(new RunPaletteHooks());
        } catch (Throwable ignored) {
        }
        CrashRecorder.mark("Application.onCreate begin");
        try {
            super.onCreate();
            CrashRecorder.mark("LuaApplication.onCreate done");
        } catch (Throwable t) {
            CrashRecorder.report(this, t);
            return;
        }
        try {
            extractBuiltinLuaModules();
            CrashRecorder.mark("builtin lua modules ready");
        } catch (Throwable t) {
            CrashRecorder.report(this, t);
        }
        // 后台预热首页用到的 Compose 图标（首次构建 ImageVector 较耗时，提前在子线程完成）
        try {
            PerfWarmup.start();
        } catch (Throwable ignored) {
        }
        // 内置扩展模块（assets/modules.zip）与打包用核心模板 APK（assets/app.apk）在后台释放到外部私有目录
        try {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        extractBundledTemplates(NextApp.this);
                    } catch (Throwable ignored) {
                    }
                    try {
                        extractBundledModules(NextApp.this);
                    } catch (Throwable ignored) {
                    }
                    try {
                        ensureCoreApk(NextApp.this);
                    } catch (Throwable ignored) {
                        // 打包时会再次尝试
                    }
                }
            }, "bundled-assets-prepare").start();
        } catch (Throwable ignored) {
        }
        try {
            boolean night = Kernel.INSTANCE.isNight(this);
            AppCompatDelegate.setDefaultNightMode(night
                    ? AppCompatDelegate.MODE_NIGHT_YES
                    : AppCompatDelegate.MODE_NIGHT_NO);
            CrashRecorder.mark("night mode set");
        } catch (Throwable t) {
            CrashRecorder.report(this, t);
            return;
        }
    }

    /**
     * 编辑器里“运行项目”打开的是 Lua 运行页（com.android.aluaide.core.FusionActivity）。
     * 只为该页面挂载当前项目的运行时调色板，作用域限定在该 Activity 的窗口中，
     * 编辑器自身界面、全局夜间模式都不受影响；打包后的应用则在 FusionApplication 里全局加载。
     */
    private static final class RunPaletteHooks
            implements android.app.Application.ActivityLifecycleCallbacks {
        private static final String RUN_ACTIVITY = "com.android.aluaide.core.FusionActivity";

        @Override
        public void onActivityCreated(android.app.Activity activity, android.os.Bundle savedInstanceState) {
            RunHooks.onActivityCreated(activity);
        }

        @Override
        public void onActivityDestroyed(android.app.Activity activity) {
            try {
                com.android.aluaide.next.FusionPalette.detach(activity);
            } catch (Throwable ignored) {
            }
        }

        @Override public void onActivityStarted(android.app.Activity activity) {}
        @Override public void onActivityResumed(android.app.Activity activity) {
            RunHooks.onActivityResumed(activity);
        }
        @Override public void onActivityPaused(android.app.Activity activity) {}
        @Override public void onActivityStopped(android.app.Activity activity) {}
        @Override public void onActivitySaveInstanceState(android.app.Activity activity, android.os.Bundle outState) {}
    }

    /**
     * 原版把 22 个内置 Lua 模块（import/loadlayout/json/http/socket 等）放在 APK 根目录 lua/ 下，
     * 但当前内核的 package.path 只搜索 app_fusion / modules / app_lua 等文件目录，
     * 需要启动时从 APK 中把它们释放到 app_fusion（getDir("fusion")），
     * 否则项目的 main.lua 第一行 require "import" 会报 module 'import' not found。
     */
    private void extractBuiltinLuaModules() throws java.io.IOException {
        java.io.File targetRoot = getDir("fusion", 0);
        // 仅在安装包变化（升级 / 重装）后释放一次内置 Lua 模块，避免每次冷启动都重复解压
        String stamp = "v2";
        try {
            android.content.pm.PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            java.io.File apkFile = new java.io.File(getPackageCodePath());
            stamp = "v2:" + pi.versionCode + ":" + pi.lastUpdateTime + ":" + apkFile.length();
        } catch (Throwable ignored) {
        }
        java.io.File stampFile = new java.io.File(targetRoot, ".builtin_lua_stamp");
        try {
            if (stampFile.isFile()) {
                String old = readSmallText(stampFile).trim();
                if (stamp.equals(old)) {
                    return;
                }
            }
        } catch (Throwable ignored) {
        }
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(getPackageCodePath())) {
            java.util.Enumeration<? extends java.util.zip.ZipEntry> entries = zip.entries();
            byte[] buf = new byte[8192];
            while (entries.hasMoreElements()) {
                java.util.zip.ZipEntry entry = entries.nextElement();
                String name = entry.getName();
                if (entry.isDirectory() || !name.startsWith("lua/") || !name.endsWith(".lua")) continue;
                String rel = name.substring("lua/".length());
                if (rel.isEmpty() || rel.contains("..")) continue;
                java.io.File out = new java.io.File(targetRoot, rel);
                java.io.File parent = out.getParentFile();
                if (parent != null && !parent.exists() && !parent.mkdirs()) continue;
                try (java.io.InputStream in = zip.getInputStream(entry);
                     java.io.OutputStream os = new java.io.FileOutputStream(out)) {
                    int n;
                    while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                }
            }
        }
        try {
            java.io.FileOutputStream fos = new java.io.FileOutputStream(stampFile, false);
            try {
                fos.write(stamp.getBytes("UTF-8"));
                fos.flush();
            } finally {
                fos.close();
            }
        } catch (Throwable ignored) {
        }
    }

    private static String readSmallText(java.io.File f) throws java.io.IOException {
        java.io.FileInputStream in = new java.io.FileInputStream(f);
        try {
            byte[] buf = new byte[128];
            int n = in.read(buf);
            return n <= 0 ? "" : new String(buf, 0, n, "UTF-8");
        } finally {
            in.close();
        }
    }

    /**
     * 把 assets/modules.zip 释放到外部私有目录 modules/（编辑器扩展模块目录）。
     * 旧版只在 modules 目录不存在时解压，导致新装后目录为空、升级后也不刷新；
     * 这里按 安装包版本 + 更新时间 + 资源长度 生成指纹，安装/升级/重装后自动重新解压并覆盖。
     */
    public static void extractBundledModules(android.content.Context context) {
        java.io.File targetRoot = new java.io.File(context.getExternalFilesDir(null), "modules");
        String stamp = "v1";
        long assetLength = -1L;
        try {
            android.content.pm.PackageInfo pi = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0);
            try (android.content.res.AssetFileDescriptor afd =
                         context.getAssets().openFd("modules.zip")) {
                assetLength = afd.getLength();
            } catch (Throwable ignored) {
            }
            stamp = "v1:" + pi.versionCode + ":" + pi.lastUpdateTime + ":" + assetLength;
        } catch (Throwable ignored) {
        }
        java.io.File stampFile = new java.io.File(targetRoot, ".modules_stamp");
        try {
            if (stampFile.isFile()) {
                String old = readSmallText(stampFile).trim();
                if (stamp.equals(old)) {
                    return;
                }
            }
        } catch (Throwable ignored) {
        }
        if (!targetRoot.isDirectory() && !targetRoot.mkdirs()) {
            return;
        }
        String baseCanonical;
        try {
            baseCanonical = targetRoot.getCanonicalPath() + java.io.File.separator;
        } catch (Throwable t) {
            return;
        }
        try (java.io.InputStream raw = context.getAssets().open("modules.zip");
             java.util.zip.ZipInputStream zip = new java.util.zip.ZipInputStream(raw)) {
            byte[] buf = new byte[8192];
            java.util.zip.ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName().replace('\\', '/');
                if (name.isEmpty() || name.startsWith("/") || name.contains("..")) {
                    continue;
                }
                java.io.File out = new java.io.File(targetRoot, name);
                if (!out.getCanonicalPath().startsWith(baseCanonical)) {
                    continue;
                }
                if (entry.isDirectory()) {
                    //noinspection ResultOfMethodCallIgnored
                    out.mkdirs();
                    continue;
                }
                java.io.File parent = out.getParentFile();
                if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                    continue;
                }
                try (java.io.OutputStream os = new java.io.FileOutputStream(out)) {
                    int n;
                    while ((n = zip.read(buf)) > 0) {
                        os.write(buf, 0, n);
                    }
                }
            }
        } catch (Throwable ignored) {
            return;
        }
        try {
            java.io.FileOutputStream fos = new java.io.FileOutputStream(stampFile, false);
            try {
                fos.write(stamp.getBytes("UTF-8"));
                fos.flush();
            } finally {
                fos.close();
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * 把 assets/templates.zip 释放到外部私有目录 templates/（编辑器“新建页面”的初始化模板库）。
     * 原版这一步在 MainActivity 的后台线程里做，新版入口没有走 MainActivity，
     * 导致 files/templates 不存在或为空：选模板后只建出空的页面目录，加载时提示“工程不可用!”。
     * 与 modules.zip 相同，按安装包指纹在安装/升级后重新解压并覆盖。
     */
    public static void extractBundledTemplates(android.content.Context context) {
        java.io.File base = context.getExternalFilesDir(null);
        if (base == null) {
            return;
        }
        java.io.File targetRoot = new java.io.File(base, "templates");
        String stamp = "v1";
        long assetLength = -1L;
        try {
            android.content.pm.PackageInfo pi = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0);
            try (android.content.res.AssetFileDescriptor afd =
                         context.getAssets().openFd("templates.zip")) {
                assetLength = afd.getLength();
            } catch (Throwable ignored) {
            }
            stamp = "v1:" + pi.versionCode + ":" + pi.lastUpdateTime + ":" + assetLength;
        } catch (Throwable ignored) {
        }
        java.io.File stampFile = new java.io.File(targetRoot, ".templates_stamp");
        try {
            if (stampFile.isFile() && new java.io.File(targetRoot, "basic/view.json").isFile()) {
                String old = readSmallText(stampFile).trim();
                if (stamp.equals(old)) {
                    markTemplateLibraryReady();
                    return;
                }
            }
        } catch (Throwable ignored) {
        }
        if (!targetRoot.isDirectory() && !targetRoot.mkdirs()) {
            return;
        }
        String baseCanonical;
        try {
            baseCanonical = targetRoot.getCanonicalPath() + java.io.File.separator;
        } catch (Throwable t) {
            return;
        }
        try (java.io.InputStream raw = context.getAssets().open("templates.zip");
             java.util.zip.ZipInputStream zip = new java.util.zip.ZipInputStream(raw)) {
            byte[] buf = new byte[8192];
            java.util.zip.ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName().replace('\\', '/');
                if (name.isEmpty() || name.startsWith("/") || name.contains("..")) {
                    continue;
                }
                java.io.File out = new java.io.File(targetRoot, name);
                if (!out.getCanonicalPath().startsWith(baseCanonical)) {
                    continue;
                }
                if (entry.isDirectory()) {
                    //noinspection ResultOfMethodCallIgnored
                    out.mkdirs();
                    continue;
                }
                java.io.File parent = out.getParentFile();
                if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                    continue;
                }
                try (java.io.OutputStream os = new java.io.FileOutputStream(out)) {
                    int n;
                    while ((n = zip.read(buf)) > 0) {
                        os.write(buf, 0, n);
                    }
                }
            }
        } catch (Throwable ignored) {
            return;
        }
        try {
            java.io.FileOutputStream fos = new java.io.FileOutputStream(stampFile, false);
            try {
                fos.write(stamp.getBytes("UTF-8"));
                fos.flush();
            } finally {
                fos.close();
            }
        } catch (Throwable ignored) {
        }
        markTemplateLibraryReady();
    }

    /** 旧版 TemplateManager 以该标记判断模板库是否需要重新解压，置为 5 避免旧入口重复覆盖。 */
    private static void markTemplateLibraryReady() {
        try {
            com.androlua.LuaApplication.getInstance().setSharedData("template_library_version", 5);
        } catch (Throwable ignored) {
        }
    }

    private static final Object CORE_LOCK = new Object();

    /**
     * 返回打包器使用的核心模板 APK（externalFilesDir/core.apk）。
     * 不存在或与当前安装包内 assets/app.apk 不一致时，从 assets 同步复制。
     */
    public static java.io.File ensureCoreApk(android.content.Context context) {
        java.io.File dest = resolveCoreApkFile(context);
        if (dest == null) {
            return null;
        }
        synchronized (CORE_LOCK) {
            long assetSize = -1L;
            try (android.content.res.AssetFileDescriptor afd = context.getAssets().openFd("app.apk")) {
                assetSize = afd.getLength();
            } catch (Throwable ignored) {
                // asset 被压缩时 openFd 不可用，退化为仅用版本标记判断
            }
            long version = -1L;
            long updateTime = -1L;
            try {
                android.content.pm.PackageInfo pi = context.getPackageManager()
                        .getPackageInfo(context.getPackageName(), 0);
                version = pi.versionCode;
                updateTime = pi.lastUpdateTime;
            } catch (Throwable ignored) {
            }
            String marker = version + ":" + updateTime + ":" + assetSize;
            android.content.SharedPreferences prefs = context.getSharedPreferences(
                    "next_template_cache", android.content.Context.MODE_PRIVATE);
            if (dest.isFile() && dest.length() > 0
                    && marker.equals(prefs.getString("core_marker", ""))) {
                return dest;
            }
            java.io.File parent = dest.getParentFile();
            if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                return dest.isFile() ? dest : null;
            }
            java.io.File tmp = new java.io.File(dest.getAbsolutePath() + ".tmp");
            try {
                try (java.io.InputStream in = context.getAssets().open("app.apk");
                     java.io.OutputStream out = new java.io.FileOutputStream(tmp)) {
                    byte[] buf = new byte[64 * 1024];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                    }
                    out.flush();
                }
                if (dest.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    dest.delete();
                }
                if (!tmp.renameTo(dest)) {
                    try (java.io.InputStream in = new java.io.FileInputStream(tmp);
                         java.io.OutputStream out = new java.io.FileOutputStream(dest)) {
                        byte[] buf = new byte[64 * 1024];
                        int n;
                        while ((n = in.read(buf)) > 0) {
                            out.write(buf, 0, n);
                        }
                        out.flush();
                    }
                    //noinspection ResultOfMethodCallIgnored
                    tmp.delete();
                }
                if (dest.isFile() && dest.length() > 0) {
                    prefs.edit().putString("core_marker", marker).apply();
                    return dest;
                }
            } catch (Throwable ignored) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            }
            return dest.isFile() ? dest : null;
        }
    }

    private static java.io.File resolveCoreApkFile(android.content.Context context) {
        try {
            Class<?> cls = Class.forName("com.android.aluaide.c.e.a");
            java.lang.reflect.Method method = cls.getMethod("b", android.content.Context.class);
            Object value = method.invoke(null, context);
            if (value instanceof java.io.File) {
                return (java.io.File) value;
            }
        } catch (Throwable ignored) {
        }
        java.io.File dir = context.getExternalFilesDir(null);
        return dir == null ? null : new java.io.File(dir, "core.apk");
    }
}
