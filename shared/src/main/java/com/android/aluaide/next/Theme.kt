package com.android.aluaide.next

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/**
 * Material 3 主题入口。
 *
 * 若当前 Context 能解析到 [FusionPalette]（打包态全局调色板，或编辑器“运行项目”页面的
 * 页面级调色板），则用调色板生成 ColorScheme；否则沿用 Material 3 默认浅/深配色，
 * 保证编辑器自身界面不受项目主题影响。
 */
@Composable
fun FusionNextTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    val palette = FusionPalette.resolve(LocalContext.current)
    val dark = when {
        palette == null -> darkTheme
        palette.useOwnNightMode -> palette.nightMode
        else -> darkTheme
    }
    MaterialTheme(
        colorScheme = palette?.toColorScheme(dark)
            ?: if (dark) darkColorScheme() else lightColorScheme(),
        content = content
    )
}
