package com.android.aluaide.next

import android.content.Context
import android.content.res.Configuration
import androidx.appcompat.app.AppCompatDelegate

/**
 * 模板壳对 IDE 侧 `com.android.aluaide.next.Kernel` 的最小适配。
 *
 * 共享源码（如 core/ui/n/ImageViewer.kt）通过 `Kernel.isNight(host)` 决定
 * 图片查看器等弹层使用浅色还是深色 Material3 配色；打包后的应用没有 IDE 的
 * `night_mode_key` 偏好，因此这里直接跟随打包应用当前生效的主题
 * （FusionApplication 按项目 nightmode 配置调用 AppCompatDelegate.setDefaultNightMode）。
 */
object Kernel {

    fun isNight(c: Context): Boolean {
        when (AppCompatDelegate.getDefaultNightMode()) {
            AppCompatDelegate.MODE_NIGHT_YES -> return true
            AppCompatDelegate.MODE_NIGHT_NO -> return false
        }
        val mode = c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return mode == Configuration.UI_MODE_NIGHT_YES
    }
}
