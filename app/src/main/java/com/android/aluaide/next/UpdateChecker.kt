package com.android.aluaide.next

import android.content.Context
import android.content.Intent
import android.net.Uri
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

/**
 * 应用更新检查器（替代从运行库中移除的旧 AppUpdater）。
 *
 * 接口 JSON 结构沿用最简单的约定，便于用自己的静态文件/接口提供：
 * {
 *   "app_update_info": [{
 *     "version_name": "10.6.0",
 *     "apk_size": "38 MB",
 *     "release_date": "2027-01-01",
 *     "force_update": false,
 *     "download_url": "https://example.com/FusionAppPlus.apk",
 *     "release_notes": ["修复...", "新增..."]
 *   }]
 * }
 */
object UpdateChecker {
    /**
     * 更新接口地址，暂时沿用原地址；后续可换成自己的 HTTPS 地址（JSON 保持同样结构）。
     */
    const val UPDATE_URL = "https://cloud.166855.xyz/fa.json"

    /** 用户选择“不再提示”后记录的远端版本号。 */
    const val PREF_SKIP_VERSION = "update_skipped_version"

    /** 记录选择“不再提示”时安装包自身的版本号；应用升级后该记录自动失效。 */
    const val PREF_SKIP_APP_VERSION = "update_skipped_app_version"

    /**
     * 同一条跳过记录只在“远端版本没变、当前应用版本也没变”时生效。
     * 一旦当前应用升级（或旧版本留下的记录没有应用版本），就重新提示。
     */
    fun isVersionSkipped(ctx: Context, version: String): Boolean {
        val prefs = Kernel.prefs(ctx)
        if (prefs.getString(PREF_SKIP_VERSION, "") != version) return false
        val skippedApp = prefs.getString(PREF_SKIP_APP_VERSION, null) ?: return false
        return skippedApp == currentVersionName(ctx)
    }

    fun skipVersion(ctx: Context, version: String) {
        Kernel.prefs(ctx).edit()
            .putString(PREF_SKIP_VERSION, version)
            .putString(PREF_SKIP_APP_VERSION, currentVersionName(ctx))
            .apply()
    }

    data class UpdateInfo(
        val versionName: String,
        val apkSize: String,
        val releaseDate: String,
        val releaseNotes: List<String>,
        val forceUpdate: Boolean,
        val downloadUrl: String
    )

    /** 检查更新：返回 null 表示已是最新版本；失败返回 Result.failure。 */
    fun check(ctx: Context, url: String = UPDATE_URL): Result<UpdateInfo?> = runCatching {
        if (url.isBlank()) error("未配置更新地址")
        parse(request(url), currentVersionName(ctx))
    }

    fun parse(body: String, currentVersion: String): UpdateInfo? {
        val array = JSONObject(body).optJSONArray("app_update_info") ?: return null
        if (array.length() == 0) return null
        val obj = array.optJSONObject(0) ?: return null
        val version = obj.optString("version_name", "").trim()
        if (version.isEmpty() || compareVersion(version, currentVersion) <= 0) return null
        val notes = ArrayList<String>()
        obj.optJSONArray("release_notes")?.let { arr ->
            for (i in 0 until arr.length()) {
                val line = arr.optString(i, "").trim()
                if (line.isNotEmpty()) notes.add(line)
            }
        }
        return UpdateInfo(
            versionName = version,
            apkSize = obj.optString("apk_size", "未知大小").trim(),
            releaseDate = obj.optString("release_date", "").trim(),
            releaseNotes = notes,
            forceUpdate = obj.optBoolean("force_update", false),
            downloadUrl = obj.optString("download_url", "").trim()
        )
    }

    fun currentVersionName(ctx: Context): String {
        return try {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "0.0.0"
        } catch (_: Throwable) {
            "0.0.0"
        }
    }

    fun compareVersion(a: String, b: String): Int {
        if (a.equals(b, ignoreCase = true)) return 0
        val pa = a.split(".")
        val pb = b.split(".")
        val n = maxOf(pa.size, pb.size)
        for (i in 0 until n) {
            val x = part(pa.getOrElse(i) { "0" })
            val y = part(pb.getOrElse(i) { "0" })
            if (x != y) return x.compareTo(y)
        }
        return 0
    }

    private fun part(s: String): Int =
        s.trim().takeWhile { it.isDigit() }.toIntOrNull() ?: 0

    private fun request(url: String): String {
        var lastError: Throwable? = null
        // 接口偶尔 3~5 秒才返回，手机网络更慢；给 15 秒并失败重试一次
        repeat(2) { attempt ->
            try {
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 15000
                    readTimeout = 15000
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("User-Agent", "FusionAppPlus-Android")
                }
                try {
                    val code = conn.responseCode
                    if (code !in 200..299) error("服务器返回 HTTP $code")
                    return conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
                } finally {
                    conn.disconnect()
                }
            } catch (t: Throwable) {
                lastError = t
                if (attempt == 0) Thread.sleep(600)
            }
        }
        throw lastError ?: error("网络请求失败")
    }

    /** 交给系统浏览器/下载器打开下载地址。 */
    fun openDownload(ctx: Context, info: UpdateInfo) {
        if (info.downloadUrl.isBlank()) error("下载地址为空")
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(info.downloadUrl))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(intent)
    }
}
