package com.android.aluaide.core

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.androlua.LuaApplication
import com.android.aluaide.core.loader.Loader
import com.android.aluaide.core.util.i
import com.android.aluaide.core.util.l
import com.android.aluaide.next.FusionPalette
import com.android.aluaide.template.R

/**
 * 启动页：首次安装 / 版本更新时后台把 APK 内的 assets、lua 解包到私有目录，
 * 完成后跳转 FusionActivity 加载项目首页。
 */
class WelcomeActivity : AppCompatActivity() {

    private var unpackThread: Thread? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_welcome)
        FusionPalette.global()?.let { palette ->
            val t = palette.currentTokens(this)
            findViewById<View>(R.id.root_layout)?.setBackgroundColor(t.surface)
            findViewById<TextView>(R.id.welcome_title)?.setTextColor(t.onSurface)
            findViewById<ProgressBar>(R.id.welcome_progress)?.indeterminateTintList =
                ColorStateList.valueOf(t.primary)
            FusionPalette.applyWindow(this, palette)
        }
        if (!isTaskRoot) {
            val it = intent
            if (it != null && it.hasCategory(Intent.CATEGORY_LAUNCHER) && Intent.ACTION_MAIN == it.action) {
                finish()
                return
            }
        }
        start()
    }

    private fun start() {
        val sp = LuaApplication.getSharedPreferences(this)
        val last = sp.getLong("__app_last_update_time", 0L)
        val update = i.a(this)
        if (last >= update) {
            launch()
            return
        }
        sp.edit().putLong("__app_last_update_time", update).apply()
        val t = Thread {
            try {
                l.a()
                runOnUiThread { launch() }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, e.toString(), Toast.LENGTH_SHORT).show()
                }
            }
        }
        unpackThread = t
        t.start()
    }

    private fun launch() {
        if (isFinishing || isDestroyed) return
        val app = LuaApplication.getInstance() ?: return
        startActivity(FusionActivity.getIntent(this, app.fusionDir, Loader.LAUNCH_PAGE))
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    override fun onDestroy() {
        unpackThread?.interrupt()
        unpackThread = null
        super.onDestroy()
    }
}
