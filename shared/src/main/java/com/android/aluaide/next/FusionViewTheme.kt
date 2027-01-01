package com.android.aluaide.next

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.ContextWrapper
import android.content.res.ColorStateList
import android.content.res.Resources
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.ShapeDrawable
import android.os.Build
import android.util.AttributeSet
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.AbsSeekBar
import android.widget.CheckedTextView
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.appcompat.widget.Toolbar
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.navigation.NavigationBarView
import com.google.android.material.navigation.NavigationView
import com.google.android.material.progressindicator.BaseProgressIndicator
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.slider.RangeSlider
import com.google.android.material.slider.Slider
import com.google.android.material.tabs.TabLayout
import com.google.android.material.textfield.TextInputLayout
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/**
 * 运行时 View 换肤：把模板 Material3 基线配色映射到 [FusionPalette]。
 *
 * View 组件的颜色在 xml/style 解析时就固化了（`?attr/colorPrimary` 等），
 * 运行时改不了 Theme 属性。这里做三件事：
 * 1. 页面挂载后按「所属 Activity 的调色板 + Activity 主题」遍历视图树，读取控件当前颜色，
 *    只有仍等于模板基线色的才替换为调色板语义色；布局/代码里显式写死的其他颜色保持不变；
 * 2. 包装 Activity 的 LayoutInflater.Factory2，拦截所有由该 inflater（及其 clone）
 *    创建的视图（包括 MaterialAlertDialog、BottomSheetDialog、PopupWindow 等独立窗口）；
 * 3. 监听 ViewGroup 子 View 添加与 View attach，覆盖 Lua `loadlayout` 直接 new 出来的
 *    控件、RecyclerView / ViewPager 动态项；同时处理背景 Drawable（对话框圆角底板等）。
 *
 * 注意：调色板与基线主题必须由页面（Activity）统一提供，不能按单个 View 的
 * `v.context` 去取——Material 组件内部会把 context 包成 `ContextThemeWrapper`
 * （ThemeOverlay），其 theme 缺少完整 M3 语义色、可能导致映射表为空。
 */
object FusionViewTheme {

    private class RootInfo(
        val palette: FusionPalette,
        val tokens: FusionPalette.Tokens,
        val theme: Resources.Theme,
        val colors: HashMap<Int, Int>
    )

    private val hooked = WeakHashMap<View, Boolean>()
    private val pendingRoots = WeakHashMap<View, Boolean>()
    private val scannedRoots = WeakHashMap<View, Boolean>()
    private val viewInfoMap = WeakHashMap<View, RootInfo>()
    private val rootInfoMap = WeakHashMap<View, RootInfo>()
    private val activityInfoMap = WeakHashMap<Activity, RootInfo>()
    private val themeMaps = WeakHashMap<Resources.Theme, ThemeMap>()
    private val layoutHooked = WeakHashMap<View, Boolean>()

    @Volatile
    private var sweeping = false

    private class ThemeMap(val tokens: FusionPalette.Tokens, val colors: HashMap<Int, Int>)

    private val PROBE_STATES: Array<IntArray> = arrayOf(
        intArrayOf(android.R.attr.state_enabled, android.R.attr.state_checked),
        intArrayOf(android.R.attr.state_enabled, android.R.attr.state_selected),
        intArrayOf(android.R.attr.state_enabled, android.R.attr.state_activated),
        intArrayOf(android.R.attr.state_enabled, android.R.attr.state_pressed),
        intArrayOf(android.R.attr.state_enabled, android.R.attr.state_focused),
        intArrayOf(android.R.attr.state_enabled, android.R.attr.state_hovered),
        intArrayOf(android.R.attr.state_enabled),
        intArrayOf(android.R.attr.state_checked),
        intArrayOf(android.R.attr.state_selected),
        intArrayOf(android.R.attr.state_activated),
        intArrayOf(android.R.attr.state_focused),
        intArrayOf(android.R.attr.state_pressed),
        intArrayOf(android.R.attr.state_hovered),
        intArrayOf(-android.R.attr.state_enabled),
        intArrayOf()
    )

    private val hierarchyListenerField: java.lang.reflect.Field? by lazy {
        try {
            ViewGroup::class.java.getDeclaredField("mOnHierarchyChangeListener").apply { isAccessible = true }
        } catch (_: Throwable) {
            null
        }
    }

    private val tabIndicatorColorField: java.lang.reflect.Field? by lazy {
        try {
            TabLayout::class.java.getDeclaredField("tabSelectedIndicatorColor").apply { isAccessible = true }
        } catch (_: Throwable) {
            null
        }
    }

    private val cursorDrawableField: java.lang.reflect.Field? by lazy {
        try {
            TextView::class.java.getDeclaredField("mCursorDrawable").apply { isAccessible = true }
        } catch (_: Throwable) {
            null
        }
    }

    // ------------------------------------------------------------------ 对外入口

    /** 给页面挂载换肤：安装 inflater 拦截 + 处理当前已有视图树 + 监听后续变化。 */
    @JvmStatic
    @JvmOverloads
    fun attach(activity: Activity, root: View? = null) {
        try {
            installInflater(activity)
        } catch (t: Throwable) {
            t.printStackTrace()
        }
        try {
            val palette = FusionPalette.resolve(activity) ?: FusionPalette.global() ?: return
            val info = newInfo(palette, activity, activity)
            activityInfoMap[activity] = info
            val target = root ?: activity.window?.decorView ?: return
            rootInfoMap[target] = info
            applyTree(target, info)
            markScanned(target)
            scheduleRoot(target, info)
            installLayoutSweep(activity, target)
        } catch (t: Throwable) {
            t.printStackTrace()
        }
    }

    /**
     * 强制用当前调色板重新扫一遍视图树。
     * 用于运行页 Lua 脚本执行完毕、延迟 inflate 的页面加入 ViewPager 等时机。
     */
    @JvmStatic
    fun refresh(activity: Activity) {
        try {
            val palette = FusionPalette.resolve(activity) ?: FusionPalette.global() ?: return
            val info = newInfo(palette, activity, activity)
            activityInfoMap[activity] = info
            val decor = activity.window?.decorView ?: return
            rootInfoMap[decor] = info
            installLayoutSweep(activity, decor)
            sweep(activity, decor, info)
            decor.post {
                try {
                    sweep(activity, decor, activityInfoMap[activity] ?: info)
                } catch (_: Throwable) {
                }
            }
            decor.postDelayed({
                try {
                    sweep(activity, decor, activityInfoMap[activity] ?: info)
                } catch (_: Throwable) {
                }
            }, 160L)
        } catch (t: Throwable) {
            t.printStackTrace()
        }
    }

    /**
     * 挂一个全局布局监听：只要页面布局发生变化（例如 ViewPager 延迟添加页视图、
     * Fragment / RecyclerView 动态项、Lua loadlayout 后 setAdapter），就补扫一遍。
     * 颜色映射是幂等的（只替换仍等于基线主题色的颜色），重复扫描不会产生副作用。
     */
    private fun installLayoutSweep(activity: Activity, anchor: View) {
        try {
            val decor = activity.window?.decorView ?: anchor
            synchronized(layoutHooked) {
                if (layoutHooked.containsKey(decor)) return
                layoutHooked[decor] = true
            }
            decor.viewTreeObserver.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
                override fun onGlobalLayout() {
                    try {
                        val info = activityInfoMap[activity] ?: return
                        if (activity.window?.decorView === decor) {
                            sweep(activity, decor, info)
                        }
                    } catch (_: Throwable) {
                    }
                }
            })
        } catch (_: Throwable) {
        }
    }

    private fun sweep(activity: Activity, decor: View, info: RootInfo) {
        if (sweeping) return
        sweeping = true
        try {
            rootInfoMap[decor] = info
            applyTree(decor, info)
            markScanned(decor)
        } catch (_: Throwable) {
        } finally {
            sweeping = false
        }
    }

    /** 给任意 Dialog 换肤（MaterialAlertDialog / AppCompat AlertDialog / 自定义 Dialog）。 */
    @JvmStatic
    fun applyDialog(dialog: Dialog?) {
        try {
            if (dialog == null) return
            val decor = dialog.window?.decorView ?: return
            val ctx = dialog.context ?: decor.context
            val palette = FusionPalette.resolve(ctx)
                ?: FusionPalette.resolve(decor.context)
                ?: FusionPalette.global()
                ?: return
            val activity = findActivity(ctx) ?: findActivity(decor.context)
            val info = newInfo(palette, activity ?: ctx, activity)
            rootInfoMap[decor] = info
            applyTree(decor, info)
            markScanned(decor)
            scheduleRoot(decor, info)
            if (activity != null) installLayoutSweep(activity, decor)
        } catch (t: Throwable) {
            t.printStackTrace()
        }
    }

    // ------------------------------------------------------------------ inflater 拦截

    private fun installInflater(activity: Activity) {
        val list = ArrayList<LayoutInflater>(3)
        try {
            activity.layoutInflater?.let { list.add(it) }
        } catch (_: Throwable) {
        }
        try {
            activity.window?.layoutInflater?.let { list.add(it) }
        } catch (_: Throwable) {
        }
        try {
            LayoutInflater.from(activity)?.let { list.add(it) }
        } catch (_: Throwable) {
        }
        for (inflater in list) {
            try {
                installFactory(inflater, activity)
            } catch (_: Throwable) {
            }
        }
    }

    private fun installFactory(inflater: LayoutInflater, activity: Activity) {
        if (inflater.factory2 is FusionFactory) return
        val field = LayoutInflater::class.java.getDeclaredField("mFactory2")
        field.isAccessible = true
        val oldF2 = field.get(inflater) as? LayoutInflater.Factory2
        if (oldF2 is FusionFactory) return
        val oldF = inflater.factory
        field.set(inflater, FusionFactory(WeakReference(activity), oldF2, oldF))
    }

    /** 代理原 AppCompat Factory2，同时拦截所有经此 inflater（及其 clone）创建的 View。 */
    private class FusionFactory(
        private val activityRef: WeakReference<Activity>,
        private val delegate2: LayoutInflater.Factory2?,
        private val delegate: LayoutInflater.Factory?
    ) : LayoutInflater.Factory2 {

        override fun onCreateView(
            parent: View?,
            name: String,
            context: Context,
            attrs: AttributeSet
        ): View? {
            val v = if (delegate2 != null) {
                delegate2.onCreateView(parent, name, context, attrs)
            } else {
                delegate?.onCreateView(name, context, attrs)
            }
            if (v != null) onCreated(v)
            return v
        }

        override fun onCreateView(name: String, context: Context, attrs: AttributeSet): View? {
            val v = if (delegate2 != null) {
                delegate2.onCreateView(name, context, attrs)
            } else {
                delegate?.onCreateView(name, context, attrs)
            }
            if (v != null) onCreated(v)
            return v
        }

        private fun onCreated(v: View) {
            try {
                val activity = activityRef.get() ?: return
                val info = activityInfo(activity) ?: return
                viewInfoMap[v] = info
                register(v)
                apply(v, info)
                // 构造函数里自带子 View 的自定义控件：把已有子树也处理掉
                if (v is ViewGroup && v.childCount > 0) {
                    var i = 0
                    while (i < v.childCount) {
                        try {
                            applyTree(v.getChildAt(i), info)
                        } catch (_: Throwable) {
                        }
                        i++
                    }
                }
            } catch (_: Throwable) {
            }
        }
    }

    // ------------------------------------------------------------------ 调色板 / 主题归属

    private fun newInfo(palette: FusionPalette, context: Context, activity: Activity?): RootInfo {
        val tokens = palette.currentTokens(context)
        val theme = try {
            activity?.theme ?: context.theme
        } catch (_: Throwable) {
            context.theme
        }
        return RootInfo(palette, tokens, theme, mapFor(theme, tokens))
    }

    private fun activityInfo(activity: Activity): RootInfo? {
        activityInfoMap[activity]?.let { return it }
        val palette = FusionPalette.resolve(activity) ?: FusionPalette.global() ?: return null
        val info = newInfo(palette, activity, activity)
        activityInfoMap[activity] = info
        return info
    }

    /** 以页面（Activity）为准取调色板 / 基线主题；找不到 Activity 时再退回 View 自身 context。 */
    private fun infoForView(v: View): RootInfo? {
        viewInfoMap[v]?.let { return it }
        rootInfoMap[v]?.let { return it }
        try {
            val top = v.rootView
            if (top != null) rootInfoMap[top]?.let { return it }
        } catch (_: Throwable) {
        }
        val ctx = v.context ?: return null
        val activity = findActivity(ctx)
        val palette = (activity?.let { activityInfo(it)?.palette } ?: FusionPalette.resolve(ctx) ?: FusionPalette.global())
            ?: return null
        return newInfo(palette, activity ?: ctx, activity)
    }

    private fun findActivity(context: Context?): Activity? {
        var cur: Context? = context
        while (cur is ContextWrapper) {
            if (cur is Activity) return cur
            cur = cur.baseContext
        }
        return cur as? Activity
    }

    // ------------------------------------------------------------------ 视图树遍历 / 监听

    private fun applyTree(v: View, info: RootInfo) {
        viewInfoMap[v] = info
        apply(v, info)
        register(v)
        if (v is ViewGroup) {
            var i = 0
            while (i < v.childCount) {
                try {
                    applyTree(v.getChildAt(i), info)
                } catch (_: Throwable) {
                }
                i++
            }
        }
    }

    private fun register(v: View) {
        synchronized(hooked) {
            if (hooked.containsKey(v)) return
            hooked[v] = true
        }
        try {
            v.addOnAttachStateChangeListener(AttachWatcher)
        } catch (_: Throwable) {
        }
        if (v is ViewGroup) {
            try {
                val field = hierarchyListenerField ?: return
                val old = field.get(v) as? ViewGroup.OnHierarchyChangeListener
                if (old is HierarchyWatcher) return
                v.setOnHierarchyChangeListener(HierarchyWatcher(old))
            } catch (_: Throwable) {
                // 拿不到原 listener（例如 FragmentContainerView）时不强行覆盖
            }
        }
    }

    private class HierarchyWatcher(
        private val delegate: ViewGroup.OnHierarchyChangeListener?
    ) : ViewGroup.OnHierarchyChangeListener {
        override fun onChildViewAdded(parent: View, child: View) {
            try {
                delegate?.onChildViewAdded(parent, child)
            } catch (_: Throwable) {
            }
            try {
                val info = viewInfoMap[parent] ?: infoForView(parent)
                if (info != null) {
                    viewInfoMap[parent] = info
                    applyTree(child, info)
                    scheduleRoot(child, info)
                }
            } catch (_: Throwable) {
            }
        }

        override fun onChildViewRemoved(parent: View, child: View) {
            try {
                delegate?.onChildViewRemoved(parent, child)
            } catch (_: Throwable) {
            }
        }
    }

    private object AttachWatcher : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) {
            try {
                val info = infoForView(v) ?: return
                viewInfoMap[v] = info
                apply(v, info)
                scheduleRoot(v, info)
            } catch (_: Throwable) {
            }
        }

        override fun onViewDetachedFromWindow(v: View) {
        }
    }

    private fun markScanned(root: View) {
        synchronized(scannedRoots) { scannedRoots[root] = true }
    }

    private fun isScanned(root: View): Boolean {
        synchronized(scannedRoots) { return scannedRoots.containsKey(root) }
    }

    /** 合并同一窗口的多次整树补扫；新加入 / attach 的子树都会触发一次。 */
    private fun scheduleRoot(v: View, info: RootInfo) {
        var top: View = v
        try {
            v.rootView?.let { top = it }
        } catch (_: Throwable) {
        }
        var guard = 0
        while (guard < 128) {
            val p = top.parent
            if (p is View) {
                top = p
                guard++
            } else {
                break
            }
        }
        synchronized(pendingRoots) {
            if (pendingRoots.containsKey(top)) return
            pendingRoots[top] = true
        }
        top.post(Runnable {
            synchronized(pendingRoots) { pendingRoots.remove(top) }
            try {
                val root = top.rootView ?: top
                if (FusionPalette.resolve(root.context) == null && FusionPalette.global() == null) return@Runnable
                val info2 = rootInfoMap[root] ?: viewInfoMap[root] ?: info
                applyTree(root, info2)
                markScanned(root)
            } catch (_: Throwable) {
            }
        })
    }

    // ------------------------------------------------------------------ 基线色映射

    private fun resolveColor(theme: Resources.Theme, attr: Int): Int? {
        return try {
            val tv = TypedValue()
            if (!theme.resolveAttribute(attr, tv, true)) return null
            when {
                tv.type >= TypedValue.TYPE_FIRST_COLOR_INT && tv.type <= TypedValue.TYPE_LAST_COLOR_INT -> tv.data
                tv.resourceId != 0 -> {
                    val res = theme.resources
                    val id = tv.resourceId
                    val tv2 = TypedValue()
                    try {
                        res.getValue(id, tv2, true)
                    } catch (_: Throwable) {
                    }
                    if (tv2.type >= TypedValue.TYPE_FIRST_COLOR_INT &&
                        tv2.type <= TypedValue.TYPE_LAST_COLOR_INT
                    ) {
                        tv2.data
                    } else {
                        try {
                            res.getColorStateList(id, theme).defaultColor
                        } catch (_: Throwable) {
                            try {
                                res.getColor(id, theme)
                            } catch (_: Throwable) {
                                null
                            }
                        }
                    }
                }
                tv.type == TypedValue.TYPE_STRING && tv.data != 0 -> tv.data
                else -> null
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun mapFor(theme: Resources.Theme, tokens: FusionPalette.Tokens): HashMap<Int, Int> {
        synchronized(themeMaps) {
            val cur = themeMaps[theme]
            if (cur != null && cur.tokens == tokens) return cur.colors
            val map = buildMap(theme, tokens)
            themeMaps[theme] = ThemeMap(tokens, map)
            return map
        }
    }

    private fun buildMap(theme: Resources.Theme, t: FusionPalette.Tokens): HashMap<Int, Int> {
        val map = HashMap<Int, Int>()
        fun put(attr: Int, target: Int) {
            val base = resolveColor(theme, attr) ?: return
            map[base and 0xFFFFFF] = target and 0xFFFFFF
        }

        // Material3 语义色
        put(com.google.android.material.R.attr.colorPrimary, t.primary)
        put(com.google.android.material.R.attr.colorOnPrimary, t.onPrimary)
        put(com.google.android.material.R.attr.colorPrimaryContainer, t.primaryContainer)
        put(com.google.android.material.R.attr.colorOnPrimaryContainer, t.onPrimaryContainer)
        put(com.google.android.material.R.attr.colorSecondary, t.secondary)
        put(com.google.android.material.R.attr.colorOnSecondary, t.onSecondary)
        put(com.google.android.material.R.attr.colorSecondaryContainer, t.secondaryContainer)
        put(com.google.android.material.R.attr.colorOnSecondaryContainer, t.onSecondaryContainer)
        put(com.google.android.material.R.attr.colorTertiary, t.tertiary)
        put(com.google.android.material.R.attr.colorOnTertiary, t.onTertiary)
        put(com.google.android.material.R.attr.colorSurface, t.surface)
        put(com.google.android.material.R.attr.colorOnSurface, t.onSurface)
        put(com.google.android.material.R.attr.colorSurfaceVariant, t.surfaceVariant)
        put(com.google.android.material.R.attr.colorOnSurfaceVariant, t.onSurfaceVariant)
        put(com.google.android.material.R.attr.colorSurfaceContainerLowest, t.surfaceContainerLowest)
        put(com.google.android.material.R.attr.colorSurfaceContainerLow, t.surfaceContainerLow)
        put(com.google.android.material.R.attr.colorSurfaceContainer, t.surfaceContainer)
        put(com.google.android.material.R.attr.colorSurfaceContainerHigh, t.surfaceContainerHigh)
        put(com.google.android.material.R.attr.colorSurfaceContainerHighest, t.surfaceContainerHighest)
        put(com.google.android.material.R.attr.colorSurfaceBright, t.surfaceBright)
        put(com.google.android.material.R.attr.colorSurfaceDim, t.surfaceDim)
        put(com.google.android.material.R.attr.colorOutline, t.outline)
        put(com.google.android.material.R.attr.colorOutlineVariant, t.outlineVariant)
        put(com.google.android.material.R.attr.colorError, t.error)
        put(com.google.android.material.R.attr.colorOnError, t.onError)
        put(com.google.android.material.R.attr.colorErrorContainer, t.errorContainer)
        put(com.google.android.material.R.attr.colorOnErrorContainer, t.onErrorContainer)
        put(com.google.android.material.R.attr.colorSurfaceInverse, t.inverseSurface)
        put(com.google.android.material.R.attr.colorOnSurfaceInverse, t.inverseOnSurface)

        // Framework 主题属性（原生 AlertDialog、系统控件用 colorAccent / colorControl*）
        // 放在 M3 之后，避免和 M3 主题里同名色值冲突覆盖
        putDefault(map, resolveColor(theme, android.R.attr.colorPrimary), t.primary)
        putDefault(map, resolveColor(theme, android.R.attr.colorAccent), t.primary)
        putDefault(map, resolveColor(theme, android.R.attr.colorControlActivated), t.primary)
        putDefault(map, resolveColor(theme, android.R.attr.colorControlNormal), t.onSurfaceVariant)
        put(android.R.attr.colorBackground, t.surface)
        put(android.R.attr.textColorPrimary, t.onSurface)
        put(android.R.attr.textColorSecondary, t.onSurfaceVariant)
        put(android.R.attr.textColorTertiary, t.onSurfaceVariant)
        put(android.R.attr.textColorHint, t.onSurfaceVariant)
        put(android.R.attr.editTextColor, t.onSurface)
        return map
    }

    private fun putDefault(map: HashMap<Int, Int>, base: Int?, target: Int) {
        if (base == null) return
        val key = base and 0xFFFFFF
        if (!map.containsKey(key)) map[key] = target and 0xFFFFFF
    }

    private fun mapColor(map: HashMap<Int, Int>, color: Int): Int? {
        val target = map[color and 0xFFFFFF] ?: return null
        if (target == (color and 0xFFFFFF)) return null
        return (color and 0xFF000000.toInt()) or target
    }

    private fun mapCsl(map: HashMap<Int, Int>, csl: ColorStateList?): ColorStateList? {
        if (csl == null) return null
        return try {
            if (!csl.isStateful) {
                val mapped = mapColor(map, csl.defaultColor) ?: return null
                return ColorStateList.valueOf(mapped)
            }
            val def = csl.defaultColor
            val out = IntArray(PROBE_STATES.size)
            var changed = false
            for (i in PROBE_STATES.indices) {
                val c = csl.getColorForState(PROBE_STATES[i], def)
                val mapped = mapColor(map, c)
                if (mapped != null) {
                    out[i] = mapped
                    changed = true
                } else {
                    out[i] = c
                }
            }
            if (!changed) null else ColorStateList(PROBE_STATES, out)
        } catch (_: Throwable) {
            null
        }
    }

    // ------------------------------------------------------------------ 具体控件换肤

    private inline fun safe(block: () -> Unit) {
        try {
            block()
        } catch (_: Throwable) {
        }
    }

    private fun apply(v: View, info: RootInfo) {
        val map = info.colors
        val tokens = info.tokens
        val sdk = Build.VERSION.SDK_INT

        // 兜底：某些控件是在 ContextThemeWrapper（ThemeOverlay）里创建的，
        // 其自身主题解析出的默认色可能与 Activity 主题不同。把该主题的基线映射
        // 合并进来，避免同一色系但基线值不同的控件漏换肤。
        safe {
            val viewTheme = v.context?.theme
            if (viewTheme != null && viewTheme !== info.theme) {
                val extra = mapFor(viewTheme, tokens)
                if (extra.isNotEmpty()) {
                    synchronized(info.colors) {
                        for ((base, mapped) in extra) {
                            if (!info.colors.containsKey(base)) info.colors[base] = mapped
                        }
                    }
                }
            }
        }

        // 通用 View 背景着色与背景 Drawable
        safe { mapCsl(map, v.backgroundTintList)?.let { v.backgroundTintList = it } }
        if (sdk >= 23) {
            safe { mapCsl(map, v.foregroundTintList)?.let { v.foregroundTintList = it } }
        }
        safe { applyBackground(map, v) }

        // 每一步都用 safe 隔开：某个组件的某个属性异常不会导致整棵视图树后续换肤中断
        when (v) {
            is Chip -> safe {
                mapCsl(map, v.getChipBackgroundColor())?.let { v.setChipBackgroundColor(it) }
                mapCsl(map, v.getChipStrokeColor())?.let { v.setChipStrokeColor(it) }
                mapCsl(map, v.getRippleColor())?.let { v.setRippleColor(it) }
                mapCsl(map, v.getChipIconTint())?.let { v.setChipIconTint(it) }
                mapCsl(map, v.getCloseIconTint())?.let { v.setCloseIconTint(it) }
                mapCsl(map, v.getCheckedIconTint())?.let { v.setCheckedIconTint(it) }
            }
            is MaterialButton -> safe {
                mapCsl(map, v.getBackgroundTintList())?.let { v.setBackgroundTintList(it) }
                mapCsl(map, v.getRippleColor())?.let { v.setRippleColor(it) }
                mapCsl(map, v.getIconTint())?.let { v.setIconTint(it) }
                mapCsl(map, v.getStrokeColor())?.let { v.setStrokeColor(it) }
            }
            is MaterialCardView -> safe {
                mapCsl(map, v.getCardBackgroundColor())?.let { v.setCardBackgroundColor(it) }
                mapCsl(map, v.getStrokeColorStateList())?.let { v.setStrokeColor(it) }
                mapCsl(map, v.getRippleColor())?.let { v.setRippleColor(it) }
                mapCsl(map, v.getCheckedIconTint())?.let { v.setCheckedIconTint(it) }
                mapCsl(map, v.cardForegroundColor)?.let { v.setCardForegroundColor(it) }
            }
            is TextInputLayout -> safe {
                val curStroke = v.boxStrokeColor
                mapColor(map, curStroke)?.let { mappedStroke ->
                    val focused = (curStroke and 0xFF000000.toInt()) or (tokens.primary and 0xFFFFFF)
                    v.setBoxStrokeColorStateList(
                        ColorStateList(
                            arrayOf(
                                intArrayOf(android.R.attr.state_focused),
                                intArrayOf(android.R.attr.state_hovered),
                                intArrayOf()
                            ),
                            intArrayOf(focused, mappedStroke, mappedStroke)
                        )
                    )
                }
                mapCsl(map, v.getBoxStrokeErrorColor())?.let { v.setBoxStrokeErrorColor(it) }
                mapColor(map, v.boxBackgroundColor)?.let { v.setBoxBackgroundColor(it) }
                mapCsl(map, v.hintTextColor)?.let { v.setHintTextColor(it) }
                mapCsl(map, v.defaultHintTextColor)?.let { v.setDefaultHintTextColor(it) }
                mapCsl(map, v.getCounterTextColor())?.let { v.setCounterTextColor(it) }
                mapCsl(map, v.getCounterOverflowTextColor())?.let { v.setCounterOverflowTextColor(it) }
                mapCsl(map, v.getPrefixTextColor())?.let { v.setPrefixTextColor(it) }
                mapCsl(map, v.getSuffixTextColor())?.let { v.setSuffixTextColor(it) }
                mapCsl(map, v.placeholderTextColor)?.let { v.setPlaceholderTextColor(it) }
                mapColor(map, v.errorCurrentTextColors)?.let { v.setErrorTextColor(ColorStateList.valueOf(it)) }
                mapColor(map, v.helperTextCurrentTextColor)?.let { v.setHelperTextColor(ColorStateList.valueOf(it)) }
                mapCsl(map, v.getCursorColor())?.let { v.setCursorColor(it) }
                mapCsl(map, v.getCursorErrorColor())?.let { v.setCursorErrorColor(it) }
            }
            is androidx.cardview.widget.CardView -> safe {
                mapCsl(map, v.getCardBackgroundColor())?.let { v.setCardBackgroundColor(it) }
            }
            is FloatingActionButton -> safe {
                mapCsl(map, v.getBackgroundTintList())?.let { v.setBackgroundTintList(it) }
                mapCsl(map, v.getSupportImageTintList())?.let { v.setSupportImageTintList(it) }
                mapCsl(map, v.getRippleColorStateList())?.let { v.setRippleColor(it) }
            }
            is TabLayout -> safe {
                mapCsl(map, v.getTabTextColors())?.let { v.setTabTextColors(it) }
                mapCsl(map, v.getTabIconTint())?.let { v.setTabIconTint(it) }
                mapCsl(map, v.getTabRippleColor())?.let { v.setTabRippleColor(it) }
                val f = tabIndicatorColorField
                if (f != null) {
                    mapColor(map, f.getInt(v))?.let { v.setSelectedTabIndicatorColor(it) }
                }
            }
            is NavigationBarView -> safe {
                mapCsl(map, v.getItemIconTintList())?.let { v.setItemIconTintList(it) }
                mapCsl(map, v.getItemTextColor())?.let { v.setItemTextColor(it) }
                mapCsl(map, v.getItemRippleColor())?.let { v.setItemRippleColor(it) }
                mapCsl(map, v.getItemActiveIndicatorColor())?.let { v.setItemActiveIndicatorColor(it) }
            }
            is NavigationView -> safe {
                mapCsl(map, v.getItemIconTintList())?.let { v.setItemIconTintList(it) }
                mapCsl(map, v.getItemTextColor())?.let { v.setItemTextColor(it) }
            }
            is Toolbar -> safe {
                if (v is MaterialToolbar) {
                    val navTint: Int? = v.navigationIconTint
                    if (navTint != null) {
                        mapColor(map, navTint)?.let { v.setNavigationIconTint(it) }
                    } else {
                        // 默认主题色（colorControlNormal）可映射时，导航箭头顺便跟随
                        val base = resolveColor(info.theme, android.R.attr.colorControlNormal)
                        val target = base?.let { mapColor(map, it) }
                        if (target != null) {
                            val d = v.navigationIcon
                            if (d != null) {
                                val m = d.mutate()
                                m.setTint(target)
                                v.navigationIcon = m
                            }
                        }
                    }
                }
            }
            // Slider / RangeSlider 的基类 BaseSlider 在 material 1.12 里是包级私有，只能分开写。
            // 注意：getTrackTintList() / getTickTintList() 在 active/inactive 不同时会抛
            // IllegalStateException，绝不能调用；只读写 active/inactive 各自的 tintList。
            is Slider -> safe {
                mapCsl(map, v.thumbTintList)?.let { v.thumbTintList = it }
                mapCsl(map, v.trackActiveTintList)?.let { v.trackActiveTintList = it }
                mapCsl(map, v.trackInactiveTintList)?.let { v.trackInactiveTintList = it }
                mapCsl(map, v.haloTintList)?.let { v.haloTintList = it }
                mapCsl(map, v.tickActiveTintList)?.let { v.tickActiveTintList = it }
                mapCsl(map, v.tickInactiveTintList)?.let { v.tickInactiveTintList = it }
                mapCsl(map, v.thumbStrokeColor)?.let { v.setThumbStrokeColor(it) }
            }
            is RangeSlider -> safe {
                mapCsl(map, v.thumbTintList)?.let { v.thumbTintList = it }
                mapCsl(map, v.trackActiveTintList)?.let { v.trackActiveTintList = it }
                mapCsl(map, v.trackInactiveTintList)?.let { v.trackInactiveTintList = it }
                mapCsl(map, v.haloTintList)?.let { v.haloTintList = it }
                mapCsl(map, v.tickActiveTintList)?.let { v.tickActiveTintList = it }
                mapCsl(map, v.tickInactiveTintList)?.let { v.tickInactiveTintList = it }
                mapCsl(map, v.thumbStrokeColor)?.let { v.setThumbStrokeColor(it) }
            }
            is BaseProgressIndicator<*> -> safe {
                val arr = v.indicatorColor
                if (arr != null) {
                    val mapped = IntArray(arr.size)
                    var changed = false
                    for (i in arr.indices) {
                        val m = if (arr[i] != -1) mapColor(map, arr[i]) else null
                        if (m != null) {
                            mapped[i] = m
                            changed = true
                        } else {
                            mapped[i] = arr[i]
                        }
                    }
                    if (changed) v.setIndicatorColor(*mapped)
                }
                val trackColor = v.trackColor
                if (trackColor != -1) {
                    mapColor(map, trackColor)?.let { v.trackColor = it }
                }
            }
        }

        if (v is SwitchCompat) safe {
            mapCsl(map, v.getThumbTintList())?.let { v.setThumbTintList(it) }
            mapCsl(map, v.getTrackTintList())?.let { v.setTrackTintList(it) }
        }
        if (v is CompoundButton) safe {
            mapCsl(map, v.getButtonTintList())?.let { v.setButtonTintList(it) }
        }
        if (v is CheckedTextView) safe {
            mapCsl(map, v.getCheckMarkTintList())?.let { v.setCheckMarkTintList(it) }
        }
        if (v is TextView) safe {
            mapCsl(map, v.getTextColors())?.let { v.setTextColor(it) }
            mapCsl(map, v.getHintTextColors())?.let { v.setHintTextColor(it) }
            mapCsl(map, v.getLinkTextColors())?.let { v.setLinkTextColor(it) }
            if (sdk >= 23) {
                mapCsl(map, v.compoundDrawableTintList)?.let { v.compoundDrawableTintList = it }
            }
            mapColor(map, v.highlightColor)?.let { v.highlightColor = it }
            if (v is EditText) {
                tintCursor(v, tokens.primary, sdk)
            }
        }
        if (v is ImageView) safe {
            mapCsl(map, v.imageTintList)?.let { v.imageTintList = it }
        }
        if (v is AbsSeekBar) safe {
            mapCsl(map, v.getThumbTintList())?.let { v.setThumbTintList(it) }
            mapCsl(map, v.getTickMarkTintList())?.let { v.setTickMarkTintList(it) }
        }
        if (v is ProgressBar) safe {
            mapCsl(map, v.getProgressTintList())?.let { v.setProgressTintList(it) }
            mapCsl(map, v.getSecondaryProgressTintList())?.let { v.setSecondaryProgressTintList(it) }
            mapCsl(map, v.getIndeterminateTintList())?.let { v.setIndeterminateTintList(it) }
            mapCsl(map, v.progressBackgroundTintList)?.let { v.progressBackgroundTintList = it }
        }

        // 通用反射兜底：自动匹配 getXxx() / setXxx(...) 的颜色属性对，
        // 覆盖上面没有显式列出的 Material 组件着色属性（如 MaterialSwitch 的
        // thumbIcon / trackDecoration、TextInputLayout 的图标、Slider 的 halo 等）。
        safe { autoTint(v, map) }
    }

    // ------------------------------------------------------------------ 反射兜底自动着色

    private class AutoBinding(
        val getter: java.lang.reflect.Method,
        val setter: java.lang.reflect.Method,
        val kind: Int
    )

    private val autoBindings = java.util.concurrent.ConcurrentHashMap<Class<*>, List<AutoBinding>>()

    private val autoSkipProps: HashSet<String> = hashSetOf(
        // 需要保留多状态（聚焦/悬停/错误），由上面的专门逻辑处理
        "BoxStrokeColor",
        "BoxBackgroundColor",
        // 与主题无关
        "OutlineSpotShadowColor",
        "OutlineAmbientShadowColor",
        "DrawingCacheBackgroundColor",
        "Tag",
        // Slider / RangeSlider：active 与 inactive 颜色不同时这两个 getter 会抛异常，
        // 由前面的专门逻辑分别处理 TrackActive/TrackInactive、TickActive/TickInactive
        "TrackTintList",
        "TickTintList"
    )

    private fun autoBindingsFor(clazz: Class<*>): List<AutoBinding> {
        return autoBindings.getOrPut(clazz) {
            val out = ArrayList<AutoBinding>()
            val methods = try {
                clazz.methods
            } catch (_: Throwable) {
                emptyArray<java.lang.reflect.Method>()
            }
            val setters = HashMap<String, java.lang.reflect.Method>()
            for (m in methods) {
                try {
                    if (m.name.startsWith("set") && m.parameterTypes.size == 1) {
                        if (!setters.containsKey(m.name)) setters[m.name] = m
                    }
                } catch (_: Throwable) {
                }
            }
            for (g in methods) {
                try {
                    if (g.parameterTypes.isNotEmpty()) continue
                    val n = g.name
                    if (!n.startsWith("get") || n.length <= 3) continue
                    val prop = n.substring(3)
                    if (autoSkipProps.contains(prop)) continue
                    val setter = setters["set$prop"] ?: continue
                    val rt = g.returnType
                    val st = setter.parameterTypes[0]
                    when {
                        rt == ColorStateList::class.java && st == ColorStateList::class.java ->
                            out.add(AutoBinding(g, setter, 0))
                        rt == Int::class.javaPrimitiveType && st == Int::class.javaPrimitiveType &&
                                prop.endsWith("Color") ->
                            out.add(AutoBinding(g, setter, 1))
                        rt == IntArray::class.java && st == IntArray::class.java &&
                                prop.endsWith("Color") ->
                            out.add(AutoBinding(g, setter, 2))
                    }
                } catch (_: Throwable) {
                }
            }
            out
        }
    }

    private fun autoTint(v: View, map: HashMap<Int, Int>) {
        val bindings = autoBindingsFor(v.javaClass)
        if (bindings.isEmpty()) return
        for (b in bindings) {
            try {
                when (b.kind) {
                    0 -> {
                        val csl = b.getter.invoke(v) as? ColorStateList ?: continue
                        val mapped = mapCsl(map, csl) ?: continue
                        b.setter.invoke(v, mapped)
                    }
                    1 -> {
                        val color = b.getter.invoke(v) as? Int ?: continue
                        val mapped = mapColor(map, color) ?: continue
                        b.setter.invoke(v, mapped)
                    }
                    2 -> {
                        val arr = b.getter.invoke(v) as? IntArray ?: continue
                        val out = IntArray(arr.size)
                        var changed = false
                        for (i in arr.indices) {
                            val m = if (arr[i] != -1) mapColor(map, arr[i]) else null
                            if (m != null) {
                                out[i] = m
                                changed = true
                            } else {
                                out[i] = arr[i]
                            }
                        }
                        if (changed) b.setter.invoke(v, out)
                    }
                }
            } catch (_: Throwable) {
            }
        }
    }

    private fun tintCursor(v: EditText, color: Int, sdk: Int) {
        try {
            if (sdk >= 29) {
                val d = v.textCursorDrawable
                if (d != null) {
                    val m = d.mutate()
                    m.setTint(color)
                    v.textCursorDrawable = m
                }
            } else {
                val arr = cursorDrawableField?.get(v) as? Array<Drawable>
                if (arr != null) {
                    for (d in arr) {
                        try {
                            d?.mutate()?.setTint(color)
                        } catch (_: Throwable) {
                        }
                    }
                }
            }
        } catch (_: Throwable) {
        }
    }

    // ------------------------------------------------------------------ 背景 Drawable 换肤

    private fun applyBackground(map: HashMap<Int, Int>, v: View) {
        try {
            tintDrawable(map, v.background)
        } catch (_: Throwable) {
        }
    }

    private fun tintDrawable(map: HashMap<Int, Int>, d: Drawable?) {
        if (d == null) return
        try {
            when (d) {
                is MaterialShapeDrawable -> {
                    mapCsl(map, d.getFillColor())?.let { d.fillColor = it }
                    mapCsl(map, d.getStrokeColor())?.let { d.strokeColor = it }
                    mapCsl(map, d.getTintList())?.let { d.tintList = it }
                }
                is InsetDrawable -> tintDrawable(map, d.getDrawable())
                is LayerDrawable -> {
                    for (i in 0 until d.numberOfLayers) {
                        try {
                            tintDrawable(map, d.getDrawable(i))
                        } catch (_: Throwable) {
                        }
                    }
                }
                is GradientDrawable -> {
                    if (Build.VERSION.SDK_INT >= 24) {
                        try {
                            val cur = d.getColor()
                            mapCsl(map, cur)?.let { d.setColor(it) }
                        } catch (_: Throwable) {
                        }
                    }
                }
                is ColorDrawable -> mapColor(map, d.color)?.let { d.color = it }
                is ShapeDrawable -> {
                    val p = d.paint
                    mapColor(map, p.color)?.let { p.color = it }
                }
            }
        } catch (_: Throwable) {
        }
    }
}
