package com.android.aluaide.core

import androidx.appcompat.app.AppCompatDelegate
import com.androlua.LuaApplication
import com.android.aluaide.next.FusionPalette
import com.android.aluaide.template.R

/**
 * 模板壳的 Application：继承 LuaApplication（引擎初始化），
 * 按项目主题配置（nightmode）切换浅色 / 深色 Material3 主题，并安装崩溃拦截。
 *
 * 崩溃拦截页 CrashActivity 运行在独立的 :crash 进程，该进程只同步主题，
 * 不初始化 Lua 引擎（避免崩溃后拉起拦截页时再次初始化失败或过慢）。
 */
class FusionApplication : LuaApplication() {

    override fun onCreate() {
        if (isCrashProcess()) {
            loadPalette()
            applyStoredTheme(writeBack = false)
            return
        }
        // 先装一次，捕获 super.onCreate（Lua 引擎初始化）阶段的异常；
        // LuaApplication.onCreate 内部会装它自带的 CrashHandler，super 之后再覆盖回来。
        try {
            CrashHandler.install(this)
        } catch (t: Throwable) {
            t.printStackTrace()
        }
        super.onCreate()
        try {
            applyStoredTheme(writeBack = true)
        } catch (t: Throwable) {
            t.printStackTrace()
        }
        loadPalette()
        try {
            CrashHandler.install(this)
        } catch (t: Throwable) {
            t.printStackTrace()
        }
    }

    private fun isCrashProcess(): Boolean = currentProcessName().endsWith(":crash")

    /** 打包态全局调色板：从 assets/app.json 与 assets/theme 下的主题 json 解析。 */
    private fun loadPalette() {
        try {
            FusionPalette.loadFromAssets(this)?.let { FusionPalette.setGlobal(it) }
        } catch (t: Throwable) {
            t.printStackTrace()
        }
    }

    private fun currentProcessName(): String {
        return try {
            java.io.File("/proc/self/cmdline").readText().trim('\u0000', ' ', '\n')
        } catch (_: Throwable) {
            ""
        }
    }

    private fun applyStoredTheme(writeBack: Boolean) {
        try {
            val sp = LuaApplication.getSharedPreferences(this)
            var mode = sp.getInt("nightmode", -1)
            if (mode == -1) {
                val cfg = com.android.aluaide.core.util.FusionUtil.getThemeConfigFormAssets(this)
                if (cfg != null) {
                    mode = if (cfg.isNightMode) 2 else 1
                    if (writeBack) setSharedData("nightmode", mode)
                }
            }
            if (mode != -1) applyTheme(mode)
        } catch (t: Throwable) {
            t.printStackTrace()
        }
    }

    fun applyTheme(mode: Int) {
        when (mode) {
            1 -> {
                setTheme(R.style.AppTheme)
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
            }
            2 -> {
                setTheme(R.style.NightAppTheme)
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
            }
        }
    }

    /** 兼容旧模板的调用名 */
    fun a(mode: Int) = applyTheme(mode)
}
