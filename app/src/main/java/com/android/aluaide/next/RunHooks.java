package com.android.aluaide.next;

import android.app.Activity;
import android.content.Intent;

import java.io.File;

/**
 * 编辑器“运行项目”页面的主题挂载钩子。
 *
 * 由运行时 jar 里旧 FusionActivity 的字节码补丁在 onCreate / x()（Lua 主脚本执行完）
 * / onResume 中调用；不依赖 Application.ActivityLifecycleCallbacks 的触发时机，
 * 确保页面 Lua 构建完成、ViewPager 延迟添加页面后都能把调色板与 Material 换肤挂上。
 */
public final class RunHooks {

    private static final String RUN_ACTIVITY = "com.android.aluaide.core.FusionActivity";
    private static volatile String lastState = "";

    private RunHooks() {
    }

    public static void onActivityCreated(Activity activity) {
        apply(activity, "onCreate");
    }

    public static void onLuaLoaded(Activity activity) {
        apply(activity, "luaLoaded");
        try {
            FusionViewTheme.refresh(activity);
        } catch (Throwable ignored) {
        }
    }

    public static void onActivityResumed(Activity activity) {
        apply(activity, "onResume");
        try {
            FusionViewTheme.refresh(activity);
        } catch (Throwable ignored) {
        }
    }

    private static void apply(Activity activity, String from) {
        if (activity == null) return;
        try {
            if (!RUN_ACTIVITY.equals(activity.getClass().getName())) return;
        } catch (Throwable ignored) {
            return;
        }
        try {
            FusionPalette palette = FusionPalette.resolve(activity);
            File dir = null;
            if (palette == null) {
                dir = projectDir(activity);
                palette = FusionPalette.loadFromProjectDir(dir);
                if (palette == null) {
                    mark("palette null " + from + " dir=" + (dir == null ? "null" : dir.getAbsolutePath()));
                    return;
                }
                FusionPalette.attach(activity, palette);
            }
            try {
                FusionPalette.applyWindow(activity, palette);
            } catch (Throwable t) {
                mark("applyWindow fail " + t);
            }
            FusionViewTheme.attach(activity, null);
            String state = from + " ok dir=" + (dir != null ? dir.getName() : "cached")
                    + " lightPrimary=" + Integer.toHexString(palette.tokens(false).getPrimary());
            if (!state.equals(lastState)) {
                lastState = state;
                mark(state);
            }
        } catch (Throwable t) {
            mark("error " + from + ": " + t);
        }
    }

    private static void mark(String msg) {
        try {
            CrashRecorder.mark("run palette " + msg);
        } catch (Throwable ignored) {
        }
    }

    /** 优先从运行页的 Loader 取项目目录，再退回 Intent 参数。 */
    private static File projectDir(Activity activity) {
        try {
            Object loader = activity.getClass().getMethod("getLoader").invoke(activity);
            if (loader != null) {
                Object dir = loader.getClass().getMethod("getProjectDir").invoke(loader);
                if (dir instanceof File && ((File) dir).isDirectory()) {
                    return (File) dir;
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            Intent intent = activity.getIntent();
            if (intent != null) {
                String project = intent.getStringExtra("project_key");
                if (project != null && !project.isEmpty()) {
                    File f = new File(project);
                    if (f.isDirectory()) return f;
                }
                String file = intent.getStringExtra("file_lua_key");
                if (file != null && !file.isEmpty()) {
                    File cur = new File(file).getParentFile();
                    for (int i = 0; i < 5 && cur != null; i++) {
                        if (new File(cur, "app.json").isFile()
                                || new File(cur, "theme").isDirectory()) {
                            return cur;
                        }
                        cur = cur.getParentFile();
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }
}
