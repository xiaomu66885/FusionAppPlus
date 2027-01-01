package com.android.aluaide.core

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.system.exitProcess

/**
 * 模板壳的崩溃拦截：捕获未处理异常后把设备信息与堆栈写入私有目录，
 * 拉起独立 :crash 进程中的 [CrashActivity] 展示，再结束当前进程。
 */
object CrashHandler {

    const val EXTRA_REPORT = "crash_report"
    private const val CRASH_DIR = "crash"
    private const val CRASH_FILE = "last_crash.txt"

    fun install(context: Context) {
        val app = context.applicationContext
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            val report = try {
                buildReport(app, thread, throwable)
            } catch (t: Throwable) {
                "崩溃日志生成失败: $t"
            }
            try {
                saveReport(app, report)
            } catch (_: Throwable) {
            }
            try {
                val intent = Intent(app, CrashActivity::class.java).apply {
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK
                            or Intent.FLAG_ACTIVITY_CLEAR_TASK
                            or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                    )
                    putExtra(EXTRA_REPORT, report)
                }
                app.startActivity(intent)
                // 给 AMS 一点时间把 :crash 进程拉起来，再结束当前进程
                Thread.sleep(500)
            } catch (_: Throwable) {
            }
            try {
                Process.killProcess(Process.myPid())
                exitProcess(10)
            } catch (_: Throwable) {
            }
        }
    }

    fun readLastReport(context: Context): String {
        return try {
            val file = File(File(context.filesDir, CRASH_DIR), CRASH_FILE)
            if (file.isFile) file.readText() else ""
        } catch (_: Throwable) {
            ""
        }
    }

    private fun saveReport(context: Context, report: String) {
        val dir = File(context.filesDir, CRASH_DIR)
        if (!dir.isDirectory) dir.mkdirs()
        File(dir, CRASH_FILE).writeText(report)
    }

    private fun buildReport(context: Context, thread: Thread, throwable: Throwable): String {
        val sb = StringBuilder()
        val now = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
        var versionName = "?"
        var versionCode = 0L
        try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            versionName = info.versionName ?: "?"
            versionCode = PackageInfoCompat.getLongVersionCode(info)
        } catch (_: Throwable) {
        }
        sb.append("崩溃时间: ").append(now).append('\n')
        sb.append("应用包名: ").append(context.packageName).append('\n')
        sb.append("应用版本: ").append(versionName).append(" (").append(versionCode).append(")\n")
        sb.append("设备型号: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n')
        sb.append("系统版本: Android ").append(Build.VERSION.RELEASE)
            .append(" (SDK ").append(Build.VERSION.SDK_INT).append(")\n")
        sb.append("发生线程: ").append(thread.name).append('\n')
        sb.append("异常类型: ").append(throwable.javaClass.name).append('\n')
        sb.append("异常信息: ").append(throwable.message ?: "(无)").append('\n')
        sb.append('\n').append("堆栈信息:\n")
        val sw = StringWriter()
        PrintWriter(sw).use { throwable.printStackTrace(it) }
        sb.append(sw.toString())
        return sb.toString()
    }
}
