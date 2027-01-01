package com.android.aluaide.project;

import android.app.Activity;
import android.app.Application;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentCallbacks2;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.text.method.ScrollingMovementMethod;
import android.util.Log;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Runtime diagnostics for the packaging flow (9.3.11).
 *
 * - Intercepts fatal Java exceptions so the original CustomExceptionHandler cannot kill the IDE
 *   process right after a build (which looked like "silently returned to the home screen").
 * - Records every Activity lifecycle transition plus low-memory trim events.
 * - If the process dies while a build is running (native crash / LMK / system kill), the next
 *   MainActivity.onResume shows the collected log in a dialog with a "Copy" button so the cause
 *   can be reported without digging through Android/data.
 */
public final class FlowDiag {

    private static final String TAG = "FlowDiag";
    private static final String PREFS = "flow_diag";
    private static final String KEY_BUILD_PID = "build_pid";
    private static final String KEY_BUILD_AT = "build_at";
    private static final long REPORT_WINDOW_MS = 10L * 60L * 1000L;

    private static final List<String> EVENTS = new ArrayList<String>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static Context appContext;
    private static Thread.UncaughtExceptionHandler previousHandler;
    private static int crashCount;
    private static long lastCrashAt;
    private static boolean pendingReport;
    private static boolean dialogShown;
    private static Activity currentResumed;

    private FlowDiag() {
    }

    public static void install(Context context) {
        if (context == null) {
            return;
        }
        Context app = context.getApplicationContext();
        appContext = app == null ? context : app;

        Thread.UncaughtExceptionHandler current = Thread.getDefaultUncaughtExceptionHandler();
        if (!(current instanceof Catcher)) {
            previousHandler = current;
            Thread.setDefaultUncaughtExceptionHandler(new Catcher());
        }
        try {
            if (app instanceof Application) {
                ((Application) app).registerActivityLifecycleCallbacks(new LifeCallbacks());
                ((Application) app).registerComponentCallbacks(new MemoryCallbacks());
            }
        } catch (Throwable t) {
            Log.w(TAG, "register callbacks", t);
        }

        event("PROCESS START pid=" + Process.myPid()
                + " sdk=" + Build.VERSION.SDK_INT
                + " model=" + Build.MODEL);
        if (Build.VERSION.SDK_INT >= 30) {
            ExitInfo30.dump(appContext);
        }
        checkAfterBuild();
    }

    /** Reads how previous processes of this package terminated (native crash / LMK / signal). */
    private static final class ExitInfo30 {
        static void dump(Context ctx) {
            try {
                android.app.ActivityManager am = (android.app.ActivityManager)
                        ctx.getSystemService(Context.ACTIVITY_SERVICE);
                if (am == null) {
                    return;
                }
                java.util.List<android.app.ApplicationExitInfo> list =
                        am.getHistoricalProcessExitReasons(ctx.getPackageName(), 0, 4);
                if (list == null) {
                    return;
                }
                for (int i = 0; i < list.size(); i++) {
                    android.app.ApplicationExitInfo info = list.get(i);
                    int exitReason = info.getReason();
                    long exitAge = System.currentTimeMillis() - info.getTimestamp();
                    StringBuilder sb = new StringBuilder("EXIT_INFO reason=");
                    sb.append(reason(exitReason))
                            .append(" status=").append(info.getStatus())
                            .append(" importance=").append(info.getImportance())
                            .append(" time=").append(info.getTimestamp())
                            .append(" pid=").append(info.getPid())
                            .append(" desc=").append(info.getDescription());
                    event(sb.toString());
                    if (exitAge >= 0 && exitAge < 30L * 60L * 1000L
                            && (exitReason == android.app.ApplicationExitInfo.REASON_CRASH
                            || exitReason == android.app.ApplicationExitInfo.REASON_CRASH_NATIVE
                            || exitReason == android.app.ApplicationExitInfo.REASON_SIGNALED
                            || exitReason == android.app.ApplicationExitInfo.REASON_LOW_MEMORY
                            || exitReason == android.app.ApplicationExitInfo.REASON_ANR
                            || exitReason == android.app.ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE)) {
                        pendingReport = true;
                        event("EXIT_INFO flagged for report: " + reason(exitReason)
                                + " (pid=" + info.getPid() + ", age=" + exitAge + "ms)");
                    }
                    try {
                        java.io.InputStream is = info.getTraceInputStream();
                        if (is != null) {
                            byte[] buf = new byte[8192];
                            int total = 0;
                            int n;
                            while (total < buf.length && (n = is.read(buf, total, buf.length - total)) > 0) {
                                total += n;
                            }
                            is.close();
                            if (total > 0) {
                                String trace = new String(buf, 0, total, "UTF-8")
                                        .replace('\n', ' ').replace('\r', ' ');
                                event("EXIT_TRACE: " + trace);
                            }
                        }
                    } catch (Throwable ignored) {
                        // no trace available for this reason
                    }
                }
            } catch (Throwable t) {
                event("EXIT_INFO failed: " + t);
            }
        }

        static String reason(int r) {
            switch (r) {
                case android.app.ApplicationExitInfo.REASON_EXIT_SELF:
                    return "EXIT_SELF";
                case android.app.ApplicationExitInfo.REASON_SIGNALED:
                    return "SIGNALED";
                case android.app.ApplicationExitInfo.REASON_LOW_MEMORY:
                    return "LOW_MEMORY";
                case android.app.ApplicationExitInfo.REASON_CRASH:
                    return "CRASH";
                case android.app.ApplicationExitInfo.REASON_CRASH_NATIVE:
                    return "CRASH_NATIVE";
                case android.app.ApplicationExitInfo.REASON_ANR:
                    return "ANR";
                case android.app.ApplicationExitInfo.REASON_INITIALIZATION_FAILURE:
                    return "INIT_FAILURE";
                case android.app.ApplicationExitInfo.REASON_PERMISSION_CHANGE:
                    return "PERMISSION_CHANGE";
                case android.app.ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE:
                    return "EXCESSIVE_RESOURCE";
                case android.app.ApplicationExitInfo.REASON_USER_REQUESTED:
                    return "USER_REQUESTED";
                case android.app.ApplicationExitInfo.REASON_USER_STOPPED:
                    return "USER_STOPPED";
                case android.app.ApplicationExitInfo.REASON_DEPENDENCY_DIED:
                    return "DEPENDENCY_DIED";
                case android.app.ApplicationExitInfo.REASON_FREEZER:
                    return "FREEZER";
                case android.app.ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE:
                    return "PACKAGE_STATE_CHANGE";
                case android.app.ApplicationExitInfo.REASON_PACKAGE_UPDATED:
                    return "PACKAGE_UPDATED";
                case android.app.ApplicationExitInfo.REASON_OTHER:
                    return "OTHER";
                default:
                    return "UNKNOWN(" + r + ")";
            }
        }
    }

    private static void checkAfterBuild() {
        if (appContext == null || pendingReport || dialogShown) {
            return;
        }
        try {
            SharedPreferences p = prefs(appContext);
            int buildPid = p.getInt(KEY_BUILD_PID, 0);
            long buildAt = p.getLong(KEY_BUILD_AT, 0L);
            long age = System.currentTimeMillis() - buildAt;
            if (buildPid <= 0 || buildAt <= 0 || age < 0 || age > REPORT_WINDOW_MS) {
                return;
            }
            boolean restarted = buildPid != Process.myPid();
            if (restarted || age < 60000L) {
                pendingReport = true;
                event("DETECTED RETURN TO HOME AFTER BUILD (buildPid=" + buildPid
                        + ", currentPid=" + Process.myPid() + ", restarted=" + restarted
                        + ", age=" + age + "ms)");
            }
        } catch (Throwable t) {
            Log.w(TAG, "checkAfterBuild", t);
        }
    }

    /** Called when the user taps "开始打包". */
    public static void markBuildStart() {
        if (appContext == null) {
            return;
        }
        try {
            prefs(appContext).edit()
                    .putInt(KEY_BUILD_PID, Process.myPid())
                    .putLong(KEY_BUILD_AT, System.currentTimeMillis())
                    .commit();
        } catch (Throwable ignored) {
        }
        event("BUILD MARKED pid=" + Process.myPid());
    }

    public static void event(String message) {
        if (message == null) {
            return;
        }
        String line = stamp() + "  " + message;
        synchronized (EVENTS) {
            EVENTS.add(line);
            while (EVENTS.size() > 160) {
                EVENTS.remove(0);
            }
        }
        Log.i(TAG, message);
        append(line, false);
    }

    public static void onActivity(Activity activity, String eventName) {
        if (activity == null) {
            return;
        }
        String name = activity.getClass().getSimpleName();
        boolean finishing = false;
        boolean changing = false;
        try {
            finishing = activity.isFinishing();
            changing = activity.isChangingConfigurations();
        } catch (Throwable ignored) {
        }
        event("ACTIVITY " + name + "." + eventName
                + " finishing=" + finishing + " changing=" + changing);
        if ("MainActivity".equals(name) && "onResume".equals(eventName)) {
            checkAfterBuild();
            // The crash cause has been found and fixed (LuaToSo double lua_close); do not
            // interrupt normal app startup with the diagnostic dialog anymore. Logs remain
            // available for manual inspection.
        }
    }

    private static void maybeShowReport() {
        if (!pendingReport || dialogShown || appContext == null) {
            return;
        }
        Activity activity = currentResumed;
        if (activity == null || activity.isFinishing()) {
            return;
        }
        dialogShown = true;
        pendingReport = false;
        try {
            String text = readTail(logFile(appContext), 120);
            if (text == null || text.isEmpty()) {
                text = "无日志内容";
            }
            showReportDialog(activity, text);
        } catch (Throwable t) {
            Log.w(TAG, "showReport", t);
        }
    }

    private static final class LifeCallbacks implements Application.ActivityLifecycleCallbacks {
        @Override
        public void onActivityCreated(Activity a, android.os.Bundle b) {
            event("LIFECYCLE " + a.getClass().getSimpleName() + ".onCreate");
        }

        @Override
        public void onActivityStarted(Activity a) {
            event("LIFECYCLE " + a.getClass().getSimpleName() + ".onStart");
        }

        @Override
        public void onActivityResumed(Activity a) {
            currentResumed = a;
            event("LIFECYCLE " + a.getClass().getSimpleName() + ".onResume");
        }

        @Override
        public void onActivityPaused(Activity a) {
            event("LIFECYCLE " + a.getClass().getSimpleName() + ".onPause");
        }

        @Override
        public void onActivityStopped(Activity a) {
            event("LIFECYCLE " + a.getClass().getSimpleName() + ".onStop");
        }

        @Override
        public void onActivitySaveInstanceState(Activity a, android.os.Bundle b) {
            event("LIFECYCLE " + a.getClass().getSimpleName() + ".onSaveInstanceState");
        }

        @Override
        public void onActivityDestroyed(Activity a) {
            if (currentResumed == a) {
                currentResumed = null;
            }
            event("LIFECYCLE " + a.getClass().getSimpleName() + ".onDestroy"
                    + " finishing=" + a.isFinishing());
        }
    }

    private static final class MemoryCallbacks implements ComponentCallbacks2 {
        @Override
        public void onTrimMemory(int level) {
            if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) {
                event("TRIM_MEMORY level=" + level);
            }
        }

        @Override
        public void onConfigurationChanged(Configuration c) {
        }

        @Override
        public void onLowMemory() {
            event("LOW_MEMORY");
        }
    }

    private static void showReportDialog(final Activity activity, final String text) {
        try {
            LinearLayout root = new LinearLayout(activity);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setPadding(28, 24, 28, 16);
            TextView title = new TextView(activity);
            title.setText("打包后进程重启诊断日志");
            title.setTextSize(16);
            title.setTextColor(Ui.text(activity));
            title.setPadding(0, 0, 0, 12);
            root.addView(title);
            final TextView body = new TextView(activity);
            body.setText(text);
            body.setTextSize(11);
            body.setTextColor(Ui.text(activity));
            body.setMovementMethod(new ScrollingMovementMethod());
            body.setMaxLines(18);
            body.setBackgroundColor(Ui.fieldBg(activity));
            body.setPadding(14, 12, 14, 12);
            root.addView(body, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView copy = new TextView(activity);
            copy.setText("复制全部日志");
            copy.setTextSize(14);
            copy.setTextColor(Ui.accent(activity));
            copy.setPadding(0, 18, 0, 8);
            copy.setGravity(Gravity.END);
            copy.setOnClickListener(v -> {
                try {
                    ClipboardManager cm = (ClipboardManager) activity.getSystemService(
                            Context.CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("fusion_diag",
                                readTail(logFile(appContext), 400)));
                        Toast.makeText(activity, "已复制，可粘贴发给我", Toast.LENGTH_SHORT).show();
                    }
                } catch (Throwable ignored) {
                }
            });
            root.addView(copy);
            final Dialog dialog = new Dialog(activity);
            dialog.setContentView(root);
            dialog.setOnDismissListener(d -> dialogShown = false);
            dialog.show();
        } catch (Throwable t) {
            Log.w(TAG, "showReportDialog", t);
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String stamp() {
        return new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(new Date());
    }

    private static File logFile(Context context) {
        if (context == null) {
            return null;
        }
        try {
            File dir = context.getExternalFilesDir("logs");
            if (dir == null) {
                dir = context.getFilesDir();
            }
            if (dir == null) {
                return null;
            }
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
            return new File(dir, "flow.log");
        } catch (Throwable t) {
            return null;
        }
    }

    private static File diagFile(Context context) {
        if (context == null) {
            return null;
        }
        try {
            File dir = context.getExternalFilesDir("logs");
            if (dir == null) {
                dir = context.getFilesDir();
            }
            if (dir == null) {
                return null;
            }
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
            return new File(dir, "fusion_diag.txt");
        } catch (Throwable t) {
            return null;
        }
    }

    private static String readTail(File file, int maxLines) {
        if (file == null || !file.isFile()) {
            return "";
        }
        try {
            java.io.BufferedReader br = new java.io.BufferedReader(
                    new java.io.InputStreamReader(new java.io.FileInputStream(file), "UTF-8"));
            List<String> lines = new ArrayList<String>();
            String line;
            while ((line = br.readLine()) != null) {
                lines.add(line);
            }
            br.close();
            StringBuilder sb = new StringBuilder();
            int from = Math.max(0, lines.size() - maxLines);
            for (int i = from; i < lines.size(); i++) {
                sb.append(lines.get(i)).append('\n');
            }
            return sb.toString();
        } catch (Throwable t) {
            return String.valueOf(t);
        }
    }

    private static void append(String line, boolean overwrite) {
        try {
            File file = logFile(appContext);
            if (file != null) {
                FileWriter writer = new FileWriter(file, !overwrite);
                writer.write(line);
                writer.write('\n');
                writer.close();
            }
            if (overwrite) {
                File diag = diagFile(appContext);
                if (diag != null) {
                    FileWriter writer = new FileWriter(diag, false);
                    writer.write(line);
                    writer.write('\n');
                    writer.close();
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static final class Catcher implements Thread.UncaughtExceptionHandler {
        @Override
        public void uncaughtException(Thread thread, Throwable ex) {
            long now = System.currentTimeMillis();
            crashCount = now - lastCrashAt < 5000L ? crashCount + 1 : 1;
            lastCrashAt = now;
            StringWriter sw = new StringWriter();
            PrintWriter pw = new PrintWriter(sw);
            pw.append("FATAL EXCEPTION in thread ").append(thread == null ? "?" : thread.getName())
                    .append(" pid=").append(String.valueOf(Process.myPid()))
                    .append('\n');
            if (ex != null) {
                ex.printStackTrace(pw);
            }
            pw.append("\n--- RECENT EVENTS ---\n");
            synchronized (EVENTS) {
                for (String e : EVENTS) {
                    pw.append(e).append('\n');
                }
            }
            String report = sw.toString();
            Log.e(TAG, report);
            append(report, true);
            event("EXCEPTION INTERCEPTED (count=" + crashCount + ")");

            if (crashCount >= 4 && previousHandler != null) {
                previousHandler.uncaughtException(thread, ex);
                return;
            }
            final Context ctx = appContext;
            MAIN.post(new Runnable() {
                @Override
                public void run() {
                    if (ctx != null) {
                        try {
                            Toast.makeText(ctx, "已拦截异常，日志已保存",
                                    Toast.LENGTH_LONG).show();
                        } catch (Throwable ignored) {
                        }
                    }
                }
            });
        }
    }
}
