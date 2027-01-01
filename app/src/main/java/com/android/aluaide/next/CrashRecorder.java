package com.android.aluaide.next;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

import java.io.File;
import java.io.FileWriter;
import java.io.StringWriter;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;

/**
 * 崩溃与阶段日志：覆盖进程内所有线程，只写入应用私有目录（外部 files 目录），
 * 不再向 Download 等公共目录写入任何文件，并在独立进程展示崩溃页。
 */
public class CrashRecorder {

    public static volatile String lastCrash = "";
    private static Context app;
    private static volatile boolean installed = false;
    private static final StringBuilder log = new StringBuilder();
    /** 尚未落盘的日志，由后台单线程合并写入，避免主线程频繁磁盘 / MediaStore I/O。 */
    private static final StringBuilder pending = new StringBuilder();
    private static final java.text.SimpleDateFormat FMT =
            new java.text.SimpleDateFormat("HH:mm:ss.SSS", java.util.Locale.US);
    private static ScheduledExecutorService writer;
    private static boolean flushScheduled = false;

    public static synchronized void init(Context c) {
        if (app == null) app = c.getApplicationContext();
        mark("CrashRecorder.init");
        if (!installed) {
            installed = true;
            final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
                @Override
                public void uncaughtException(Thread t, Throwable e) {
                    handle(t, e, prev);
                }
            });
        }
    }

    public static void mark(String m) {
        synchronized (CrashRecorder.class) {
            String line = FMT.format(new java.util.Date()) + "  " + m + "\n";
            log.append(line);
            pending.append(line);
            scheduleFlushLocked();
        }
    }

    private static void ensureWriterLocked() {
        if (writer != null) return;
        writer = Executors.newSingleThreadScheduledExecutor(new ThreadFactory() {
            @Override
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, "crash-log-writer");
                t.setDaemon(true);
                return t;
            }
        });
    }

    /** 250ms 内的多条 mark 合并成一次落盘，启动阶段不再阻塞主线程。 */
    private static void scheduleFlushLocked() {
        if (flushScheduled) return;
        try {
            ensureWriterLocked();
            flushScheduled = true;
            writer.schedule(new Runnable() {
                @Override
                public void run() {
                    synchronized (CrashRecorder.class) {
                        flushScheduled = false;
                    }
                    flushPending();
                }
            }, 250L, TimeUnit.MILLISECONDS);
        } catch (Throwable ignored) {
            flushScheduled = false;
        }
    }

    private static void flushPending() {
        String chunk;
        synchronized (CrashRecorder.class) {
            if (pending.length() == 0) return;
            chunk = pending.toString();
            pending.setLength(0);
        }
        writeFile(chunk);
    }

    static String stack(Throwable e) {
        StringWriter sw = new StringWriter();
        e.printStackTrace(new java.io.PrintWriter(sw));
        return sw.toString();
    }

    static void handle(Thread t, Throwable e, Thread.UncaughtExceptionHandler prev) {
        String trace = stack(e);
        lastCrash = stack(e);
        String full = "\n==== FATAL in thread " + (t == null ? "?" : t.getName()) + " ====\n" + trace + "\n--- stage log ---\n" + log;
        mark("FATAL: " + e);
        flushPending();
        writeLog(full);
        try {
            Intent it = new Intent();
            it.setClassName("com.android.aluaide", "com.android.aluaide.next.CrashViewActivity");
            it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            it.putExtra("trace", full);
            Context c = app;
            if (c != null) {
                it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
                try { c.startActivity(it); } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {
        }
        // 主线程异常：保持进程不退出，方便查看堆栈；后台线程异常：错误页由独立 :crash 进程承载，主进程退出避免假死
        if (t != null && t != android.os.Looper.getMainLooper().getThread()) {
            try { android.os.Process.killProcess(android.os.Process.myPid()); } catch (Throwable ignored) {}
            System.exit(10);
        } else {
            try { while (true) Thread.sleep(60000); } catch (InterruptedException ignored) {}
        }
    }

    public static void report(Context c, Throwable t) {
        if (app == null && c != null) app = c.getApplicationContext();
        handle(Thread.currentThread(), t, null);
    }

    private static void writeFile(String text) {
        if (app == null) return;
        try {
            File dir = app.getExternalFilesDir(null);
            if (dir == null) dir = app.getFilesDir();
            File f = new File(dir, "crash_stage.log");
            FileWriter w = new FileWriter(f, true);
            w.write(text);
            w.close();
        } catch (Throwable ignored) {
        }
    }

    private static void writeLog(String text) {
        if (app == null) return;
        writeFile(text + "\n");
        // 完整崩溃日志只保存在应用私有目录（Android/data/<包名>/files/logs），不写公共 Download
        try {
            File dir = app.getExternalFilesDir("logs");
            if (dir == null) dir = app.getFilesDir();
            if (dir == null) return;
            if (!dir.exists()) dir.mkdirs();
            FileWriter w = new FileWriter(new File(dir, "FusionApp_crash.log"), false);
            w.write(text);
            w.close();
        } catch (Throwable ignored) {
        }
    }

    /** 在 Application 之前初始化（ContentProvider 早于 Application.onCreate） */
    public static class Provider extends ContentProvider {
        @Override
        public boolean onCreate() {
            Context c = getContext();
            if (c != null) {
                CrashRecorder.init(c);
                CrashRecorder.mark("CrashInitProvider.onCreate");
            }
            return true;
        }
        @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
        @Override public String getType(Uri u) { return null; }
        @Override public Uri insert(Uri u, ContentValues v) { return null; }
        @Override public int delete(Uri u, String s, String[] a) { return 0; }
        @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
    }
}
