package com.android.aluaide.next

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.text.TextUtils
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.widget.doAfterTextChanged
import com.android.aluaide.R
import com.google.android.material.R as MR
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.materialswitch.MaterialSwitch
import org.json.JSONObject
import org.json.JSONTokener
import java.util.Arrays
import java.util.HashSet

/**
 * 网页调试器（JS 调试页）。
 *
 * 逻辑移植自 com/android/fatool/DebugWebActivity.java（用户提供的源码），
 * 代码用 Kotlin 重写，界面使用原生 Android View + Material3 主题构建。
 * 网页脚本仍使用 assets/editor.js 提供的 window.__wsg* 接口。
 */
class JsDebugActivity : ComponentActivity() {

    // ---------------- 逻辑状态 ----------------
    private var jsEngine = ""
    private var webView: WebView? = null
    private var editMode = false
    private val editActions = ArrayList<EditAction>()
    private var selectedInfo: ElementInfo? = null

    // ---------------- 界面引用 ----------------
    private lateinit var urlInput: EditText
    private lateinit var statusView: TextView
    private lateinit var editHintView: TextView
    private lateinit var menuPanel: LinearLayout
    private lateinit var fab: FloatingActionButton
    private var menuOpen = false
    private var toggleLabel: TextView? = null

    private lateinit var scrim: View
    private lateinit var drawerPanel: LinearLayout
    private var drawerOpen = false
    private var infoTitle: TextView? = null
    private var infoSelector: TextView? = null
    private val navButtons = HashMap<String, TextView>()
    private val styleInputs = HashMap<String, EditText>()
    private var fillingStyle = false

    // 内容编辑区（按当前元素类型显示对应编辑框）
    private var contentSectionHeader: View? = null
    private val contentRows = HashMap<String, View>()
    private val contentInputs = HashMap<String, EditText>()
    private var checkedRow: View? = null
    private var checkedSwitch: MaterialSwitch? = null
    private var onclickInput: EditText? = null
    private var insertHtmlInput: EditText? = null

    // 折叠分区
    private lateinit var drawerScroll: ScrollView
    private var collapseAllBtn: TextView? = null
    private val sectionExpanded = HashMap<String, Boolean>()
    private val sectionHeaders = LinkedHashMap<String, View>()
    private val sectionArrows = LinkedHashMap<String, ImageView>()
    private val sectionBodies = LinkedHashMap<String, View>()

    data class EditAction(val selector: String, val method: String, val value: String)

    data class ElementInfo(
        val selector: String,
        val tag: String,
        val id: String,
        val content: String,
        val hasChild: Boolean,
        val hasParent: Boolean,
        val hasNext: Boolean,
        val hasPrev: Boolean,
        val text: String = "",
        val html: String = "",
        val href: String = "",
        val src: String = "",
        val alt: String = "",
        val value: String = "",
        val checked: Boolean = false,
        val inputType: String = "",
        val onclick: String = ""
    )

    private data class StyleFieldSpec(
        val label: String,
        val method: String,
        val key: String,
        val hint: String,
        val isColor: Boolean = false
    )

    private data class ContentFieldSpec(
        val key: String,
        val label: String,
        val method: String,
        val hint: String,
        val multiLine: Boolean = false,
        val monospace: Boolean = false
    )

    // ================= 生命周期 =================

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadJsEngine()
        setContentView(buildRoot())
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                handleBack()
            }
        })
    }

    override fun onDestroy() {
        releaseWebView()
        super.onDestroy()
    }

    private fun loadJsEngine() {
        try {
            jsEngine = assets.open("editor.js").bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (e: Exception) {
            Log.e("WSG", "load editor.js failed: ${e.message}")
        }
    }

    // ================= 尺寸 / 颜色工具 =================

    private fun dp(v: Float): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    private fun themeColor(attr: Int): Int = MaterialColors.getColor(this, attr, 0)

    private fun roundBg(fill: Int, radiusDp: Float, strokeColor: Int = 0, strokeDp: Float = 0f): GradientDrawable {
        val g = GradientDrawable()
        g.shape = GradientDrawable.RECTANGLE
        g.cornerRadius = dp(radiusDp).toFloat()
        g.setColor(fill)
        if (strokeColor != 0 && strokeDp > 0f) g.setStroke(dp(strokeDp), strokeColor)
        return g
    }

    private fun ovalDrawable(color: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
        }

    /** 仅上方两个角为圆角的背景（底部面板用）。 */
    private fun topRoundedBg(fill: Int, radiusDp: Float): GradientDrawable {
        val r = dp(radiusDp).toFloat()
        val g = GradientDrawable()
        g.shape = GradientDrawable.RECTANGLE
        g.cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        g.setColor(fill)
        return g
    }

    private fun dividerView(): View = View(this).apply {
        setBackgroundColor(themeColor(MR.attr.colorOutlineVariant))
    }

    /** 构建一个可折叠分区：返回内容容器，调用方往里加子视图；点击标题行展开/收起。 */
    private fun collapsibleSection(
        parent: LinearLayout,
        key: String,
        title: String,
        defaultExpanded: Boolean,
        build: (LinearLayout) -> Unit
    ): LinearLayout {
        val expanded = sectionExpanded.getOrPut(key) { defaultExpanded }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12f), 0, dp(10f), 0)
            background = roundBg(themeColor(MR.attr.colorSurfaceVariant), 10f)
            minimumHeight = dp(44f)
            isClickable = true
            isFocusable = true
        }
        val titleView = TextView(this).apply {
            text = title
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(themeColor(MR.attr.colorOnSurface))
        }
        header.addView(titleView, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        val arrow = ImageView(this).apply {
            setImageResource(R.drawable.fusion_ic_chevron_right)
            imageTintList = ColorStateList.valueOf(themeColor(MR.attr.colorOnSurfaceVariant))
            rotation = if (expanded) 90f else 0f
        }
        header.addView(arrow, LinearLayout.LayoutParams(dp(18f), dp(18f)))
        parent.addView(
            header,
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(10f) }
        )

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(2f), dp(4f), dp(2f), dp(2f))
            visibility = if (expanded) View.VISIBLE else View.GONE
        }
        build(content)
        parent.addView(content, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        header.setOnClickListener { toggleSection(key, header, arrow, content) }
        sectionHeaders[key] = header
        sectionArrows[key] = arrow
        sectionBodies[key] = content
        return content
    }

    private fun toggleSection(key: String, header: View, arrow: ImageView, content: View) {
        val expand = content.visibility != View.VISIBLE
        content.visibility = if (expand) View.VISIBLE else View.GONE
        sectionExpanded[key] = expand
        arrow.animate().rotation(if (expand) 90f else 0f).setDuration(150).start()
        updateCollapseAllButton()
        if (expand) {
            drawerScroll.post {
                val body = drawerScroll.getChildAt(0) ?: return@post
                val maxScroll = (body.height - drawerScroll.height).coerceAtLeast(0)
                val visibleBottom = drawerScroll.scrollY + drawerScroll.height
                if (header.top + header.height > visibleBottom) {
                    val target = (header.top - dp(8f)).coerceIn(0, maxScroll)
                    drawerScroll.smoothScrollTo(0, target)
                }
            }
        }
    }

    private fun updateCollapseAllButton() {
        val anyExpanded = sectionBodies.any { (key, body) ->
            body.visibility == View.VISIBLE && sectionHeaders[key]?.visibility == View.VISIBLE
        }
        collapseAllBtn?.visibility = if (anyExpanded) View.VISIBLE else View.GONE
    }

    private fun collapseAllSections() {
        for ((key, body) in sectionBodies) {
            if (body.visibility == View.VISIBLE) {
                body.visibility = View.GONE
                sectionExpanded[key] = false
                sectionArrows[key]?.rotation = 0f
            }
        }
        updateCollapseAllButton()
        drawerScroll.smoothScrollTo(0, 0)
    }

    // ================= 构建界面 =================

    private fun buildRoot(): View {
        val frame = FrameLayout(this).apply {
            setBackgroundColor(themeColor(MR.attr.colorSurface))
        }

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        frame.addView(column, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        // ---- 顶栏 ----
        val toolbar = MaterialToolbar(this, null, MR.attr.toolbarStyle)
        val tv = TypedValue()
        val hasActionBarSize = theme.resolveAttribute(MR.attr.actionBarSize, tv, true)
        val toolbarHeight = if (hasActionBarSize) {
            TypedValue.complexToDimensionPixelSize(tv.data, resources.displayMetrics)
        } else {
            dp(56f)
        }
        toolbar.layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, toolbarHeight)
        toolbar.title = "网页调试器"
        toolbar.setTitleTextColor(themeColor(MR.attr.colorOnSurface))
        toolbar.setNavigationIcon(R.drawable.fusion_ic_arrow_back)
        toolbar.setNavigationIconTint(themeColor(MR.attr.colorOnSurface))
        toolbar.setNavigationOnClickListener { handleBack() }
        column.addView(toolbar)

        // ---- URL 输入行 ----
        val urlRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16f), dp(8f), dp(16f), dp(8f))
        }
        urlInput = EditText(this).apply {
            hint = "输入网址…"
            setHintTextColor(themeColor(MR.attr.colorOnSurfaceVariant))
            setTextColor(themeColor(MR.attr.colorOnSurface))
            textSize = 14f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_GO
            background = roundBg(themeColor(MR.attr.colorSurfaceVariant), 12f)
            setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_GO) {
                    loadUrl()
                    true
                } else {
                    false
                }
            }
        }
        urlRow.addView(urlInput, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        val gap = View(this)
        urlRow.addView(gap, LinearLayout.LayoutParams(dp(8f), 1))
        val loadBtn = MaterialButton(this, null, MR.attr.materialButtonStyle).apply {
            text = "加载"
            textSize = 14f
            setAllCaps(false)
            setOnClickListener { loadUrl() }
        }
        urlRow.addView(loadBtn, LinearLayout.LayoutParams(WRAP_CONTENT, dp(48f)))
        column.addView(urlRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        // ---- 状态行 ----
        val statusRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20f), 0, dp(20f), dp(4f))
        }
        statusView = TextView(this).apply {
            text = "就绪"
            textSize = 11f
            setTextColor(themeColor(MR.attr.colorOnSurfaceVariant))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        statusRow.addView(statusView, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        val hintGap = View(this)
        statusRow.addView(hintGap, LinearLayout.LayoutParams(dp(8f), 1))
        editHintView = TextView(this).apply {
            text = ""
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(themeColor(MR.attr.colorPrimary))
            maxLines = 1
        }
        statusRow.addView(editHintView, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        column.addView(statusRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        // ---- WebView ----
        val wv = WebView(this)
        wv.layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f)
        setupWebView(wv)
        webView = wv
        column.addView(wv)

        // ---- 元素编辑底部面板（遮罩 + 面板） ----
        scrim = View(this).apply {
            setBackgroundColor(Color.argb(82, 0, 0, 0))
            visibility = View.GONE
            alpha = 0f
            isClickable = true
            setOnClickListener { hideDrawer() }
        }
        frame.addView(scrim, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        val maxSheetHeight = (resources.displayMetrics.heightPixels * 0.72f).toInt()
        drawerPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            background = topRoundedBg(themeColor(MR.attr.colorSurface), 20f)
            elevation = dp(16f).toFloat()
            clipToOutline = true
        }
        buildDrawerContent()
        frame.addView(
            drawerPanel,
            FrameLayout.LayoutParams(MATCH_PARENT, maxSheetHeight, Gravity.BOTTOM)
        )
        // 键盘弹出（adjustResize）时根布局变矮，面板高度跟着收缩，避免顶部被顶出屏幕
        frame.addOnLayoutChangeListener { _, _, _, _, bottom, _, _, _, _ ->
            if (bottom > 0) {
                val target = minOf(maxSheetHeight, bottom)
                val lp = drawerPanel.layoutParams
                if (lp.height != target) {
                    lp.height = target
                    drawerPanel.layoutParams = lp
                }
            }
        }

        // ---- 菜单 ----
        menuPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
            visibility = View.GONE
        }
        buildMenu()
        val menuLp = FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.END)
        menuLp.rightMargin = dp(18f)
        menuLp.bottomMargin = dp(86f)
        frame.addView(menuPanel, menuLp)

        // ---- FAB ----
        fab = FloatingActionButton(this).apply {
            backgroundTintList = ColorStateList.valueOf(themeColor(MR.attr.colorPrimary))
            imageTintList = ColorStateList.valueOf(themeColor(MR.attr.colorOnPrimary))
            setImageResource(R.drawable.fusion_ic_add)
            contentDescription = "菜单"
            setOnClickListener { toggleMenu() }
        }
        val fabLp = FrameLayout.LayoutParams(dp(56f), dp(56f), Gravity.BOTTOM or Gravity.END)
        fabLp.rightMargin = dp(18f)
        fabLp.bottomMargin = dp(20f)
        frame.addView(fab, fabLp)

        return frame
    }

    private fun setupWebView(wv: WebView) {
        wv.settings.javaScriptEnabled = true
        wv.settings.domStorageEnabled = true
        wv.settings.loadWithOverviewMode = true
        wv.settings.useWideViewPort = true
        wv.addJavascriptInterface(JSBridge(), "Android")
        wv.webViewClient = SafeWebViewClient()
    }

    private fun releaseWebView() {
        try {
            webView?.removeJavascriptInterface("Android")
            webView?.stopLoading()
            webView?.destroy()
        } catch (_: Throwable) {
        }
        webView = null
    }

    // ================= 菜单 / FAB =================

    private fun buildMenu() {
        menuPanel.addView(menuItem("刷新", themeColor(MR.attr.colorOnSurfaceVariant)) {
            closeMenu()
            val wv = webView
            if (wv?.url == null) {
                toast("尚未加载页面")
            } else {
                wv.reload()
                setStatus("正在刷新页面…")
            }
        })
        menuPanel.addView(menuItem("前进", themeColor(MR.attr.colorOnSurfaceVariant)) {
            closeMenu()
            val wv = webView
            if (wv != null && wv.canGoForward()) wv.goForward() else toast("没有可前进的页面")
        })
        menuPanel.addView(menuItem("后退", themeColor(MR.attr.colorOnSurfaceVariant)) {
            closeMenu()
            val wv = webView
            if (wv != null && wv.canGoBack()) wv.goBack() else toast("没有可后退的页面")
        })
        menuPanel.addView(menuItem("清空记录", themeColor(MR.attr.colorError)) {
            closeMenu()
            clearActions()
        })
        toggleLabel = TextView(this).apply {
            text = "选择元素"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(themeColor(MR.attr.colorOnSurface))
        }
        menuPanel.addView(buildPill(themeColor(MR.attr.colorPrimary), toggleLabel!!) {
            closeMenu()
            toggleEditMode()
        })
        menuPanel.addView(menuItem("导出脚本", themeColor(MR.attr.colorPrimary)) {
            closeMenu()
            generateScript()
        })
    }

    private fun menuItem(label: String, dotColor: Int, action: () -> Unit): View {
        val tv = TextView(this).apply {
            text = label
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(themeColor(MR.attr.colorOnSurface))
        }
        return buildPill(dotColor, tv, action)
    }

    private fun buildPill(dotColor: Int, labelView: TextView, action: () -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), 0, dp(16f), 0)
            minimumHeight = dp(42f)
            background = roundBg(themeColor(MR.attr.colorSurface), 21f, themeColor(MR.attr.colorOutlineVariant), 1f)
            elevation = dp(2f).toFloat()
            isClickable = true
            setOnClickListener { action() }
        }
        val dot = View(this).apply { background = ovalDrawable(dotColor) }
        row.addView(dot, LinearLayout.LayoutParams(dp(10f), dp(10f)).apply { rightMargin = dp(8f) })
        row.addView(labelView, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        row.layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { bottomMargin = dp(8f) }
        return row
    }

    private fun toggleMenu() {
        menuOpen = !menuOpen
        applyMenuState()
    }

    private fun closeMenu() {
        if (menuOpen) {
            menuOpen = false
            applyMenuState()
        }
    }

    private fun applyMenuState() {
        menuPanel.visibility = if (menuOpen) View.VISIBLE else View.GONE
        fab.backgroundTintList = ColorStateList.valueOf(
            themeColor(if (menuOpen) MR.attr.colorSurfaceVariant else MR.attr.colorPrimary)
        )
        fab.imageTintList = ColorStateList.valueOf(
            themeColor(if (menuOpen) MR.attr.colorOnSurfaceVariant else MR.attr.colorOnPrimary)
        )
        fab.setImageResource(if (menuOpen) R.drawable.fusion_ic_close else R.drawable.fusion_ic_add)
    }

    // ================= 底部元素编辑面板 =================

    /** 面板顶部手柄的触摸处理：按住向下拖动，松手超过阈值就关闭面板；轻点直接关闭。 */
    private inner class DragToCloseListener : View.OnTouchListener {
        private var startY = 0f
        private var dragging = false

        override fun onTouch(v: View, event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startY = event.rawY
                    dragging = false
                    drawerPanel.animate().cancel()
                    scrim.animate().cancel()
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = event.rawY - startY
                    if (dy > 0f) {
                        dragging = true
                        drawerPanel.translationY = dy
                        val h = drawerPanel.height.coerceAtLeast(1)
                        scrim.alpha = (1f - dy / h).coerceIn(0.15f, 1f)
                    }
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragging) {
                        if (drawerPanel.translationY > dp(72f)) {
                            hideDrawer()
                        } else {
                            drawerPanel.animate().translationY(0f).setDuration(160).start()
                            scrim.animate().alpha(1f).setDuration(160).start()
                        }
                    } else {
                        hideDrawer()
                    }
                    dragging = false
                    return true
                }
            }
            return false
        }
    }

    private fun buildDrawerContent() {
        // 顶部拖动手柄：点一下关闭，按住向下拖动可关闭
        val handleArea = FrameLayout(this).apply {
            contentDescription = "向下拖动关闭面板"
            setOnTouchListener(DragToCloseListener())
        }
        val handleBar = View(this).apply {
            background = roundBg(themeColor(MR.attr.colorOutlineVariant), 2f)
        }
        handleArea.addView(handleBar, FrameLayout.LayoutParams(dp(40f), dp(4f), Gravity.CENTER))
        drawerPanel.addView(handleArea, LinearLayout.LayoutParams(MATCH_PARENT, dp(28f)))

        // 标题行
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20f), 0, dp(12f), dp(6f))
        }
        val headerTitle = TextView(this).apply {
            text = "元素编辑"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(themeColor(MR.attr.colorOnSurface))
        }
        header.addView(headerTitle, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        val collapseBtn = TextView(this).apply {
            text = "全部收起"
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(themeColor(MR.attr.colorOnSurfaceVariant))
            setPadding(dp(8f), dp(6f), dp(8f), dp(6f))
            isClickable = true
            setOnClickListener { collapseAllSections() }
        }
        collapseAllBtn = collapseBtn
        header.addView(collapseBtn, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        val closeBtn = TextView(this).apply {
            text = "关闭"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(themeColor(MR.attr.colorPrimary))
            setPadding(dp(10f), dp(6f), dp(10f), dp(6f))
            isClickable = true
            setOnClickListener { hideDrawer() }
        }
        header.addView(closeBtn, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        drawerPanel.addView(header, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        drawerPanel.addView(dividerView(), LinearLayout.LayoutParams(MATCH_PARENT, dp(1f)))

        drawerScroll = ScrollView(this)
        val scroll = drawerScroll
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(12f), dp(16f), dp(20f))
        }
        scroll.addView(body, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        // ---- 目标信息卡 ----
        val infoCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg(themeColor(MR.attr.colorSurfaceVariant), 12f)
            setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
        }
        val infoRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        infoTitle = TextView(this).apply {
            text = ""
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(themeColor(MR.attr.colorOnSurface))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        infoRow.addView(infoTitle, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        val copySelector = TextView(this).apply {
            text = "复制选择器"
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(themeColor(MR.attr.colorOnSecondaryContainer))
            background = roundBg(themeColor(MR.attr.colorSecondaryContainer), 8f)
            setPadding(dp(10f), dp(5f), dp(10f), dp(5f))
            isClickable = true
            setOnClickListener {
                val sel = selectedInfo?.selector
                if (!sel.isNullOrEmpty()) copyText(sel, "选择器已复制")
            }
        }
        infoRow.addView(copySelector, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        infoCard.addView(infoRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        val infoGap = View(this)
        infoCard.addView(infoGap, LinearLayout.LayoutParams(1, dp(6f)))
        infoSelector = TextView(this).apply {
            text = ""
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(themeColor(MR.attr.colorOnSurfaceVariant))
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        infoCard.addView(infoSelector, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        body.addView(infoCard, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        // ---- 结构导航 ----
        collapsibleSection(body, "nav", "结构导航", false) { sec ->
            val navRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            val navDefs = listOf("父" to "PARENT", "子" to "CHILD", "上" to "PREV", "下" to "NEXT")
            navDefs.forEachIndexed { index, pair ->
                val btn = TextView(this).apply {
                    text = pair.first
                    textSize = 12.5f
                    setTypeface(null, Typeface.BOLD)
                    gravity = Gravity.CENTER
                    setTextColor(themeColor(MR.attr.colorOnSecondaryContainer))
                    background = roundBg(themeColor(MR.attr.colorSecondaryContainer), 8f)
                    isClickable = true
                    setOnClickListener { navigate(pair.second) }
                }
                navButtons[pair.second] = btn
                navRow.addView(
                    btn,
                    LinearLayout.LayoutParams(0, dp(40f), 1f).apply {
                        if (index > 0) leftMargin = dp(6f)
                    }
                )
            }
            sec.addView(navRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }

        // ---- 快捷操作 ----
        collapsibleSection(body, "quick", "快捷操作", false) { sec ->
            val quickRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val hideBtn = TextView(this).apply {
                text = "隐藏"
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
                setTextColor(themeColor(MR.attr.colorOnPrimary))
                background = roundBg(themeColor(MR.attr.colorPrimary), 8f)
                isClickable = true
                setOnClickListener {
                    applyEdit("hide", "")
                    hideDrawer()
                }
            }
            val removeBtn = TextView(this).apply {
                text = "删除"
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
                setTextColor(themeColor(MR.attr.colorOnPrimary))
                background = roundBg(themeColor(MR.attr.colorPrimary), 8f)
                isClickable = true
                setOnClickListener {
                    applyEdit("remove", "")
                    hideDrawer()
                }
            }
            quickRow.addView(hideBtn, LinearLayout.LayoutParams(0, dp(42f), 1f).apply { rightMargin = dp(8f) })
            quickRow.addView(removeBtn, LinearLayout.LayoutParams(0, dp(42f), 1f))
            sec.addView(quickRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }

        // ---- 基础样式 ----
        collapsibleSection(body, "basicStyle", "基础样式（实时生效）", false) { sec ->
            for (field in BASIC_STYLE_FIELDS) addStyleField(sec, field)
        }

        // ---- 高级样式 ----
        collapsibleSection(body, "advStyle", "高级样式", false) { sec ->
            for (field in ADVANCED_STYLE_FIELDS) addStyleField(sec, field)
        }

        // ---- 内容（按当前元素类型显示对应的编辑框，直接编辑当前内容） ----
        collapsibleSection(body, "content", "内容", true) { sec ->
            for (field in CONTENT_FIELDS) {
                val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                val label = TextView(this).apply {
                    text = field.label
                    textSize = 12f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(themeColor(MR.attr.colorOnSurfaceVariant))
                }
                row.addView(label, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
                val input = EditText(this).apply {
                    hint = field.hint
                    setHintTextColor(themeColor(MR.attr.colorOnSurfaceVariant))
                    setTextColor(themeColor(MR.attr.colorOnSurface))
                    textSize = 13f
                    if (field.multiLine) {
                        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                        isSingleLine = false
                        minLines = 2
                        maxLines = 5
                        gravity = Gravity.TOP or Gravity.START
                    } else {
                        inputType = InputType.TYPE_CLASS_TEXT
                        isSingleLine = true
                    }
                    if (field.monospace) typeface = Typeface.MONOSPACE
                    background = roundBg(themeColor(MR.attr.colorSurfaceVariant), 10f)
                    setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
                    doAfterTextChanged { txt ->
                        if (fillingStyle) return@doAfterTextChanged
                        applyEditRealtime(field.method, txt?.toString() ?: "")
                    }
                }
                row.addView(
                    input,
                    LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(4f) }
                )
                row.visibility = View.GONE
                contentRows[field.key] = row
                contentInputs[field.key] = input
                sec.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            }
            // 勾选状态（仅 input[type=checkbox|radio]）
            val checkRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                visibility = View.GONE
            }
            val checkLabel = TextView(this).apply {
                text = "勾选状态（checked）"
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                setTextColor(themeColor(MR.attr.colorOnSurfaceVariant))
            }
            checkRow.addView(checkLabel, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            val checkSwitch = MaterialSwitch(this).apply {
                setOnCheckedChangeListener { _, isChecked ->
                    if (!fillingStyle) applyEditRealtime("setChecked", isChecked.toString())
                }
            }
            checkRow.addView(checkSwitch, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
            checkedRow = checkRow
            checkedSwitch = checkSwitch
            sec.addView(
                checkRow,
                LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8f) }
            )
        }
        contentSectionHeader = sectionHeaders["content"]

        // ---- 点击事件 ----
        collapsibleSection(body, "event", "事件", false) { sec ->
            val evLabel = TextView(this).apply {
                text = "点击事件（onclick）"
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                setTextColor(themeColor(MR.attr.colorOnSurfaceVariant))
            }
            sec.addView(evLabel, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            val evInput = EditText(this).apply {
                hint = "如 alert('点击了') 或 this.style.display='none'"
                setHintTextColor(themeColor(MR.attr.colorOnSurfaceVariant))
                setTextColor(themeColor(MR.attr.colorOnSurface))
                textSize = 13f
                typeface = Typeface.MONOSPACE
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                isSingleLine = false
                minLines = 2
                maxLines = 5
                gravity = Gravity.TOP or Gravity.START
                background = roundBg(themeColor(MR.attr.colorSurfaceVariant), 10f)
                setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
                doAfterTextChanged { txt ->
                    if (fillingStyle) return@doAfterTextChanged
                    applyEditRealtime("setOnClick", txt?.toString() ?: "")
                }
            }
            onclickInput = evInput
            sec.addView(
                evInput,
                LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(4f) }
            )
            sec.addView(
                templateRow(EVENT_TEMPLATES) { code ->
                    evInput.setText(code)
                    evInput.setSelection(evInput.text.length)
                },
                LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(6f) }
            )
            val evHint = TextView(this).apply {
                text = "提示：选择模式下点击会被拦截，退出选择后生效；清空即移除 onclick。"
                textSize = 11f
                setTextColor(themeColor(MR.attr.colorOnSurfaceVariant))
            }
            sec.addView(evHint, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(4f) })
        }

        // ---- 插入 HTML 元素 ----
        collapsibleSection(body, "insert", "插入元素", false) { sec ->
            val insLabel = TextView(this).apply {
                text = "要插入的 HTML"
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                setTextColor(themeColor(MR.attr.colorOnSurfaceVariant))
            }
            sec.addView(insLabel, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            val insInput = EditText(this).apply {
                hint = "如 <div style=\"padding:12px\">内容</div>"
                setHintTextColor(themeColor(MR.attr.colorOnSurfaceVariant))
                setTextColor(themeColor(MR.attr.colorOnSurface))
                textSize = 13f
                typeface = Typeface.MONOSPACE
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                isSingleLine = false
                minLines = 2
                maxLines = 6
                gravity = Gravity.TOP or Gravity.START
                background = roundBg(themeColor(MR.attr.colorSurfaceVariant), 10f)
                setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
            }
            insertHtmlInput = insInput
            sec.addView(
                insInput,
                LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(4f) }
            )
            sec.addView(
                templateRow(HTML_TEMPLATES) { tpl ->
                    insInput.setText(tpl)
                    insInput.setSelection(insInput.text.length)
                },
                LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(6f) }
            )
            val posLabel = TextView(this).apply {
                text = "插入位置（点一下立即插入）"
                textSize = 11f
                setTextColor(themeColor(MR.attr.colorOnSurfaceVariant))
                setPadding(0, dp(8f), 0, dp(4f))
            }
            sec.addView(posLabel, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            val posRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val posDefs = listOf(
                "上方" to "insertAbove",
                "下方" to "insertBelow",
                "内部开头" to "insertInnerTop",
                "内部末尾" to "insertInnerBottom"
            )
            posDefs.forEachIndexed { index, pair ->
                val btn = TextView(this).apply {
                    text = pair.first
                    textSize = 12f
                    setTypeface(null, Typeface.BOLD)
                    gravity = Gravity.CENTER
                    setTextColor(themeColor(MR.attr.colorOnSecondaryContainer))
                    background = roundBg(themeColor(MR.attr.colorSecondaryContainer), 8f)
                    isClickable = true
                    setOnClickListener {
                        val html = insInput.text?.toString() ?: ""
                        if (html.trim().isEmpty()) {
                            toast("请先输入要插入的 HTML")
                        } else {
                            applyEdit(pair.second, html)
                        }
                    }
                }
                posRow.addView(
                    btn,
                    LinearLayout.LayoutParams(0, dp(40f), 1f).apply {
                        if (index > 0) leftMargin = dp(6f)
                    }
                )
            }
            sec.addView(posRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }

        updateCollapseAllButton()
        drawerPanel.addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
    }

    /** 一排可横向滚动的模板快捷按钮（点击把模板内容填进对应输入框）。 */
    private fun templateRow(items: List<Pair<String, String>>, onPick: (String) -> Unit): View {
        val scroll = HorizontalScrollView(this)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        items.forEachIndexed { index, pair ->
            val tv = TextView(this).apply {
                text = pair.first
                textSize = 11.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(themeColor(MR.attr.colorOnSecondaryContainer))
                background = roundBg(themeColor(MR.attr.colorSecondaryContainer), 8f)
                setPadding(dp(10f), dp(5f), dp(10f), dp(5f))
                isClickable = true
                setOnClickListener { onPick(pair.second) }
            }
            row.addView(
                tv,
                LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
                    if (index > 0) leftMargin = dp(6f)
                }
            )
        }
        scroll.addView(row, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        return scroll
    }

    /** 构建一个样式编辑框（含颜色色板），加入 body。 */
    private fun addStyleField(body: LinearLayout, field: StyleFieldSpec) {
        val fieldLabel = TextView(this).apply {
            text = field.label
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(themeColor(MR.attr.colorOnSurfaceVariant))
        }
        body.addView(
            fieldLabel,
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8f) }
        )
        val input = EditText(this).apply {
            hint = field.hint
            setHintTextColor(themeColor(MR.attr.colorOnSurfaceVariant))
            setTextColor(themeColor(MR.attr.colorOnSurface))
            textSize = 13f
            inputType = InputType.TYPE_CLASS_TEXT
            isSingleLine = true
            background = roundBg(themeColor(MR.attr.colorSurfaceVariant), 10f)
            setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
        }
        input.doAfterTextChanged { text ->
            if (fillingStyle) return@doAfterTextChanged
            val raw = text?.toString() ?: ""
            val trimmed = raw.trim()
            if (trimmed.isNotEmpty()) {
                applyEditRealtime(field.method, trimmed)
            }
        }
        styleInputs[field.key] = input
        body.addView(
            input,
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(4f) }
        )
        if (field.isColor) {
            val palScroll = HorizontalScrollView(this)
            val palRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            for (hex in PALETTE_COLORS) {
                val color = try {
                    Color.parseColor(hex)
                } catch (_: Throwable) {
                    Color.GRAY
                }
                val swatch = View(this).apply {
                    background = ovalDrawable(color)
                    isClickable = true
                    setOnClickListener {
                        fillingStyle = true
                        input.setText(hex)
                        input.setSelection(input.text.length)
                        fillingStyle = false
                        applyEditRealtime(field.method, hex)
                    }
                }
                palRow.addView(
                    swatch,
                    LinearLayout.LayoutParams(dp(26f), dp(26f)).apply {
                        leftMargin = dp(3f)
                        rightMargin = dp(3f)
                    }
                )
            }
            palScroll.addView(palRow, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
            body.addView(
                palScroll,
                LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(6f) }
            )
        }
    }

    /** 按当前元素的类型显示/隐藏“内容”区里对应的编辑框。 */
    private fun applyContentFields(info: ElementInfo) {
        val tag = info.tag.lowercase()
        val form = tag in FORM_TAGS
        val isVoid = tag in VOID_TAGS
        val root = tag == "html" || tag == "body"
        val showText = !form && !isVoid && !root
        val showHtml = !form && !isVoid && !root
        val showHref = tag == "a" || tag == "area" || tag == "link" || info.href.isNotEmpty()
        val showSrc = tag in SRC_TAGS || info.src.isNotEmpty()
        val showAlt = tag == "img" || tag == "area" || info.alt.isNotEmpty()
        val showValue = form
        val showChecked = tag == "input" && (info.inputType == "checkbox" || info.inputType == "radio")

        contentRows["text"]?.visibility = if (showText) View.VISIBLE else View.GONE
        contentRows["html"]?.visibility = if (showHtml) View.VISIBLE else View.GONE
        contentRows["href"]?.visibility = if (showHref) View.VISIBLE else View.GONE
        contentRows["src"]?.visibility = if (showSrc) View.VISIBLE else View.GONE
        contentRows["alt"]?.visibility = if (showAlt) View.VISIBLE else View.GONE
        contentRows["value"]?.visibility = if (showValue) View.VISIBLE else View.GONE
        checkedRow?.visibility = if (showChecked) View.VISIBLE else View.GONE
        val any = showText || showHtml || showHref || showSrc || showAlt || showValue || showChecked
        contentSectionHeader?.visibility = if (any) View.VISIBLE else View.GONE
        updateCollapseAllButton()
    }

    /** 把当前元素的内容回填到编辑框（不触发实时写回）。 */
    private fun fillContentFields(info: ElementInfo) {
        fillingStyle = true
        contentInputs["text"]?.setText(info.text)
        contentInputs["html"]?.setText(info.html)
        contentInputs["href"]?.setText(info.href)
        contentInputs["src"]?.setText(info.src)
        contentInputs["alt"]?.setText(info.alt)
        contentInputs["value"]?.setText(info.value)
        checkedSwitch?.isChecked = info.checked
        onclickInput?.setText(info.onclick)
        fillingStyle = false
    }

    private fun openDrawer() {
        val wasOpen = drawerOpen
        drawerOpen = true
        webView?.evaluateJavascript("window.__wsgLockSelect(true);", null)
        refreshInfoViews()
        fillingStyle = true
        for (input in styleInputs.values) input.setText("")
        fillingStyle = false
        selectedInfo?.let { fillContentFields(it) }
        refreshDrawerStyle()
        if (!wasOpen) {
            scrim.animate().cancel()
            scrim.visibility = View.VISIBLE
            scrim.alpha = 0f
            scrim.animate().alpha(1f).setDuration(180).start()

            drawerPanel.animate().cancel()
            drawerPanel.visibility = View.VISIBLE
            if (drawerPanel.translationY <= 0f) {
                drawerPanel.translationY =
                    (if (drawerPanel.height > 0) drawerPanel.height else dp(360f)).toFloat()
            }
            drawerPanel.animate().translationY(0f).setDuration(220).start()
        }
    }

    private fun hideDrawer() {
        if (!drawerOpen) return
        drawerOpen = false
        webView?.evaluateJavascript("window.__wsgLockSelect(false);", null)
        scrim.animate().alpha(0f).setDuration(160).withEndAction {
            if (!drawerOpen) scrim.visibility = View.GONE
        }.start()
        val h = if (drawerPanel.height > 0) drawerPanel.height else dp(360f)
        drawerPanel.animate().translationY(h.toFloat()).setDuration(200).withEndAction {
            if (!drawerOpen) {
                drawerPanel.visibility = View.GONE
                drawerPanel.translationY = 0f
            }
        }.start()
    }

    private fun refreshInfoViews() {
        val info = selectedInfo
        infoTitle?.text = when {
            info == null -> ""
            info.id.isEmpty() -> "<${info.tag}>"
            else -> "<${info.tag}> #${info.id}"
        }
        infoSelector?.text = info?.selector ?: ""
        setNavEnabled("PARENT", info?.hasParent == true)
        setNavEnabled("CHILD", info?.hasChild == true)
        setNavEnabled("PREV", info?.hasPrev == true)
        setNavEnabled("NEXT", info?.hasNext == true)
        info?.let { applyContentFields(it) }
    }

    private fun setNavEnabled(cmd: String, enabled: Boolean) {
        navButtons[cmd]?.let { btn ->
            btn.isEnabled = enabled
            btn.alpha = if (enabled) 1f else 0.4f
        }
    }

    private fun refreshDrawerStyle() {
        webView?.evaluateJavascript("window.__wsgGetCurrent();") { result ->
            runOnUiThread {
                val decoded = decodeJsString(result) ?: return@runOnUiThread
                try {
                    val info = JSONObject(decoded)
                    val style = info.optJSONObject("style") ?: return@runOnUiThread
                    val old = selectedInfo
                    val newInfo = ElementInfo(
                        selector = info.optString("sel", old?.selector ?: ""),
                        tag = info.optString("tag", old?.tag ?: "?"),
                        id = info.optString("id", old?.id ?: ""),
                        content = info.optString("txt", old?.content ?: ""),
                        hasChild = info.optBoolean("hasChild", old?.hasChild ?: false),
                        hasParent = info.optBoolean("hasParent", old?.hasParent ?: false),
                        hasNext = info.optBoolean("hasNext", old?.hasNext ?: false),
                        hasPrev = info.optBoolean("hasPrev", old?.hasPrev ?: false),
                        text = info.optString("text", old?.text ?: ""),
                        html = info.optString("html", old?.html ?: ""),
                        href = info.optString("href", old?.href ?: ""),
                        src = info.optString("src", old?.src ?: ""),
                        alt = info.optString("alt", old?.alt ?: ""),
                        value = info.optString("value", old?.value ?: ""),
                        checked = info.optBoolean("checked", old?.checked ?: false),
                        inputType = info.optString("inputType", old?.inputType ?: ""),
                        onclick = info.optString("onclick", old?.onclick ?: "")
                    )
                    selectedInfo = newInfo
                    refreshInfoViews()
                    fillingStyle = true
                    for (key in STYLE_FIELD_KEYS) {
                        val value = style.optString(key, "")
                        styleInputs[key]?.setText(if (value == "none") "" else value)
                    }
                    fillingStyle = false
                    fillContentFields(newInfo)
                } catch (e: Exception) {
                    Log.e("WSG", "refresh style: ${e.message}")
                }
            }
        }
    }

    // ================= URL / 协议安全检查 =================

    private fun isSafeProtocol(url: String?): Boolean {
        if (url == null) return false
        val lower = url.lowercase()
        for (p in BLOCKED_PROTOCOLS) if (lower.startsWith(p)) return false
        for (p in ALLOWED_PROTOCOLS) if (lower.startsWith(p)) return true
        return false
    }

    private fun isCustomProtocol(url: String?): Boolean {
        if (url == null || !url.contains(":")) return false
        val protocol = url.substring(0, url.indexOf(':')).lowercase()
        return !STANDARD_PROTOCOLS.contains(protocol)
    }

    private fun isSafeUrl(url: String?): Boolean {
        if (url.isNullOrEmpty()) return false
        val lower = url.lowercase()
        return lower.startsWith("http://") || lower.startsWith("https://") ||
            lower.startsWith("ftp://")
    }

    private fun isCrossDomainJump(currentUrl: String?, targetUrl: String?): Boolean {
        if (currentUrl == null || targetUrl == null) return false
        return try {
            val currentHost = Uri.parse(currentUrl).host
            val targetHost = Uri.parse(targetUrl).host
            if (currentHost != null && targetHost != null) {
                if (currentHost == targetHost || targetHost.endsWith(".$currentHost")) {
                    return false
                }
            }
            true
        } catch (_: Exception) {
            true
        }
    }

    private fun showBlockedProtocolWarning(url: String) {
        runOnUiThread {
            val protocol = if (url.contains(":")) url.substring(0, url.indexOf(':')) else "未知"
            showAlert(
                "已阻止不安全协议",
                "系统已屏蔽不安全的协议：$protocol\n\n为了您的安全，此类型的链接已被阻止。\n\n被阻止的URL：\n$url"
            )
            setStatus("已阻止不安全协议: $protocol")
            Log.w("WSG", "Blocked unsafe protocol: $url")
        }
    }

    private fun showCustomProtocolWarning(url: String) {
        runOnUiThread {
            val protocol = if (url.contains(":")) url.substring(0, url.indexOf(':')) else "未知"
            showAlert(
                "已阻止自定义协议",
                "系统已屏蔽自定义协议跳转：$protocol\n\n出于安全考虑，不允许通过自定义协议进行跳转。\n\n被阻止的URL：\n$url"
            )
            setStatus("已阻止自定义协议: $protocol")
            Log.w("WSG", "Blocked custom protocol: $url")
        }
    }

    private fun showNavigationConfirmDialog(view: WebView, url: String) {
        runOnUiThread {
            try {
                val host = Uri.parse(url).host ?: "未知"
                MaterialAlertDialogBuilder(this)
                    .setTitle("即将跳转到外部网站")
                    .setMessage("您正在尝试离开当前页面访问：\n\n$url\n\n是否确认跳转？")
                    .setPositiveButton("确认跳转") { _, _ ->
                        view.loadUrl(url)
                        setStatus("已跳转到: $host")
                    }
                    .setNegativeButton("取消") { _, _ ->
                        setStatus("已取消跳转至: $host")
                    }
                    .setOnCancelListener {
                        setStatus("已取消跳转至: $host")
                    }
                    .show()
            } catch (e: Exception) {
                Log.e("WSG", "Error showing navigation dialog: ${e.message}")
            }
        }
    }

    private fun showUnsafeUrlWarning(url: String) {
        showAlert(
            "不安全的URL",
            "您输入的URL不被允许直接加载：\n\n$url\n\n只允许加载 http:// 和 https:// 开头的网址。"
        )
    }

    private fun showAlert(title: String, message: String) {
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("我知道了", null)
            .show()
    }

    // ================= 页面操作 =================

    fun loadUrl() {
        val raw = urlInput.text?.toString()?.trim() ?: ""
        if (raw.isEmpty()) {
            toast("请输入网址")
            return
        }
        var url = raw
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            url = "https://$url"
        }
        if (!isSafeUrl(url)) {
            showUnsafeUrlWarning(url)
            return
        }
        urlInput.setText(url)
        urlInput.setSelection(urlInput.text.length)
        webView?.loadUrl(url)
        setStatus("正在加载页面…")
        resetState()
    }

    private fun resetState() {
        editMode = false
        editActions.clear()
        hideDrawer()
        webView?.evaluateJavascript("(window.__wsgToggle&&window.__wsgToggle(false));", null)
        updateEditModeUi()
    }

    private fun toggleEditMode() {
        if (editMode) {
            webView?.evaluateJavascript("window.__wsgToggle(false);", null)
            editMode = false
            setStatus("元素选择模式已关闭")
            hideDrawer()
        } else {
            webView?.evaluateJavascript("window.__wsgToggle(true);", null)
            editMode = true
            setStatus("已选中根元素，点击网页任意元素进行审查")
        }
        updateEditModeUi()
    }

    private fun updateEditModeUi() {
        toggleLabel?.text = if (editMode) "退出选择" else "选择元素"
        editHintView.text = when {
            editActions.isNotEmpty() -> "● ${editActions.size} 步"
            editMode -> "● 选择中"
            else -> ""
        }
    }

    private fun navigate(cmd: String) {
        val js = when (cmd) {
            "PARENT" -> "window.__wsgNavParent();"
            "CHILD" -> "window.__wsgNavChild();"
            "NEXT" -> "window.__wsgNavNext();"
            "PREV" -> "window.__wsgNavPrev();"
            else -> return
        }
        webView?.evaluateJavascript(js, null)
    }

    private fun clearActions() {
        editActions.clear()
        webView?.evaluateJavascript("window.__wsgRecorded=[];", null)
        setStatus("已清空所有编辑记录")
        updateEditModeUi()
    }

    private fun applyEditRealtime(method: String, value: String) {
        val selector = currentSelector()
        val js = "window.__wsgApplyEdit('$method', ${jsonEscape(selector)}, ${jsonEscape(value)});"
        webView?.evaluateJavascript(js, null)
        val last = editActions.lastOrNull()
        if (last != null && last.method == method && last.selector == selector) {
            editActions[editActions.size - 1] = last.copy(value = value)
        } else {
            editActions.add(EditAction(selector, method, value))
        }
        updateEditModeUi()
    }

    private fun applyEdit(method: String, value: String) {
        editActions.add(EditAction(currentSelector(), method, value))
        updateEditModeUi()
        val js = "window.__wsgApplyEdit('$method', ${jsonEscape(currentSelector())}, ${jsonEscape(value)});"
        webView?.evaluateJavascript(js) { result ->
            runOnUiThread {
                if (result != null && result.contains("OK")) {
                    setStatus("操作成功: $method (${editActions.size} 步)")
                } else {
                    setStatus("操作已执行 (${editActions.size} 步)")
                }
            }
        }
    }

    private fun currentSelector(): String = selectedInfo?.selector ?: ""

    private fun generateScript() {
        if (editActions.isEmpty()) {
            setStatus("没有可导出的编辑记录")
            return
        }
        webView?.evaluateJavascript("window.__wsgGenerateStandalone();") { result ->
            runOnUiThread {
                val script = decodeJsString(result)
                if (script.isNullOrEmpty()) {
                    setStatus("导出脚本失败：没有生成内容")
                    return@runOnUiThread
                }
                setStatus("脚本生成成功，共 ${editActions.size} 项修改")
                showResult(script)
            }
        }
    }

    private fun showResult(script: String) {
        val tv = TextView(this).apply {
            text = script
            typeface = Typeface.MONOSPACE
            textSize = 12f
            setTextColor(themeColor(MR.attr.colorOnSurface))
            setTextIsSelectable(true)
            setPadding(dp(12f), dp(12f), dp(12f), dp(12f))
            setBackgroundColor(themeColor(MR.attr.colorSurfaceVariant))
        }
        val scroll = ScrollView(this).apply { addView(tv) }
        val box = FrameLayout(this).apply {
            setPadding(dp(20f), dp(8f), dp(20f), 0)
            addView(scroll, FrameLayout.LayoutParams(MATCH_PARENT, dp(320f)))
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("已生成的调试脚本")
            .setView(box)
            .setPositiveButton("复制脚本") { _, _ -> copyText(script, "脚本已复制到剪贴板") }
            .setNeutralButton("分享") { _, _ -> shareText(script) }
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun copyText(text: String, toastMessage: String) {
        try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("script", text))
            toast(toastMessage)
        } catch (e: Throwable) {
            toast("复制失败: $e")
        }
    }

    private fun shareText(text: String) {
        try {
            val share = Intent(Intent.ACTION_SEND)
            share.type = "text/plain"
            share.putExtra(Intent.EXTRA_TEXT, text)
            startActivity(Intent.createChooser(share, "导出脚本"))
        } catch (e: Throwable) {
            toast("分享失败: $e")
        }
    }

    private fun decodeJsString(result: String?): String? {
        if (result == null || result == "null") return null
        return try {
            val v = JSONTokener(result).nextValue()
            if (v is String) v else null
        } catch (_: Throwable) {
            null
        }
    }

    private fun jsonEscape(s: String?): String {
        if (s == null) return "null"
        val sb = StringBuilder("\"")
        for (c in s) {
            when (c) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> sb.append(c)
            }
        }
        sb.append("\"")
        return sb.toString()
    }

    // ================= 返回键 =================

    private fun handleBack() {
        when {
            drawerOpen -> hideDrawer()
            menuOpen -> closeMenu()
            editMode -> toggleEditMode()
            webView?.canGoBack() == true -> webView?.goBack()
            else -> finish()
        }
    }

    // ================= JS Bridge =================

    inner class JSBridge {
        @JavascriptInterface
        fun onBoxClicked(json: String?) {
            runOnUiThread {
                if (json.isNullOrEmpty()) return@runOnUiThread
                try {
                    updateCurrentInfo(JSONObject(json))
                    openDrawer()
                } catch (e: Exception) {
                    Log.e("WSG", "parse: ${e.message}")
                }
            }
        }

        @JavascriptInterface
        fun onNavResult(json: String?) {
            runOnUiThread {
                if (json == null || json == "null") {
                    toast("无法继续导航：已到达边界")
                    return@runOnUiThread
                }
                try {
                    updateCurrentInfo(JSONObject(json))
                    if (drawerOpen) refreshDrawerStyle() else openDrawer()
                } catch (e: Exception) {
                    Log.e("WSG", "nav: ${e.message}")
                }
            }
        }

        @JavascriptInterface
        fun onError(message: String?) {
            runOnUiThread {
                Log.e("WSG", "js error: $message")
                setStatus("脚本错误: ${message ?: ""}")
            }
        }
    }

    private fun updateCurrentInfo(info: JSONObject) {
        selectedInfo = ElementInfo(
            selector = info.getString("sel"),
            tag = info.optString("tag", "?"),
            id = info.optString("id", ""),
            content = info.optString("txt", ""),
            hasChild = info.optBoolean("hasChild", false),
            hasParent = info.optBoolean("hasParent", false),
            hasNext = info.optBoolean("hasNext", false),
            hasPrev = info.optBoolean("hasPrev", false),
            text = info.optString("text", ""),
            html = info.optString("html", ""),
            href = info.optString("href", ""),
            src = info.optString("src", ""),
            alt = info.optString("alt", ""),
            value = info.optString("value", ""),
            checked = info.optBoolean("checked", false),
            inputType = info.optString("inputType", ""),
            onclick = info.optString("onclick", "")
        )
    }

    private inner class SafeWebViewClient : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean =
            handleNavigation(view, url)

        override fun shouldOverrideUrlLoading(
            view: WebView,
            request: WebResourceRequest
        ): Boolean = handleNavigation(view, request.url.toString())

        override fun onPageFinished(view: WebView, url: String) {
            if (jsEngine.isNotEmpty()) view.evaluateJavascript(jsEngine, null)
            resetState()
            setStatus("已加载: $url")
        }

        private fun handleNavigation(view: WebView, url: String?): Boolean {
            if (url.isNullOrEmpty()) return true
            // 调试（元素选择）状态下，点击只能用于选中元素，任何页面跳转都不允许发生。
            // 正常由 editor.js 在捕获阶段拦截；这里兜底（页面自带的跳转、脚本 location 赋值等）。
            if (editMode || drawerOpen) {
                setStatus("调试模式已拦截页面跳转")
                return true
            }
            if (!isSafeProtocol(url)) {
                showBlockedProtocolWarning(url)
                return true
            }
            if (isCustomProtocol(url)) {
                showCustomProtocolWarning(url)
                return true
            }
            if (isCrossDomainJump(view.url, url)) {
                showNavigationConfirmDialog(view, url)
                return true
            }
            return false
        }
    }

    // ================= 状态 / 提示 =================

    fun setStatus(text: String) {
        statusView.text = text
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        private val BASIC_STYLE_FIELDS = listOf(
            StyleFieldSpec("背景色", "setBackgroundColor", "backgroundColor", "如 #2563EB", true),
            StyleFieldSpec("文字色", "setTextColor", "color", "如 #111827", true),
            StyleFieldSpec("字体粗细", "setFontWeight", "fontWeight", "如 bold / 700"),
            StyleFieldSpec("字号", "setFontSize", "fontSize", "如 24px"),
            StyleFieldSpec("文字对齐", "setTextAlign", "textAlign", "left / center / right / justify"),
            StyleFieldSpec("内边距", "setPadding", "padding", "上 右 下 左，如 12px 16px"),
            StyleFieldSpec("外边距", "setMargin", "margin", "上 右 下 左，如 8px auto"),
            StyleFieldSpec("圆角", "setBorderRadius", "borderRadius", "如 8px"),
            StyleFieldSpec("宽度", "setWidth", "width", "如 300px / 100%"),
            StyleFieldSpec("高度", "setHeight", "height", "如 200px / auto")
        )
        private val ADVANCED_STYLE_FIELDS = listOf(
            StyleFieldSpec("显示方式", "setDisplay", "display", "block / flex / inline-block / none"),
            StyleFieldSpec("定位", "setPosition", "position", "relative / absolute / fixed"),
            StyleFieldSpec("层级 z-index", "setZIndex", "zIndex", "如 10"),
            StyleFieldSpec("透明度", "setOpacity", "opacity", "0 ~ 1，如 0.5"),
            StyleFieldSpec("边框", "setBorder", "border", "如 1px solid #E5E7EB"),
            StyleFieldSpec("阴影", "setBoxShadow", "boxShadow", "如 0 4px 12px rgba(0,0,0,.2)"),
            StyleFieldSpec("行高", "setLineHeight", "lineHeight", "如 1.6 / 24px"),
            StyleFieldSpec("字间距", "setLetterSpacing", "letterSpacing", "如 1px"),
            StyleFieldSpec("变换", "setTransform", "transform", "如 rotate(3deg) scale(1.05)")
        )
        private val STYLE_FIELD_KEYS = arrayOf(
            "backgroundColor", "color", "fontWeight", "fontSize", "textAlign",
            "padding", "margin", "borderRadius", "width", "height",
            "display", "position", "zIndex", "opacity", "border",
            "boxShadow", "lineHeight", "letterSpacing", "transform"
        )
        private val EVENT_TEMPLATES = listOf(
            "弹窗提示" to "alert('点击了')",
            "跳转链接" to "location.href='https://example.com'",
            "隐藏自己" to "this.style.display='none'",
            "读取文本" to "alert(this.innerText)"
        )
        private val HTML_TEMPLATES = listOf(
            "按钮" to "<button style=\"padding:10px 16px;border:none;border-radius:8px;background:#2563EB;color:#fff;font-size:14px\">按钮</button>",
            "卡片" to "<div style=\"padding:16px;border-radius:12px;background:#F1F5F9;color:#111827\"><b>卡片标题</b><p style=\"margin:6px 0 0;font-size:13px\">卡片内容</p></div>",
            "链接" to "<a href=\"https://example.com\" target=\"_blank\" style=\"color:#2563EB\">链接文字</a>",
            "图片" to "<img src=\"https://picsum.photos/300/180\" alt=\"图片\" style=\"width:100%;border-radius:10px\">"
        )
        private val CONTENT_FIELDS = listOf(
            ContentFieldSpec("text", "文本内容", "setText", "元素内的文本", multiLine = true),
            ContentFieldSpec("html", "HTML 内容", "setHTML", "元素内部的 HTML", multiLine = true, monospace = true),
            ContentFieldSpec("href", "链接地址（href）", "setHref", "https://…"),
            ContentFieldSpec("src", "资源地址（src）", "setSrc", "图片 / 媒体地址"),
            ContentFieldSpec("alt", "替代文本（alt）", "setAlt", "图片的替代文字"),
            ContentFieldSpec("value", "输入值（value）", "setValue", "输入框当前的值")
        )
        private val FORM_TAGS = setOf("input", "textarea", "select")
        private val VOID_TAGS = setOf(
            "area", "base", "br", "col", "embed", "hr", "img", "input",
            "link", "meta", "param", "source", "track", "wbr"
        )
        private val SRC_TAGS = setOf("img", "video", "audio", "source", "iframe", "embed")
        private val PALETTE_COLORS = arrayOf(
            "#FFFFFF", "#000000", "#2563EB", "#10B981", "#EF4444",
            "#F59E0B", "#8B5CF6", "#EC4899", "#6B7280", "#F1F5F9"
        )
        private val BLOCKED_PROTOCOLS = HashSet(
            Arrays.asList(
                "javascript:", "data:", "vbscript:", "file:", "blob:",
                "about:", "chrome:", "edge:", "opera:", "vivaldi:"
            )
        )
        private val ALLOWED_PROTOCOLS = HashSet(
            Arrays.asList("http:", "https:", "ftp:", "ftps:", "mailto:", "tel:", "sms:")
        )
        private val STANDARD_PROTOCOLS = HashSet(
            Arrays.asList(
                "http", "https", "ftp", "ftps", "mailto", "tel", "sms",
                "file", "data", "javascript", "about", "chrome", "edge",
                "blob", "vbscript", "content", "intent", "market", "geo"
            )
        )
    }
}
