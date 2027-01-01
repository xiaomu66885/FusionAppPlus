package com.android.aluaide.next

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.preference.PreferenceManager
import androidx.appcompat.app.AppCompatDelegate
import java.io.File

/**
 * 新壳与运行内核之间的唯一契约。
 * 只负责：项目目录、全局偏好的 key、原功能 Activity 的 Intent 跳转。
 */
object Kernel {

    const val EXTRA_PROJECT_DIR = "project_dir_key"
    const val PREF_NIGHT_MODE = "night_mode_key"
    const val PREF_ABBREVIATION = "abbreviation_method"
    const val PREF_FIELD_INPUT = "field_value_input"
    const val PREF_CODE_AUTO_CACHE = "code_auto_cache"
    const val PREF_CODE_CACHE_TIME = "code_cache_time"
    const val PREF_STRONG_CLEANUP = "strong_cleanup"

    val cacheEntries = arrayOf("一周", "一月", "永久")
    val cacheValues = arrayOf("604800000", "2592000000", "-114514")

    fun prefs(c: Context): SharedPreferences = PreferenceManager.getDefaultSharedPreferences(c)

    fun projectsRoot(c: Context): File = File(c.getExternalFilesDir(null), "projects")

    fun isSystemNight(c: Context): Boolean {
        val mode = c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return mode == Configuration.UI_MODE_NIGHT_YES
    }

    fun isNight(c: Context): Boolean {
        if (isSystemNight(c)) return true
        return prefs(c).getInt(PREF_NIGHT_MODE, -1) == 1
    }

    fun setNight(c: Context, night: Boolean) {
        prefs(c).edit().putInt(PREF_NIGHT_MODE, if (night) 1 else 0).apply()
        AppCompatDelegate.setDefaultNightMode(
            if (night) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
        )
    }

    fun editorIntent(c: Context, dir: File): Intent {
        val i = Intent()
        i.setClassName(c.packageName, "com.android.aluaide.editor.ui.activity.EditorActivity")
        i.putExtra(EXTRA_PROJECT_DIR, dir.absolutePath)
        return i
    }

    fun signingIntent(c: Context) = activityIntent(c, "com.android.aluaide.project.SigningActivity")

    fun mcpIntent(c: Context) = activityIntent(c, "com.android.aluaide.mcp.McpSettingsActivity")

    fun toolIntent(c: Context, cls: String) = activityIntent(c, cls)

    fun activityIntent(c: Context, cls: String): Intent {
        val i = Intent()
        i.setClassName(c.packageName, cls)
        return i
    }
}
