package com.android.aluaide.project;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.android.aluaide.core.config.AppConfig;
import com.android.aluaide.core.h;

import java.io.File;
import java.io.FileFilter;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Packaging pipeline. Replaces the old Kotlin ProjectBuilder; the public API
 * (constructor, callback interface, b()/c()/d()/g()) is unchanged so existing callers
 * keep working while all new packaging features are handled here.
 */
public final class c {

    public interface a {
        void a(String error);

        void b(File file);

        void c(String prompt);
    }

    private static final Pattern REQUIRE_PATTERN = Pattern.compile(
            "(?:require|import)\\s*\\(?\\s*[\"']([A-Za-z0-9_.]+)[\"']");

    private final Context context;
    private final g info;
    private final File coreApkFile;
    private final File outputApkFile;
    private final h luaSupport;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private volatile a callback;
    private final StringBuilder logBuilder = new StringBuilder();

    public c(Context context, g info, File coreApkFile, File outputApkFile, h luaSupport) {
        this.context = context;
        this.info = info;
        this.coreApkFile = coreApkFile;
        this.outputApkFile = outputApkFile;
        this.luaSupport = luaSupport;
    }

    public void g(a callback) {
        this.callback = callback;
    }

    public a c() {
        return callback;
    }

    public File d() {
        return outputApkFile;
    }

    public void b() {
        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    build();
                } catch (Throwable error) {
                    String message = error.getMessage() == null
                            ? error.toString() : error.getMessage();
                    FlowDiag.event("pipeline error: " + message);
                    emit("打包失败: " + message);
                    StringWriter sw = new StringWriter();
                    error.printStackTrace(new PrintWriter(sw));
                    String[] lines = sw.toString().split("\\r?\\n");
                    for (int i = 0; i < lines.length && i < 24; i++) {
                        emit("    at " + lines[i]);
                    }
                    a cb = callback;
                    if (cb != null) {
                        cb.a(message);
                    }
                }
            }
        }, "FusionPackager");
        thread.start();
    }

    /** Full log collected during this build (useful for MCP / diagnostics). */
    public String logText() {
        return logBuilder.toString();
    }

    private void emit(String message) {
        final String line = message == null ? "" : message;
        synchronized (logBuilder) {
            logBuilder.append(line).append('\n');
        }
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                a cb = callback;
                if (cb != null) {
                    cb.c(line);
                }
            }
        });
    }

    private void build() throws Exception {
        FlowDiag.event("pipeline begin");
        long startTime = System.currentTimeMillis();
        emit("========== 开始打包 ==========");
        AppConfig appConfig = info == null ? null : info.b();
        if (appConfig == null) {
            throw new IllegalStateException("读取项目 app.json 失败，无法打包");
        }
        File projectDir = info.j();
        emit("项目名称: " + safe(appConfig.getName()));
        emit("版本信息: " + safe(appConfig.getVersionName()) + " (" + appConfig.getVersionCode() + ")");
        emit("项目目录: " + projectDir.getAbsolutePath());

        if (coreApkFile == null || !coreApkFile.exists()) {
            fail("Error:10001 Core APK not found, aborted");
        }
        if (outputApkFile.exists()) {
            //noinspection ResultOfMethodCallIgnored
            outputApkFile.delete();
            if (outputApkFile.exists()) {
                fail("Error:10005 Cannot remove previous output APK, aborted");
            }
        }
        File outputParent = outputApkFile.getParentFile();
        if (outputParent != null && !outputParent.isDirectory()) {
            //noinspection ResultOfMethodCallIgnored
            outputParent.mkdirs();
        }

        BuildConfig buildConfig = BuildConfig.load(context, projectDir);
        emit("打包配置: " + buildConfig.summaryLine());

        // [1] Extract template APK
        emit("[1/9] 解压模板 APK...");
        File buildTemp = new File(new File(context.getExternalCacheDir(), "temporary"), "build_temp");
        Util.deleteRecursive(buildTemp);
        if (!buildTemp.mkdirs() && !buildTemp.isDirectory()) {
            throw new IllegalStateException("无法创建构建缓存目录: " + buildTemp);
        }
        Util.unzip(coreApkFile, buildTemp);
        emit("    模板已解压，共 " + countFiles(buildTemp) + " 个文件");

        // [2] Compile project AndroidManifest.xml
        emit("[2/9] 编译 AndroidManifest.xml...");
        File arsc = new File(buildTemp, "resources.arsc");
        File binaryManifest = new File(buildTemp, "AndroidManifest.xml");
        ProjectManifest.Info manifestInfo = ProjectManifest.effective(
                context, projectDir, appConfig, Util.readAll(arsc));
        Util.writeAtomic(binaryManifest, manifestInfo.binary);
        // keep the project manifest synced with app.json values (concrete, placeholder-free)
        try {
            Util.writeText(ProjectManifest.fileFor(projectDir), manifestInfo.text);
        } catch (Throwable ignored) {
            // non-fatal
        }
        emit("    包名: " + manifestInfo.packageName + "，权限 "
                + manifestInfo.permissionCount + " 项，二进制清单 "
                + manifestInfo.binary.length + " 字节");

        // [3] Copy project files into assets
        emit("[3/9] 复制项目资源到 assets...");
        File assetsDir = new File(buildTemp, "assets");
        if (!assetsDir.exists() && !assetsDir.mkdirs() && !assetsDir.isDirectory()) {
            throw new IllegalStateException("无法创建 assets 目录: " + assetsDir);
        }
        Util.copyDir(projectDir, assetsDir,
                ProjectManifest.FILE_NAME,
                ProjectManifest.LEGACY_FILE_NAME,
                ProjectSigningConfig.SIGNING_DIR,
                BuildConfig.DIR);
        ProjectSigningConfig.removeFromPackagedAssets(assetsDir);

        // [4] Copy IDE modules into build_temp/lua/<module>
        emit("[4/9] 复制扩展模块...");
        File luaDir = new File(buildTemp, "lua");
        List<String> modules = appConfig.getModules();
        int moduleCount = 0;
        if (modules != null) {
            File modulesRoot = new File(context.getExternalFilesDir(null), "modules");
            for (String module : modules) {
                if (module == null || module.trim().isEmpty()) {
                    continue;
                }
                File source = new File(modulesRoot, module);
                if (!source.isDirectory()) {
                    emit("    跳过不存在的模块: " + module);
                    continue;
                }
                File target = new File(luaDir, module);
                Util.copyDir(source, target);
                if (buildConfig.optimizeApk) {
                    //noinspection ResultOfMethodCallIgnored
                    new File(target, "config.json").delete();
                    //noinspection ResultOfMethodCallIgnored
                    new File(target, "README.md").delete();
                }
                moduleCount++;
            }
        }
        emit("    已复制模块: " + moduleCount + " 个");

        // [5] Optional resource cleanup (unused libs)
        if (buildConfig.optimizeApk) {
            emit("[5/9] 资源清理优化...");
            int removed = cleanupUnusedLibs(buildTemp, assetsDir);
            emit("    已移除未引用的 so 库: " + removed + " 个");
        } else {
            emit("[5/9] 资源清理优化: 未开启，跳过");
        }

        // [6] Page package guard
        if (buildConfig.encryptionLua && buildConfig.pagePackageGuard) {
            int guarded = ProjectPageGuard.injectPages(assetsDir, manifestInfo.packageName);
            emit("[6/9] 页面安全校验: 已向 " + guarded + " 个页面 main.lua 注入包名校验");
        } else {
            emit("[6/9] 页面安全校验: 未开启，跳过");
        }

        // [7] Lua bytecode compilation
        if (buildConfig.encryptionLua) {
            emit("[7/9] 编译/加密 Lua...");
            if (luaSupport == null) {
                throw new IllegalStateException("无法加密 Lua：Lua 引擎未初始化");
            }
            List<File> luaFiles = new ArrayList<>();
            collectLuaFiles(assetsDir, luaFiles);
            emit("    待编译 Lua 文件: " + luaFiles.size() + " 个");
            if (!luaFiles.isEmpty()) {
                try {
                    final String script = "require \"import\"\n"
                            + "import \"console\"\n"
                            + "import \"java.io.File\"\n"
                            + "local t=luajava.astable(...)\n"
                            + "for i,f in ipairs(t) do\n"
                            + "if(f.isFile)then\n"
                            + "local path,err=console.build(f.absolutePath)\n"
                            + "if(path)then\n"
                            + "f.delete()\n"
                            + "File(path).renameTo(File(f.absolutePath))\n"
                            + "elseif err~=nil then\n"
                            + "print(err)\n"
                            + "end\n"
                            + "end\n"
                            + "end";
                    luaSupport.e(script, luaFiles);
                } catch (Throwable luaError) {
                    throw new IllegalStateException("Lua 编译失败: " + luaError);
                }
            }
            emit("    Lua 编译完成");
        } else {
            emit("[7/9] 编译/加密 Lua: 未开启，跳过");
        }

        // [8] LuaToSo / DEX migration
        if (buildConfig.luaToSo) {
            emit("[8/9] Lua 转 SO...");
            int before = countFilesWithSuffix(buildTemp, ".so");
            LuaToSo.pack(context, buildTemp, appConfig);
            int after = countFilesWithSuffix(buildTemp, ".so");
            emit("    新增 native 库: " + Math.max(0, after - before) + " 个");
        } else {
            emit("[8/9] Lua 转 SO: 未开启，跳过");
        }
        if (buildConfig.dexMigration) {
            emit("[DEX] 迁移 assets/libs 下的 DEX...");
            String summary = DexMigration.migrate(buildTemp, assetsDir);
            emit("    " + (summary == null ? "未发现可迁移的 DEX 文件" : summary));
        } else {
            emit("[DEX] DEX 迁移: 未开启，跳过");
        }

        // [9] Icon
        File icon = info.d();
        if (icon != null && icon.isFile()) {
            File targetIcon = new File(buildTemp, "res/drawable/icon.png");
            if (targetIcon.exists()) {
                //noinspection ResultOfMethodCallIgnored
                targetIcon.delete();
            }
            File iconParent = targetIcon.getParentFile();
            if (iconParent != null && !iconParent.isDirectory()) {
                //noinspection ResultOfMethodCallIgnored
                iconParent.mkdirs();
            }
            Util.copyFile(icon, targetIcon);
            emit("应用图标: 已替换为项目 icon.png");
        }

        // Zip
        emit("[9/9] 生成 APK 并签名...");
        File tempApk = new File(new File(context.getExternalCacheDir(), "temporary"),
                "temp_" + System.currentTimeMillis() + ".apk");
        File tempParent = tempApk.getParentFile();
        if (tempParent != null && !tempParent.isDirectory()) {
            //noinspection ResultOfMethodCallIgnored
            tempParent.mkdirs();
        }
        //noinspection ResultOfMethodCallIgnored
        tempApk.delete();
        Util.zipDir(buildTemp, tempApk);
        if (!tempApk.isFile() || tempApk.length() <= 0) {
            fail("Error:10002 APK packaging failed (zip produced no output), aborted");
        }
        emit("    未签名 APK: " + Util.humanSize(tempApk.length()));
        ProjectSigner.sign(tempApk, outputApkFile, projectDir, buildConfig.apkPerformance,
                new ProjectSigner.Logger() {
                    @Override
                    public void log(String message) {
                        emit("    " + message);
                    }
                });
        if (!outputApkFile.isFile() || outputApkFile.length() <= 0) {
            fail("Error:10004 Signed APK is empty, aborted");
        }

        // Cleanup
        Util.deleteRecursive(buildTemp);
        //noinspection ResultOfMethodCallIgnored
        tempApk.delete();
        emit("输出路径: " + outputApkFile.getAbsolutePath());
        emit("APK 大小: " + Util.humanSize(outputApkFile.length()));
        emit("耗时: " + ((System.currentTimeMillis() - startTime) / 1000.0) + " 秒");
        emit("========== 打包成功 ==========");
        FlowDiag.event("pipeline done: " + outputApkFile.getAbsolutePath());
        final a cb = callback;
        if (cb != null) {
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    cb.b(outputApkFile);
                }
            });
        }
    }

    private void fail(String message) {
        throw new IllegalStateException(message);
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static int countFiles(File dir) {
        if (dir == null || !dir.exists()) {
            return 0;
        }
        if (dir.isFile()) {
            return 1;
        }
        int count = 0;
        File[] children = dir.listFiles();
        if (children != null) {
            for (File child : children) {
                count += countFiles(child);
            }
        }
        return count;
    }

    private static int countFilesWithSuffix(File dir, String suffix) {
        if (dir == null || !dir.exists()) {
            return 0;
        }
        if (dir.isFile()) {
            return dir.getName().toLowerCase(Locale.ROOT).endsWith(suffix) ? 1 : 0;
        }
        int count = 0;
        File[] children = dir.listFiles();
        if (children != null) {
            for (File child : children) {
                count += countFilesWithSuffix(child, suffix);
            }
        }
        return count;
    }

    private static void collectLuaFiles(File dir, List<File> out) {
        File[] children = dir.listFiles();
        if (children == null) {
            return;
        }
        Arrays.sort(children, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        for (File child : children) {
            if (child.isDirectory()) {
                collectLuaFiles(child, out);
            } else if (child.getName().toLowerCase(Locale.ROOT).endsWith(".lua")) {
                out.add(child);
            }
        }
    }

    /**
     * Removes clearly unused native libraries from lib/<abi>/ and from the project's
     * assets/libs copy. Only libraries whose module name never appears in any Lua source
     * of the packaged assets are removed; libluajava.so is always kept.
     */
    private static int cleanupUnusedLibs(File buildTemp, File assetsDir) {
        try {
            StringBuilder luaText = new StringBuilder();
            collectLuaText(assetsDir, luaText);
            String corpus = luaText.toString();
            Set<String> referenced = new HashSet<>();
            Matcher matcher = REQUIRE_PATTERN.matcher(corpus);
            while (matcher.find()) {
                String name = matcher.group(1);
                int dot = name.indexOf('.');
                referenced.add(dot > 0 ? name.substring(0, dot) : name);
            }
            int removed = 0;
            File libRoot = new File(buildTemp, "lib");
            File[] abis = libRoot.listFiles(new FileFilter() {
                @Override
                public boolean accept(File pathname) {
                    return pathname.isDirectory();
                }
            });
            if (abis != null) {
                for (File abi : abis) {
                    File[] libs = abi.listFiles();
                    if (libs == null) {
                        continue;
                    }
                    for (File lib : libs) {
                        String name = lib.getName();
                        if (!name.endsWith(".so") || "libluajava.so".equals(name)) {
                            continue;
                        }
                        String module = name.substring(3, name.length() - 3);
                        if (referenced.contains(module)) {
                            continue;
                        }
                        int idx = corpus.indexOf(module);
                        if (idx >= 0) {
                            continue;
                        }
                        if (lib.delete()) {
                            removed++;
                        }
                    }
                }
            }
            File assetsLibs = new File(assetsDir, "libs");
            if (assetsLibs.isDirectory()) {
                File[] files = assetsLibs.listFiles();
                if (files != null) {
                    for (File file : files) {
                        String name = file.getName();
                        if (name.endsWith(".lua")) {
                            String stem = name.substring(0, name.length() - 4);
                            if (corpus.indexOf(stem) < 0 && file.delete()) {
                                removed++;
                            }
                        }
                    }
                }
            }
            return removed;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static void collectLuaText(File dir, StringBuilder out) {
        File[] children = dir.listFiles();
        if (children == null) {
            return;
        }
        for (File child : children) {
            if (child.isDirectory()) {
                collectLuaText(child, out);
            } else if (child.getName().toLowerCase(Locale.ROOT).endsWith(".lua")) {
                try {
                    out.append(Util.readText(child));
                } catch (Throwable ignored) {
                    // skip unreadable file
                }
            }
        }
    }
}
