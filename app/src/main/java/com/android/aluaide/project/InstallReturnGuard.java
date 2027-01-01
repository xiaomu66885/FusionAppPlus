package com.android.aluaide.project;

import android.app.Activity;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Launches the system package installer for a freshly built APK.
 *
 * Design rules (9.3.9):
 * - NEVER starts an Activity by itself on app start / activity resume. The app must always open on
 *   whatever screen the user expects (project list, or the task the system restored). The only
 *   automatic launch is resuming a package install that the user explicitly requested one moment
 *   ago and that was interrupted by the "install unknown apps" settings page.
 * - Uses our own FileProvider ({@code com.android.aluaide.install.file}) and starts the installer
 *   from the current Activity WITHOUT FLAG_ACTIVITY_NEW_TASK, so the installer stays above the
 *   editor in the same task and "Back" naturally returns to the editor.
 * - On API 26+, if the "install unknown apps" grant is missing, remembers the APK, opens the
 *   system settings page, and resumes the install when the editor comes back with the grant.
 */
public final class InstallReturnGuard {

    private static final String TAG = "InstallGuard";
    private static final String PREFS = "fusion_install_return";
    private static final String KEY_PENDING_APK = "pending_install_apk";
    private static final String KEY_PENDING_AT = "pending_install_at";
    private static final String INSTALL_AUTHORITY = "com.android.aluaide.install.file";
    private static final String APK_MIME = "application/vnd.android.package-archive";
    private static final long MAX_AGE_MS = 10L * 60L * 1000L;

    private InstallReturnGuard() {
    }

    private static SharedPreferences prefs(Context context) {
        Context app = context.getApplicationContext();
        return (app == null ? context : app).getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static void clearPending(Context context) {
        if (context == null) {
            return;
        }
        try {
            prefs(context).edit().remove(KEY_PENDING_APK).remove(KEY_PENDING_AT).commit();
        } catch (Throwable t) {
            Log.w(TAG, "clearPending", t);
        }
    }

    private static void log(Context context, String message) {
        if (message == null) {
            return;
        }
        Log.i(TAG, message);
        if (context == null) {
            return;
        }
        try {
            File dir = context.getExternalFilesDir("logs");
            if (dir == null) {
                dir = context.getFilesDir();
            }
            if (dir == null) {
                return;
            }
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
            File file = new File(dir, "install_guard.log");
            FileWriter writer = new FileWriter(file, true);
            writer.append(new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
                    .format(new Date())).append("  ").append(message).append('\n');
            writer.close();
        } catch (Throwable ignored) {
            // logging must never break the flow
        }
    }

    /** Unused legacy state from older versions: drop it so stale markers can never resurface. */
    public static void discardLegacyState(Context context) {
        if (context == null) {
            return;
        }
        try {
            prefs(context).edit()
                    .remove("editor_open_dir")
                    .remove("editor_open_at")
                    .remove("project_dir")
                    .remove("launched_at")
                    .remove("install_apk")
                    .remove("need_install_permission")
                    .remove("permission_at")
                    .commit();
        } catch (Throwable t) {
            Log.w(TAG, "discardLegacyState", t);
        }
    }

    /**
     * Called from EditorActivity.onResume. If the user was sent to the "install unknown apps"
     * settings page and has just come back with the grant enabled, continue the install once.
     * Never opens any Activity by itself.
     */
    public static void onEditorResume(Activity activity) {
        if (activity == null) {
            return;
        }
        try {
            SharedPreferences p = prefs(activity);
            String apkPath = p.getString(KEY_PENDING_APK, null);
            long at = p.getLong(KEY_PENDING_AT, 0L);
            if (apkPath == null || apkPath.isEmpty()) {
                return;
            }
            // consume the marker first so it can trigger at most once
            clearPending(activity);
            long age = System.currentTimeMillis() - at;
            if (age < 0L || age > MAX_AGE_MS) {
                return;
            }
            File apk = new File(apkPath);
            if (!apk.isFile()) {
                return;
            }
            if (Build.VERSION.SDK_INT >= 26
                    && !activity.getPackageManager().canRequestPackageInstalls()) {
                log(activity, "pending install: permission still not granted");
                toast(activity, "尚未开启「允许安装未知应用」，请重新点击安装");
                return;
            }
            log(activity, "resume pending install: " + apkPath);
            doInstall(activity, apk);
        } catch (Throwable t) {
            Log.w(TAG, "onEditorResume", t);
        }
    }

    /**
     * Starts the system package installer for the built APK, handling the "unknown sources"
     * permission when required.
     *
     * @return true when an installer activity was launched (or the settings page was opened).
     */
    public static boolean startInstaller(Activity activity, File apk) {
        if (activity == null || activity.isFinishing()) {
            return false;
        }
        discardLegacyState(activity);
        if (apk == null || !apk.isFile()) {
            toast(activity, "安装包不存在，请重新打包");
            return false;
        }
        log(activity, "startInstaller: " + apk.getAbsolutePath());

        // On API 26+ the app itself must hold the "install unknown apps" grant.
        if (Build.VERSION.SDK_INT >= 26
                && !activity.getPackageManager().canRequestPackageInstalls()) {
            log(activity, "unknown-sources not granted, opening settings");
            try {
                prefs(activity).edit()
                        .putString(KEY_PENDING_APK, apk.getAbsolutePath())
                        .putLong(KEY_PENDING_AT, System.currentTimeMillis())
                        .commit();
                Intent intent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + activity.getPackageName()));
                activity.startActivity(intent);
                toast(activity, "请开启「允许安装未知应用」，返回后自动继续安装");
                return true;
            } catch (Throwable t) {
                log(activity, "open settings failed: " + describe(t));
                clearPending(activity);
                // fall through: try the installer directly anyway
            }
        }

        return doInstall(activity, apk);
    }

    private static boolean doInstall(Activity activity, File apk) {
        Uri uri = null;
        Throwable uriError = null;
        try {
            uri = FileProvider.getUriForFile(activity, INSTALL_AUTHORITY, apk);
        } catch (Throwable t) {
            uriError = t;
            Log.w(TAG, "getUriForFile", t);
        }
        if (uri == null) {
            log(activity, "getUriForFile failed: " + describe(uriError));
            toast(activity, "无法生成安装包地址: " + describe(uriError));
            return false;
        }
        // Prefer the standard install action; fall back to ACTION_VIEW for old ROMs.
        Throwable installError = tryStart(activity, Intent.ACTION_INSTALL_PACKAGE, uri);
        if (installError == null) {
            return true;
        }
        Throwable viewError = tryStart(activity, Intent.ACTION_VIEW, uri);
        if (viewError == null) {
            return true;
        }
        log(activity, "install intent failed: " + describe(viewError));
        toast(activity, "无法调起系统安装程序: " + describe(viewError));
        return false;
    }

    private static Throwable tryStart(Activity activity, String action, Uri uri) {
        try {
            Intent intent = new Intent(action);
            intent.setDataAndType(uri, APK_MIME);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            intent.setClipData(ClipData.newRawUri("apk", uri));
            activity.startActivity(intent);
            return null;
        } catch (Throwable t) {
            return t;
        }
    }

    private static String describe(Throwable t) {
        if (t == null) {
            return "未知错误";
        }
        String msg = t.getMessage();
        return msg == null || msg.isEmpty() ? t.getClass().getSimpleName() : msg;
    }

    private static void toast(Activity activity, String text) {
        try {
            Toast.makeText(activity, text, Toast.LENGTH_LONG).show();
        } catch (Throwable ignored) {
            // activity already gone
        }
    }
}
