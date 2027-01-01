package com.android.aluaide.project;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.io.File;

/**
 * Per-project packaging options. Persisted at {@code <project>/.build/build_config.json},
 * completely independent from other projects. The historical global switches in the IDE
 * settings page are only read once to seed a project that has no config file yet.
 */
public final class BuildConfig {

    public static final String DIR = ".build";
    public static final String FILE_NAME = "build_config.json";

    public boolean encryptionLua = true;
    public boolean pagePackageGuard = true;
    public boolean optimizeApk = false;
    public boolean apkPerformance = false;
    public boolean dexMigration = false;
    public boolean luaToSo = false;
    public boolean autoInstall = false;

    public static File fileFor(File projectDir) {
        return new File(new File(projectDir, DIR), FILE_NAME);
    }

    public static BuildConfig load(Context context, File projectDir) {
        BuildConfig config = new BuildConfig();
        File file = fileFor(projectDir);
        if (file.isFile()) {
            try {
                JSONObject json = new JSONObject(Util.readText(file));
                config.encryptionLua = json.optBoolean("encryption_lua", true);
                config.pagePackageGuard = json.optBoolean("page_package_guard", true);
                config.optimizeApk = json.optBoolean("optimize_apk", false);
                config.apkPerformance = json.optBoolean("apk_performance_optimize", false);
                config.dexMigration = json.optBoolean("dex_migration", false);
                config.luaToSo = json.optBoolean("lua_to_so", false);
                config.autoInstall = json.optBoolean("auto_install", false);
            } catch (Throwable ignored) {
                // corrupted config: fall back to defaults
            }
            return config;
        }
        // First open: migrate the old global settings once so existing users keep behaviour.
        if (context != null) {
            try {
                SharedPreferences prefs = context.getSharedPreferences(
                        context.getPackageName() + "_preferences", Context.MODE_PRIVATE);
                config.encryptionLua = prefs.getBoolean("encryption_lua", true);
                config.pagePackageGuard = prefs.getBoolean("page_package_guard", true);
                config.optimizeApk = prefs.getBoolean("optimize_apk", false);
                config.apkPerformance = prefs.getBoolean("apk_performance_optimize", false);
                config.dexMigration = prefs.getBoolean("dex_migration", false);
                config.luaToSo = prefs.getBoolean("lua_to_so", false);
                config.autoInstall = prefs.getBoolean("auto_install", false);
            } catch (Throwable ignored) {
                // keep defaults
            }
        }
        return config;
    }

    public void save(File projectDir) throws Exception {
        JSONObject json = new JSONObject();
        json.put("version", 1);
        json.put("encryption_lua", encryptionLua);
        json.put("page_package_guard", pagePackageGuard);
        json.put("optimize_apk", optimizeApk);
        json.put("apk_performance_optimize", apkPerformance);
        json.put("dex_migration", dexMigration);
        json.put("lua_to_so", luaToSo);
        json.put("auto_install", autoInstall);
        Util.writeText(fileFor(projectDir), json.toString(2));
    }

    public String summaryLine() {
        StringBuilder sb = new StringBuilder();
        append(sb, "加密Lua", encryptionLua);
        append(sb, "页面护盾", encryptionLua && pagePackageGuard);
        append(sb, "资源清理", optimizeApk);
        append(sb, "性能优化", apkPerformance);
        append(sb, "DEX迁移", dexMigration);
        append(sb, "Lua转SO", luaToSo);
        append(sb, "自动安装", autoInstall);
        return sb.length() == 0 ? "全部关闭" : sb.substring(2);
    }

    private static void append(StringBuilder sb, String name, boolean on) {
        if (on) {
            sb.append(", ").append(name);
        }
    }
}
