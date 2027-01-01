package com.android.aluaide.next.editor

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.MenuProvider
import androidx.lifecycle.Lifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.android.aluaide.R
import com.android.aluaide.next.Kernel
import com.android.aluaide.ui.view.luaeditor.LuaEditor
import org.json.JSONObject
import java.io.File
import java.util.WeakHashMap

/** 模块示例（来自 modules/<id>/config.json 的 exampleList）。 */
private data class ModuleExample(val name: String, val content: String)

/**
 * 代码编辑页底部快捷功能栏。
 * 替换原来的固定符号 RecyclerView：忽略旧编辑页设置的适配器，按 QuickBarStore 中的
 * 自定义配置渲染，支持短按 / 长按执行不同功能；快捷栏配置页入口位于编辑页右上角菜单
 * （「快捷功能栏设置」，由 [MenuProvider] 响应）。
 *
 * 同时恢复原版快捷栏的两处逻辑：
 * 1. 项目启用了带 exampleList 的模块时，最左侧显示「动作」入口，点击按模块分组弹出示例，选中即插入代码；
 * 2. 快捷项文本是一个存在的类名时，点击弹出「复制类导入代码 / 查看Api」。
 */
class QuickBarRecyclerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : RecyclerView(context, attrs, defStyleAttr) {

    private val barAdapter = BarAdapter()
    private var editor: LuaEditor? = null
    private var prefListener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    init {
        super.setLayoutManager(LinearLayoutManager(context, HORIZONTAL, false))
        overScrollMode = OVER_SCROLL_NEVER
        clipToPadding = false
        super.setAdapter(barAdapter)
        refresh()
    }

    /** 旧编辑页会设置自己的横向 LinearLayoutManager，这里保持我们的布局。 */
    override fun setLayoutManager(layout: LayoutManager?) {
        // 忽略
    }

    /** 旧编辑页会设置固定的 27 符号适配器，这里忽略，始终使用可配置快捷栏。 */
    override fun setAdapter(adapter: Adapter<*>?) {
        // 忽略
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        findEditor()
        ensureMenuProvider()
        if (prefListener == null) {
            val l = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> refresh() }
            prefListener = l
            QuickBarStore.prefs(context).registerOnSharedPreferenceChangeListener(l)
        }
        refresh()
    }

    override fun onDetachedFromWindow() {
        prefListener?.let {
            QuickBarStore.prefs(context).unregisterOnSharedPreferenceChangeListener(it)
        }
        prefListener = null
        super.onDetachedFromWindow()
    }

    /** 从其它页面切回编辑页时刷新（模块增删后「动作」入口能及时出现/消失）。 */
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == View.VISIBLE) {
            findEditor()
            refresh()
        }
    }

    private fun findEditor() {
        var p: Any? = parent
        while (p is ViewGroup) {
            val v = p.findViewById<View>(R.id.editor)
            if (v is LuaEditor) {
                editor = v
                return
            }
            p = p.parent
        }
    }

    /** 宿主 Activity（EditorActivity）。 */
    private fun findActivity(): Activity? {
        var c: Context? = context
        while (c != null) {
            if (c is Activity) return c
            c = (c as? ContextWrapper)?.baseContext
        }
        return null
    }

    /**
     * 在编辑页右上角菜单（lua_editor_menu 的溢出菜单）中注册「快捷功能栏设置」的点击处理。
     * 菜单项由 lua_editor_menu.xml 提供，这里只负责响应；同一 Activity 只注册一次
     * （多标签页各自有一个快捷栏视图，避免重复注册）。
     */
    private fun ensureMenuProvider() {
        val act = findActivity() ?: return
        val component = act as? ComponentActivity ?: return
        synchronized(registered) {
            if (registered.containsKey(component)) return
            registered[component] = true
        }
        val provider = object : MenuProvider {
            override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
                // 菜单项由 lua_editor_menu.xml 提供，不在这里添加
            }

            override fun onMenuItemSelected(menuItem: MenuItem): Boolean {
                if (menuItem.itemId == R.id.quick_bar_settings) {
                    component.startActivity(Intent(component, QuickBarSettingsActivity::class.java))
                    return true
                }
                return false
            }
        }
        try {
            component.addMenuProvider(provider, component, Lifecycle.State.RESUMED)
        } catch (_: Throwable) {
            synchronized(registered) { registered.remove(component) }
        }
    }

    private fun refresh() {
        val group = QuickBarStore.currentGroup(context)
        val examples = loadModuleExamples()
        barAdapter.submit(group.items, examples.isNotEmpty(), editor)
    }

    // ---------------------------------------------------------------- 模块示例

    /** 编辑页当前项目目录（由 EditorActivity 的 project_dir_key extra 传入）。 */
    private fun projectDir(): File? {
        var c: Context? = context
        while (c != null) {
            if (c is Activity) {
                val path = try {
                    c.intent?.getStringExtra(Kernel.EXTRA_PROJECT_DIR)
                } catch (_: Throwable) {
                    null
                }
                return path?.takeIf { it.isNotBlank() }?.let { File(it) }
            }
            c = (c as? ContextWrapper)?.baseContext
        }
        return null
    }

    /**
     * 读取当前项目已启用模块的示例列表：模块显示名 -> 示例列表。
     * 与原版 e.b.b.g.a(context, appConfig.modules) 一致，只是直接解析 config.json。
     */
    private fun loadModuleExamples(): LinkedHashMap<String, List<ModuleExample>> {
        val map = LinkedHashMap<String, List<ModuleExample>>()
        val dir = projectDir() ?: return map
        try {
            val appFile = File(dir, "app.json")
            if (!appFile.isFile) return map
            val modules = JSONObject(appFile.readText(Charsets.UTF_8)).optJSONArray("modules") ?: return map
            val modulesRoot = File(context.getExternalFilesDir(null), "modules")
            for (i in 0 until modules.length()) {
                val id = modules.optString(i).trim()
                if (id.isEmpty()) continue
                val cfgFile = File(File(modulesRoot, id), "config.json")
                if (!cfgFile.isFile) continue
                val cfg = try {
                    JSONObject(cfgFile.readText(Charsets.UTF_8))
                } catch (_: Throwable) {
                    continue
                }
                val exArr = cfg.optJSONArray("exampleList") ?: continue
                val list = ArrayList<ModuleExample>()
                for (j in 0 until exArr.length()) {
                    val o = exArr.optJSONObject(j) ?: continue
                    val name = o.optString("name")
                    val content = o.optString("content")
                    if (name.isNotBlank() || content.isNotBlank()) {
                        list.add(ModuleExample(name, content))
                    }
                }
                if (list.isNotEmpty()) {
                    val display = cfg.optString("displayName").trim().ifEmpty { id }
                    map[display] = list
                }
            }
        } catch (_: Throwable) {
        }
        return map
    }

    private fun showModuleMenu(anchor: View) {
        val ctx = anchor.context
        // 实时读取，保证在编辑器里增删模块后菜单是最新的
        val map = loadModuleExamples()
        if (map.isEmpty()) {
            Toast.makeText(ctx, "当前项目没有可用的模块示例", Toast.LENGTH_SHORT).show()
            return
        }
        val popup = PopupMenu(ctx, anchor)
        val menu = popup.menu
        for ((groupName, examples) in map) {
            val sub = menu.addSubMenu(groupName)
            for (ex in examples) {
                val mi = sub.add(ex.name.ifBlank { "示例" })
                mi.setOnMenuItemClickListener {
                    insertRaw(ex.content)
                    true
                }
            }
        }
        popup.show()
    }

    /** 原版示例点击：直接插入 content，不解析 $ 占位符。 */
    private fun insertRaw(text: String) {
        if (text.isEmpty()) return
        if (editor == null) findEditor()
        val ed = editor ?: return
        ed.insertText(text, text.length)
        ed.ensureSelectionVisible()
    }

    // ---------------------------------------------------------------- 类名快捷项

    private fun isClassName(s: String): Boolean {
        if (s.length < 3 || !s.contains('.') || s.any { it.isWhitespace() }) return false
        return try {
            Class.forName(s, false, context.classLoader)
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun showClassMenu(anchor: View, className: String) {
        val ctx = anchor.context
        val popup = PopupMenu(ctx, anchor)
        popup.menu.add(0, 0, 0, ctx.getString(R.string.copy_class_import_code))
            .setOnMenuItemClickListener {
                copyClassImport(ctx, className)
                true
            }
        popup.menu.add(0, 1, 1, ctx.getString(R.string.view_api))
            .setOnMenuItemClickListener {
                if (!openClassDetails(ctx, className)) {
                    Toast.makeText(ctx, "无法打开类详情", Toast.LENGTH_SHORT).show()
                }
                true
            }
        popup.show()
    }

    private fun copyClassImport(ctx: Context, className: String) {
        val simple = try {
            Class.forName(className, false, ctx.classLoader).simpleName
        } catch (_: Throwable) {
            className.substringAfterLast('.')
        }
        val code = "local$simple = luajava.bindClass \"$className\""
        try {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
            cm.setPrimaryClip(ClipData.newPlainText("class", code))
            Toast.makeText(ctx, R.string.prompt_copy_classpath_success, Toast.LENGTH_SHORT).show()
        } catch (_: Throwable) {
        }
    }

    /** 调用原版 ClassDetailsActivity.j.a(ctx, className) 打开类 API 页面。 */
    private fun openClassDetails(ctx: Context, className: String): Boolean {
        return try {
            val cls = Class.forName("com.android.aluaide.devutil.apireader.ClassDetailsActivity")
            val companion = cls.getField("j").get(null) ?: return false
            val intent = companion.javaClass
                .getMethod("a", Context::class.java, String::class.java)
                .invoke(companion, ctx, className) as? Intent
            if (intent == null) {
                false
            } else {
                ctx.startActivity(intent)
                true
            }
        } catch (_: Throwable) {
            false
        }
    }

    // ---------------------------------------------------------------- 适配器

    private inner class BarAdapter : Adapter<BarAdapter.VH>() {
        private var items: List<QuickItem> = emptyList()
        private var hasAction = false
        private var ed: LuaEditor? = null

        fun submit(list: List<QuickItem>, action: Boolean, editor: LuaEditor?) {
            items = list
            hasAction = action
            ed = editor
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = items.size + if (hasAction) 1 else 0

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val tv = TextView(parent.context)
            val h = dp(40)
            val lp = LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, h)
            lp.marginStart = dp(3)
            lp.marginEnd = dp(3)
            tv.layoutParams = lp
            tv.gravity = Gravity.CENTER
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            tv.minWidth = dp(40)
            tv.maxWidth = dp(150)
            tv.setPadding(dp(12), 0, dp(12), 0)
            tv.maxLines = 1
            tv.ellipsize = android.text.TextUtils.TruncateAt.END
            tv.isClickable = true
            tv.isFocusable = true
            tv.setTypeface(Typeface.DEFAULT)
            return VH(tv)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val tv = holder.tv
            val dark = Kernel.isNight(tv.context)
            if (hasAction && position == 0) {
                bindAction(tv, dark)
                return
            }
            val index = if (hasAction) position - 1 else position
            if (index !in items.indices) return
            val item = items[index]
            tv.text = item.title
            tv.contentDescription = item.title
            tv.setTextColor(if (dark) 0xFFE8EAED.toInt() else 0xFF1F2328.toInt())
            tv.background = roundBg(if (dark) 0xFF2A2D31.toInt() else 0xFFF1F3F4.toInt())
            tv.setOnClickListener {
                val title = item.title.trim()
                // 快捷项是类名时：复制类导入代码 / 查看Api（原版逻辑）
                if (isClassName(title)) {
                    showClassMenu(tv, title)
                } else {
                    QuickBarActions.execute(ed ?: editor, item.shortPress)
                }
            }
            tv.setOnLongClickListener {
                val long = item.longPress
                if (long.type == QuickActionType.NONE) {
                    Toast.makeText(tv.context, "长按功能未设置", Toast.LENGTH_SHORT).show()
                } else {
                    QuickBarActions.execute(ed ?: editor, long)
                }
                true
            }
        }

        private fun bindAction(tv: TextView, dark: Boolean) {
            tv.text = tv.context.getString(R.string.title_action)
            tv.contentDescription = "模块示例"
            tv.setTextColor(if (dark) 0xFFD0BCFF.toInt() else 0xFF6750A4.toInt())
            tv.background = roundBg(if (dark) 0xFF3A3345.toInt() else 0xFFEADDFF.toInt())
            tv.setOnClickListener { showModuleMenu(tv) }
            tv.setOnLongClickListener {
                Toast.makeText(tv.context, "模块示例", Toast.LENGTH_SHORT).show()
                true
            }
        }

        private fun roundBg(color: Int): GradientDrawable {
            val d = GradientDrawable()
            d.shape = GradientDrawable.RECTANGLE
            d.cornerRadius = dp(10).toFloat()
            d.setColor(color)
            return d
        }

        private fun dp(v: Int): Int =
            (v * resources.displayMetrics.density + 0.5f).toInt()

        inner class VH(val tv: TextView) : ViewHolder(tv)
    }

    companion object {
        /** 已注册菜单处理的 Activity（弱引用，避免泄漏；值仅作标记）。 */
        private val registered = WeakHashMap<Activity, Boolean>()
    }
}
