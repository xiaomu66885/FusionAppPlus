package com.android.aluaide.next

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.core.view.WindowCompat
import org.json.JSONObject
import java.io.File
import java.util.WeakHashMap

/**
 * 运行时调色板：从项目 theme 目录下的 json 解析出的进程级（打包态）/ 页面级（编辑器运行页）颜色集合。
 *
 * - 打包后的应用由 FusionApplication 调用 [loadFromAssets] + [setGlobal]，全局生效；
 * - FA 编辑器里只有“运行项目”打开的 Lua 运行页通过 [loadFromProjectDir] + [attach]
 *   挂到该 Activity 上，只影响该页面，编辑器自身界面不受影响。
 *
 * 兼容旧主题 JSON（colorAccent / windowBackground / textColorPrimary 等），
 * 缺失的语义色按 Material 3 规则自动派生；支持可选 dark 块与 tokens 显式覆盖。
 */
class FusionPalette private constructor(
    val nightMode: Boolean,
    val statusBarDark: Boolean,
    private val light: Tokens,
    private val dark: Tokens
) {
    /** 仅编辑器运行页使用：页面自身按项目主题的 nightMode 决定深浅，不受编辑器全局夜间模式影响。 */
    var useOwnNightMode: Boolean = false
        internal set

    data class Tokens(
        val primary: Int,
        val onPrimary: Int,
        val primaryContainer: Int,
        val onPrimaryContainer: Int,
        val secondary: Int,
        val onSecondary: Int,
        val secondaryContainer: Int,
        val onSecondaryContainer: Int,
        val tertiary: Int,
        val onTertiary: Int,
        val surface: Int,
        val onSurface: Int,
        val surfaceVariant: Int,
        val onSurfaceVariant: Int,
        val surfaceContainerLowest: Int,
        val surfaceContainerLow: Int,
        val surfaceContainer: Int,
        val surfaceContainerHigh: Int,
        val surfaceContainerHighest: Int,
        val surfaceBright: Int,
        val surfaceDim: Int,
        val inverseSurface: Int,
        val inverseOnSurface: Int,
        val outline: Int,
        val outlineVariant: Int,
        val error: Int,
        val onError: Int,
        val errorContainer: Int,
        val onErrorContainer: Int,
        val scrim: Int,
        val isDark: Boolean
    )

    fun tokens(darkMode: Boolean): Tokens = if (darkMode) dark else light

    /** 当前生效的深浅模式对应的 tokens：运行页按项目 nightMode，打包态按系统/应用夜间模式。 */
    fun currentTokens(context: Context): Tokens =
        tokens(if (useOwnNightMode) nightMode else isNightActive(context))

    fun toColorScheme(dark: Boolean): ColorScheme {
        val t = tokens(dark)
        val base = if (dark) darkColorScheme() else lightColorScheme()
        return base.copy(
            primary = ComposeColor(t.primary),
            onPrimary = ComposeColor(t.onPrimary),
            primaryContainer = ComposeColor(t.primaryContainer),
            onPrimaryContainer = ComposeColor(t.onPrimaryContainer),
            secondary = ComposeColor(t.secondary),
            onSecondary = ComposeColor(t.onSecondary),
            secondaryContainer = ComposeColor(t.secondaryContainer),
            onSecondaryContainer = ComposeColor(t.onSecondaryContainer),
            tertiary = ComposeColor(t.tertiary),
            onTertiary = ComposeColor(t.onTertiary),
            background = ComposeColor(t.surface),
            onBackground = ComposeColor(t.onSurface),
            surface = ComposeColor(t.surface),
            onSurface = ComposeColor(t.onSurface),
            surfaceVariant = ComposeColor(t.surfaceVariant),
            onSurfaceVariant = ComposeColor(t.onSurfaceVariant),
            surfaceTint = ComposeColor(t.primary),
            inverseSurface = ComposeColor(t.inverseSurface),
            inverseOnSurface = ComposeColor(t.inverseOnSurface),
            error = ComposeColor(t.error),
            onError = ComposeColor(t.onError),
            errorContainer = ComposeColor(t.errorContainer),
            onErrorContainer = ComposeColor(t.onErrorContainer),
            outline = ComposeColor(t.outline),
            outlineVariant = ComposeColor(t.outlineVariant),
            scrim = ComposeColor(t.scrim),
            surfaceBright = ComposeColor(t.surfaceBright),
            surfaceDim = ComposeColor(t.surfaceDim),
            surfaceContainer = ComposeColor(t.surfaceContainer),
            surfaceContainerHigh = ComposeColor(t.surfaceContainerHigh),
            surfaceContainerHighest = ComposeColor(t.surfaceContainerHighest),
            surfaceContainerLow = ComposeColor(t.surfaceContainerLow),
            surfaceContainerLowest = ComposeColor(t.surfaceContainerLowest)
        )
    }

    // ------------------------------------------------------------------ 数据读取

    private data class Raw(
        val primary: String? = null,
        val surface: String? = null,
        val onSurface: String? = null,
        val onSurfaceVariant: String? = null,
        val surfaceVariant: String? = null,
        val secondary: String? = null
    )

    companion object {
        @Volatile
        private var global: FusionPalette? = null
        private val scoped = WeakHashMap<Activity, FusionPalette>()

        @JvmStatic
        fun setGlobal(palette: FusionPalette?) {
            global = palette
        }

        @JvmStatic
        fun global(): FusionPalette? = global

        @JvmStatic
        fun attach(activity: Activity, palette: FusionPalette) {
            palette.useOwnNightMode = true
            synchronized(scoped) { scoped[activity] = palette }
        }

        @JvmStatic
        fun detach(activity: Activity) {
            synchronized(scoped) { scoped.remove(activity) }
        }

        /** 按 Context 所属 Activity 取页面级调色板，取不到时回退到全局调色板。 */
        @JvmStatic
        fun resolve(context: Context?): FusionPalette? {
            val activity = findActivity(context)
            if (activity != null) {
                val p = synchronized(scoped) { scoped[activity] }
                if (p != null) return p
            }
            return global
        }

        /** 打包态：assets/app.json → assets/theme/&lt;theme&gt;.json */
        @JvmStatic
        fun loadFromAssets(context: Context): FusionPalette? {
            return try {
                val appJson = context.assets.open("app.json").bufferedReader().use { it.readText() }
                val themeName = JSONObject(appJson).optString("theme").ifBlank { "Default_Light.json" }
                val json = context.assets.open("theme/$themeName").bufferedReader().use { it.readText() }
                parse(json)
            } catch (t: Throwable) {
                t.printStackTrace()
                null
            }
        }

        /** 编辑器运行页：项目目录/app.json → 项目目录/theme/<theme>.json */
        @JvmStatic
        fun loadFromProjectDir(dir: File?): FusionPalette? {
            if (dir == null) return null
            return try {
                val appFile = File(dir, "app.json")
                val themeName = if (appFile.isFile) {
                    try {
                        JSONObject(appFile.readText()).optString("theme").ifBlank { "Default_Light.json" }
                    } catch (_: Throwable) {
                        "Default_Light.json"
                    }
                } else {
                    "Default_Light.json"
                }
                val themeDirs = listOf(File(dir, "theme"), File(dir, "assets/theme"))
                var themeFile: File? = null
                for (td in themeDirs) {
                    val f = File(td, themeName)
                    if (f.isFile) {
                        themeFile = f
                        break
                    }
                }
                if (themeFile == null) {
                    // 主题文件缺失或改名时退回默认主题 / 目录下任意一个主题 json
                    for (td in themeDirs) {
                        val def = File(td, "Default_Light.json")
                        if (def.isFile) {
                            themeFile = def
                            break
                        }
                        val any = td.listFiles { f -> f.isFile && f.name.endsWith(".json") }?.firstOrNull()
                        if (any != null) {
                            themeFile = any
                            break
                        }
                    }
                }
                if (themeFile == null) return null
                parse(themeFile.readText())
            } catch (t: Throwable) {
                t.printStackTrace()
                null
            }
        }

        @JvmStatic
        fun parse(json: String): FusionPalette {
            val root = JSONObject(json)
            val night = root.optBoolean("nightMode", false)
            val statusDark = root.optBoolean("statusBarDark", !night)
            val lightRaw = readRaw(root)
            val darkObj = root.optJSONObject("dark")
            val rawDark = readRaw(darkObj ?: JSONObject())
            // 深色块没有写强调色 / 次要色时沿用浅色定义，表面与文字仍用深色默认
            val darkRaw = rawDark.copy(
                primary = rawDark.primary ?: lightRaw.primary,
                secondary = rawDark.secondary ?: lightRaw.secondary,
                surfaceVariant = rawDark.surfaceVariant ?: lightRaw.surfaceVariant
            )
            val light = buildTokens(lightRaw, false, root.optJSONObject("tokens"))
            val dark = buildTokens(darkRaw, true, darkObj?.optJSONObject("tokens"))
            return FusionPalette(night, statusDark, light, dark)
        }

        @JvmStatic
        fun applyWindow(activity: Activity, palette: FusionPalette) {
            try {
                val dark = if (palette.useOwnNightMode) palette.nightMode else isNightActive(activity)
                val t = palette.tokens(dark)
                val window = activity.window ?: return
                window.setBackgroundDrawable(ColorDrawable(t.surface))
                @Suppress("DEPRECATION")
                window.statusBarColor = t.surface
                @Suppress("DEPRECATION")
                window.navigationBarColor = t.surface
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.isAppearanceLightStatusBars = !dark && palette.statusBarDark
                controller.isAppearanceLightNavigationBars = !dark
            } catch (t: Throwable) {
                t.printStackTrace()
            }
        }

        private fun findActivity(context: Context?): Activity? {
            var cur: Context? = context
            while (cur is ContextWrapper) {
                if (cur is Activity) return cur
                cur = cur.baseContext
            }
            return cur as? Activity
        }

        private fun isNightActive(context: Context): Boolean {
            when (AppCompatDelegate.getDefaultNightMode()) {
                AppCompatDelegate.MODE_NIGHT_YES -> return true
                AppCompatDelegate.MODE_NIGHT_NO -> return false
            }
            val mode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
            return mode == Configuration.UI_MODE_NIGHT_YES
        }

        private fun JSONObject.colorOrNull(key: String): String? {
            if (!has(key) || isNull(key)) return null
            val v = optString(key)
            return v.takeIf { it.isNotBlank() }
        }

        private fun readRaw(src: JSONObject): Raw {
            val colors = src.optJSONObject("colors")
            val toolbar = src.optJSONObject("toolbarStyle")
            val indicator = src.optJSONObject("indicatorStyle")
            val primary = colors?.colorOrNull("colorAccent")
                ?: colors?.colorOrNull("primary")
                ?: indicator?.colorOrNull("titleSelectedColor")
                ?: indicator?.optJSONArray("lineColors")?.optString(0)?.takeIf { it.isNotBlank() }
                ?: src.colorOrNull("colorAccent")
            val surface = colors?.colorOrNull("windowBackground")
                ?: colors?.colorOrNull("colorPrimary")
                ?: src.colorOrNull("windowBackground")
            val onSurface = colors?.colorOrNull("textColorPrimary")
                ?: src.colorOrNull("textColorPrimary")
            val onSurfaceVariant = colors?.colorOrNull("textColorSecondary")
                ?: src.colorOrNull("textColorSecondary")
            val surfaceVariant = toolbar?.colorOrNull("searchBarBackgroundColor")
            // 注意：旧主题里的 indicatorStyle.lineColors 是页面 Tab 下划线的一组装饰色，
            // 直接拿来当 secondary 会让 progress 轨道、Chip 容器等 secondaryContainer 变成
            // 与主色毫不相干的颜色（例如黄色）。这里不再采用，secondary 改由主色派生。
            val secondary: String? = null
            return Raw(primary, surface, onSurface, onSurfaceVariant, surfaceVariant, secondary)
        }

        private fun buildTokens(raw: Raw, dark: Boolean, explicit: JSONObject?): Tokens {
            val defaultPrimary = if (dark) 0xFFD0BCFF.toInt() else 0xFF6750A4.toInt()
            val defaultSurface = if (dark) 0xFF1C1B1F.toInt() else 0xFFFFFBFE.toInt()
            val defaultOnSurface = if (dark) 0xFFE6E1E5.toInt() else 0xFF1C1B1F.toInt()
            val defaultOnSurfaceVariant = if (dark) 0xFFCAC4D0.toInt() else 0xFF49454F.toInt()
            val defaultSurfaceVariant = if (dark) 0xFF49454F.toInt() else 0xFFE7E0EC.toInt()
            val defaultError = if (dark) 0xFFF2B8B5.toInt() else 0xFFB3261E.toInt()
            val defaultErrorContainer = if (dark) 0xFF8C1D18.toInt() else 0xFFF9DEDC.toInt()

            val primary = parseColor(raw.primary, defaultPrimary)
            val surface = parseColor(raw.surface, defaultSurface)
            val onSurface = parseColor(raw.onSurface, defaultOnSurface)
            val onSurfaceVariant = parseColor(raw.onSurfaceVariant, defaultOnSurfaceVariant)
            val surfaceVariant = parseColor(raw.surfaceVariant, defaultSurfaceVariant)
            val secondary = parseColor(raw.secondary, mix(primary, onSurface, 0.42f))
            val error = defaultError

            val onPrimary = contrastColor(primary)
            val onSecondary = contrastColor(secondary)
            val primaryContainer = mix(surface, primary, if (dark) 0.32f else 0.18f)
            val secondaryContainer = mix(surface, secondary, if (dark) 0.28f else 0.16f)
            val onPrimaryContainer = contrastColor(primaryContainer)
            val onSecondaryContainer = contrastColor(secondaryContainer)
            val onError = contrastColor(error)
            val onErrorContainer = contrastColor(defaultErrorContainer)

            var tokens = Tokens(
                primary = primary,
                onPrimary = onPrimary,
                primaryContainer = primaryContainer,
                onPrimaryContainer = onPrimaryContainer,
                secondary = secondary,
                onSecondary = onSecondary,
                secondaryContainer = secondaryContainer,
                onSecondaryContainer = onSecondaryContainer,
                tertiary = secondary,
                onTertiary = onSecondary,
                surface = surface,
                onSurface = onSurface,
                surfaceVariant = surfaceVariant,
                onSurfaceVariant = onSurfaceVariant,
                surfaceContainerLowest = surface,
                surfaceContainerLow = mix(surface, primary, if (dark) 0.06f else 0.03f),
                surfaceContainer = mix(surface, primary, if (dark) 0.10f else 0.06f),
                surfaceContainerHigh = mix(surface, primary, if (dark) 0.14f else 0.09f),
                surfaceContainerHighest = mix(surface, primary, if (dark) 0.17f else 0.11f),
                surfaceBright = if (dark) mix(surface, onSurface, 0.08f) else surface,
                surfaceDim = if (dark) surface else mix(surface, onSurface, 0.10f),
                inverseSurface = if (dark) mix(onSurface, surface, 0.10f) else 0xFF313033.toInt(),
                inverseOnSurface = if (dark) 0xFF313033.toInt() else 0xFFF4EFF4.toInt(),
                outline = mix(surface, onSurface, if (dark) 0.55f else 0.45f),
                outlineVariant = mix(surface, onSurface, if (dark) 0.25f else 0.20f),
                error = error,
                onError = onError,
                errorContainer = defaultErrorContainer,
                onErrorContainer = onErrorContainer,
                scrim = 0xFF000000.toInt(),
                isDark = dark
            )
            if (explicit != null) tokens = applyExplicit(tokens, explicit)
            return tokens
        }

        private fun applyExplicit(t: Tokens, o: JSONObject): Tokens {
            fun c(key: String, fallback: Int): Int = parseColor(o.colorOrNull(key), fallback)
            return t.copy(
                primary = c("primary", t.primary),
                onPrimary = c("onPrimary", t.onPrimary),
                primaryContainer = c("primaryContainer", t.primaryContainer),
                onPrimaryContainer = c("onPrimaryContainer", t.onPrimaryContainer),
                secondary = c("secondary", t.secondary),
                onSecondary = c("onSecondary", t.onSecondary),
                secondaryContainer = c("secondaryContainer", t.secondaryContainer),
                onSecondaryContainer = c("onSecondaryContainer", t.onSecondaryContainer),
                tertiary = c("tertiary", t.tertiary),
                onTertiary = c("onTertiary", t.onTertiary),
                surface = c("surface", t.surface),
                onSurface = c("onSurface", t.onSurface),
                surfaceVariant = c("surfaceVariant", t.surfaceVariant),
                onSurfaceVariant = c("onSurfaceVariant", t.onSurfaceVariant),
                surfaceContainerLowest = c("surfaceContainerLowest", t.surfaceContainerLowest),
                surfaceContainerLow = c("surfaceContainerLow", t.surfaceContainerLow),
                surfaceContainer = c("surfaceContainer", t.surfaceContainer),
                surfaceContainerHigh = c("surfaceContainerHigh", t.surfaceContainerHigh),
                surfaceContainerHighest = c("surfaceContainerHighest", t.surfaceContainerHighest),
                surfaceBright = c("surfaceBright", t.surfaceBright),
                surfaceDim = c("surfaceDim", t.surfaceDim),
                inverseSurface = c("inverseSurface", t.inverseSurface),
                inverseOnSurface = c("inverseOnSurface", t.inverseOnSurface),
                outline = c("outline", t.outline),
                outlineVariant = c("outlineVariant", t.outlineVariant),
                error = c("error", t.error),
                onError = c("onError", t.onError),
                errorContainer = c("errorContainer", t.errorContainer),
                onErrorContainer = c("onErrorContainer", t.onErrorContainer),
                scrim = c("scrim", t.scrim)
            )
        }

        private fun parseColor(value: String?, fallback: Int): Int {
            if (value.isNullOrBlank()) return fallback
            return try {
                Color.parseColor(value.trim())
            } catch (_: Throwable) {
                fallback
            }
        }

        /** 线性混合：surface 占 (1-ratio)，accent 占 ratio。 */
        private fun mix(surface: Int, accent: Int, ratio: Float): Int {
            val r = ratio.coerceIn(0f, 1f)
            fun ch(s: Int, a: Int) = (s * (1f - r) + a * r).toInt().coerceIn(0, 255)
            return Color.argb(
                255,
                ch(Color.red(surface), Color.red(accent)),
                ch(Color.green(surface), Color.green(accent)),
                ch(Color.blue(surface), Color.blue(accent))
            )
        }

        private fun contrastColor(color: Int): Int {
            val lum = (0.299f * Color.red(color) + 0.587f * Color.green(color) + 0.114f * Color.blue(color)) / 255f
            return if (lum > 0.58f) 0xFF1C1B1F.toInt() else 0xFFFFFFFF.toInt()
        }
    }
}
