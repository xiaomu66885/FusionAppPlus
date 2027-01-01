package com.android.aluaide.core

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.TextUtils
import android.util.Log
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.Keep
import androidx.appcompat.app.AppCompatActivity
import androidx.viewpager.widget.PagerAdapter
import com.android.aluaide.core.config.ViewConfig
import com.android.aluaide.core.loader.Loader
import com.android.aluaide.core.loader.StorageLoader
import com.android.aluaide.core.ui.FusionUiCoreManger
import com.android.aluaide.core.ui.UiManager
import com.android.aluaide.core.util.UiUtil
import com.android.aluaide.next.FusionPalette
import com.android.aluaide.next.FusionViewTheme
import com.android.aluaide.template.R
import com.androlua.LuaContext
import com.androlua.LuaDexLoader
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.luajava.LuaException
import com.luajava.LuaObject
import com.luajava.LuaState
import com.luajava.LuaTable
import java.io.File
import java.io.Serializable

/**
 * 模板运行时主页面，由旧模板 jar 中的同名类用 Kotlin 重写而来。
 *
 * 公共方法名与签名保持与原字节码一致（Lua 侧会按名字反射调用），
 * 同时直接在源码里处理系统深浅色重建时的 Fragment 状态清理。
 */
@Suppress("DEPRECATION")
open class FusionActivity : AppCompatActivity(), FusionApp {

    private var uiManager: UiManager? = null
    private var lua: h? = null
    private var loader: Loader? = null

    private var onKeyDownLua: LuaObject? = null
    private var onKeyUpLua: LuaObject? = null
    private var onKeyLongPressLua: LuaObject? = null
    private var onTouchLua: LuaObject? = null
    private var onKeyShortcutLua: LuaObject? = null

    private var luaDir: File? = null
    private var launchArgs: Array<Any?>? = null

    private fun loadKeyCallbacks() {
        val state = lua?.getLuaState() ?: return
        onKeyShortcutLua = luaFunctionOrNull(state, "onKeyShortcut")
        onKeyDownLua = luaFunctionOrNull(state, "onKeyDown")
        onKeyUpLua = luaFunctionOrNull(state, "onKeyUp")
        onKeyLongPressLua = luaFunctionOrNull(state, "onKeyLongPress")
        onTouchLua = luaFunctionOrNull(state, "onTouchEvent")
    }

    private fun luaFunctionOrNull(state: LuaState, name: String): LuaObject? {
        val obj = state.getLuaObject(name) ?: return null
        return if (obj.isNil()) null else obj
    }

    private fun configDir(): File? {
        return if (isDevMode()) {
            com.android.aluaide.core.config.a.b(this)
        } else {
            com.android.aluaide.core.config.a.a()
        }
    }

    private fun setupLoader() {
        val launchIntent = getIntent() ?: return
        loader = StorageLoader(
            this as FusionApp,
            launchIntent.getStringExtra("project_key"),
            launchIntent.getStringExtra("page_name_key")
        )
    }

    private fun dispatchLuaKey(obj: LuaObject?, keyCode: Int, event: KeyEvent?): Boolean {
        if (obj == null) return false
        return try {
            val result = obj.call(Integer.valueOf(keyCode), event)
            result is Boolean && result
        } catch (e: LuaException) {
            lua?.sendError("key event:", e)
            false
        }
    }

    private fun launchLuaPage() {
        val ldr = loader ?: return
        val path = ldr.getFusionDir() + File.separatorChar + Loader.LAUNCH_PAGE + ".lua"
        val args = launchArgs
        if (args != null) {
            lua?.doFile(path, *args)
        } else {
            lua?.doFile(path)
        }
        loadKeyCallbacks()
    }

    /**
     * 系统切换深浅色会重建 Activity，Fragment 1.8+ 把 Fragment 状态放在
     * SavedStateRegistry 的内层 Bundle 中。模板页面完全由 Lua 配置重建，
     * 不需要恢复旧 Fragment，这里在 super.onCreate 之前精准清理。
     */
    private fun stripFragments(savedInstanceState: Bundle?) {
        if (savedInstanceState == null) return
        savedInstanceState.remove("android:support:fragments")
        val inner = savedInstanceState.getBundle("androidx.lifecycle.BundlableSavedStateRegistry.key")
            ?: return
        val copy = Bundle(inner)
        copy.remove("android:support:fragments")
        savedInstanceState.putBundle("androidx.lifecycle.BundlableSavedStateRegistry.key", copy)
    }

    @Keep
    open fun doString(str: String, vararg args: Any?) {
        lua?.e(str, *args)
    }

    override fun getActivity(): AppCompatActivity = this

    @Keep
    open fun getAutoLoadModuleNameList(): LuaTable<Int, String> {
        val table = LuaTable<Int, String>(getLuaSupport()!!.getLuaState())
        val ldr = loader
        val dir = if (ldr != null) configDir() else null
        val files = dir?.listFiles { file ->
            file.isDirectory && ldr?.getAppConfig()?.getModules()?.contains(file.name) == true
        }
        if (files != null && files.isNotEmpty()) {
            for (file in files) {
                if (file != null) {
                    val auto = File(file.getAbsolutePath() + File.separatorChar + "_autoload.lua")
                    if (auto.exists()) {
                        table.put(table.size + 1, file.parentFile!!.name + "/_autoload")
                    }
                }
            }
        }
        return table
    }

    @Keep
    open fun getBundle(): Bundle? = getIntent()?.getExtras()

    @Keep
    open fun getHeight(): Int = UiUtil.getScreenHeight(this)

    override fun getLoader(): Loader? = loader

    @Keep
    open fun getLuaDexLoader(): LuaDexLoader? = getLuaSupport()?.getLuaDexLoader()

    @Keep
    open fun getLuaDir(): String? = getLuaSupport()?.getLuaDir()

    @Keep
    open fun getLuaDir(dir: String): String? = getLuaSupport()?.getLuaDir(dir)

    override fun getLuaSupport(): LuaContext? = lua

    @Keep
    open fun getSharedData(key: String): Any? = lua?.getSharedData(key)

    @Keep
    open fun getSharedData(key: String, default: Any?): Any? {
        val value = lua?.getSharedData(key)
        return value ?: default
    }

    override fun getUiManager(): UiManager? = uiManager

    override fun getViewConfig(): ViewConfig? = uiManager?.getViewConfig()

    @Keep
    open fun getWidth(): Int = UiUtil.getScreenWidth(this)

    override fun isDevMode(): Boolean = packageName == "com.android.aluaide"

    @Keep
    open fun loadDex(path: String) {
        try {
            lua?.getLuaDexLoader()?.loadDex(path)
        } catch (e: LuaException) {
            e.printStackTrace()
            lua?.sendError("loadDex", e)
        }
    }

    @Keep
    open fun loadLib(path: String): Any? {
        return try {
            getLuaSupport()?.loadLib(path)
        } catch (e: LuaException) {
            getLuaSupport()?.sendError("loadLib:", e)
            e.printStackTrace()
            null
        }
    }

    @Keep
    open fun newActivity(page: String) {
        newActivity(page, *emptyArray())
    }

    @Keep
    open fun newActivity(page: String, vararg args: Any?) {
        if (page.endsWith(".lua")) {
            val file = File(luaDir!!.getAbsolutePath() + File.separatorChar + page)
            startActivity(getLuaIntent(this, file, *args))
        } else {
            val intent = getIntent(this, loader!!.getProjectDir().getAbsolutePath(), page)
            intent.putExtra("args", args as Serializable)
            startActivity(intent)
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        lua?.runFunction("onActivityResult", requestCode, resultCode, data)
    }

    open fun onClearSearchEditTextClick(view: View?) {
        val editText = findViewById<EditText>(R.id.search_edit)
        editText?.setText("")
    }

    override fun onClick(v: View?) {
        if (v is FloatingActionButton) {
            getLuaSupport()?.runFunction("onFloatingActionButtonClick")
        }
    }

    public override fun onCreate(savedInstanceState: Bundle?) {
        stripFragments(savedInstanceState)
        super.onCreate(savedInstanceState)

        // 打包态全局调色板：窗口背景、状态栏 / 导航栏统一跟随项目主题
        FusionPalette.global()?.let { FusionPalette.applyWindow(this, it) }
        // 让 Material3 控件也跟随调色板：按基线色映射替换，显式写死的颜色不动
        FusionViewTheme.attach(this)

        val luaSupport = h(this)
        lua = luaSupport
        luaSupport.c(configDir()!!.getAbsolutePath())
        luaSupport.s(isDevMode())

        val launchIntent = getIntent()
        val fileLua = launchIntent.getStringExtra("file_lua_key")
        if (launchIntent.hasExtra("args")) {
            @Suppress("UNCHECKED_CAST")
            launchArgs = launchIntent.getSerializableExtra("args") as? Array<Any?>
        }
        if (!TextUtils.isEmpty(fileLua)) {
            val path = fileLua!!
            val parent = File(path).getParentFile()!!
            luaDir = parent
            luaSupport.c(parent.getAbsolutePath())
            luaSupport.i()
            val args = launchArgs
            if (args != null) {
                luaSupport.doFile(path, *args)
            } else {
                luaSupport.doFile(path)
            }
            loadKeyCallbacks()
            return
        }
        try {
            setupLoader()
            luaDir = File(loader!!.getFusionDir())
            luaSupport.u(getLoader()!!.getFusionDir())
            luaSupport.v(getLoader()!!.getProjectDir().getAbsolutePath())
            val ldr = loader
            if (ldr != null && ldr.isConfigAvailable()) {
                try {
                    val manager = FusionUiCoreManger.G(this)
                    manager.t(ldr)
                    manager.D()
                    uiManager = manager
                } catch (e: FusionUiCoreManger.ParserException) {
                    Toast.makeText(this, e.toString(), Toast.LENGTH_SHORT).show()
                    e.printStackTrace()
                }
            }
            luaSupport.i()
            val manager = uiManager
            if (manager == null || !manager.isNeedPost()) {
                launchLuaPage()
            } else {
                manager.getRootView().post { launchLuaPage() }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun onDestroy() {
        try {
            val manager = getUiManager()
            if (manager != null) {
                val pager = manager.getViewPager()
                if (pager != null && pager.adapter != null
                    && pager.adapter is com.android.aluaide.core.ui.adapter.c
                ) {
                    pager.setOffscreenPageLimit(1)
                    (pager.adapter as com.android.aluaide.core.ui.adapter.c).a()
                    pager.adapter = null as PagerAdapter?
                }
                manager.removeAllViews()
            }
        } catch (e: Exception) {
            Log.d(javaClass.simpleName, e.toString())
        }
        super.onDestroy()
        lua?.runFunction("onDestroy")
    }

    override fun onDrawerItemClick(
        list: List<List<ViewConfig.DrawerBean.ListBean>>?,
        p1: Int,
        p2: Int
    ) {
        getLuaSupport()?.runFunction(
            "onDrawerListItemClick",
            list,
            getUiManager()?.getDrawerRecyclerView(),
            p1,
            p2
        )
    }

    override fun onEditorAction(v: TextView?, actionId: Int, event: KeyEvent?): Boolean {
        if (actionId != 3) return false
        val result = getLuaSupport()?.runFunction("onSearchEvent", v!!.getText().toString())
        if (result is Boolean && result) return true
        uiManager?.closeSearchBar()
        return true
    }

    override fun onHomeButtonClick(v: View?) {
        lua?.runFunction("onHomeButtonClick", v)
        val manager = uiManager
        if (manager?.getViewConfig()?.getDrawer()?.isEnabled == true) {
            manager.toggleDrawer()
        } else {
            finish()
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val manager = getUiManager()
        if (keyCode == KeyEvent.KEYCODE_BACK && manager != null) {
            if (manager.isUnfoldSearchBar) {
                manager.closeSearchBar()
                return true
            }
            val fragment = manager.getCurrentFragment()
            if (fragment != null && FusionFragmentCompat.onFragmentKeyDown(fragment, keyCode, event)) {
                return true
            }
            val pager = manager.getViewPager()
            if (pager != null && pager.currentItem != 0) {
                pager.currentItem = 0
                return true
            }
        }
        if (dispatchLuaKey(onKeyDownLua, keyCode, event)) return true
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyLongPress(keyCode: Int, event: KeyEvent?): Boolean {
        if (dispatchLuaKey(onKeyLongPressLua, keyCode, event)) return true
        return super.onKeyLongPress(keyCode, event)
    }

    override fun onKeyShortcut(keyCode: Int, event: KeyEvent?): Boolean {
        if (dispatchLuaKey(onKeyShortcutLua, keyCode, event)) return true
        return super.onKeyShortcut(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (dispatchLuaKey(onKeyUpLua, keyCode, event)) return true
        return super.onKeyUp(keyCode, event)
    }

    override fun onMenuItemClick(item: String?) {
        getLuaSupport()?.runFunction("onMenuItemClick", item)
    }

    override fun onPause() {
        super.onPause()
        lua?.runFunction("onPause")
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        lua?.runFunction("onRequestPermissionsResult", requestCode, permissions, grantResults)
    }

    override fun onRestart() {
        super.onRestart()
        lua?.runFunction("onRestart")
    }

    override fun onResume() {
        super.onResume()
        lua?.runFunction("onResume")
    }

    override fun onStart() {
        super.onStart()
        lua?.runFunction("onStart")
    }

    override fun onStop() {
        super.onStop()
        lua?.runFunction("onStop")
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val obj = onTouchLua
        if (obj != null) {
            try {
                val result = obj.call(event)
                if (result is Boolean && result) return true
            } catch (e: LuaException) {
                lua?.sendError("onTouchEvent", e)
            }
        }
        return super.onTouchEvent(event)
    }

    @Keep
    open fun setSharedData(key: String, value: Any?): Any {
        return lua?.setSharedData(key, value) ?: false
    }

    override fun shouldShowRequestPermissionRationale(permission: String): Boolean {
        getLuaSupport()?.runFunction("shouldShowRequestPermissionRationale", permission)
        return super.shouldShowRequestPermissionRationale(permission)
    }

    @Keep
    open fun startActivityForResult(page: String, requestCode: Int) {
        startActivityForResult(page, requestCode, null)
    }

    @Keep
    open fun startActivityForResult(page: String, requestCode: Int, bundle: Bundle?) {
        val intent = getIntent(this, loader!!.getProjectDir().getAbsolutePath(), page)
        if (bundle != null) intent.putExtras(bundle)
        startActivityForResult(intent, requestCode)
    }

    @Keep
    open fun startFusionActivity(page: String) {
        startFusionActivity(page, null)
    }

    @Keep
    open fun startFusionActivity(page: String, bundle: Bundle?) {
        val intent = getIntent(this, loader!!.getProjectDir().getAbsolutePath(), page)
        if (bundle != null) intent.putExtras(bundle)
        startActivity(intent)
    }

    companion object {
        @JvmStatic
        @Keep
        fun getIntent(context: Context, project: String?, page: String?): Intent {
            val intent = Intent()
            intent.setClass(context, FusionActivity::class.java)
            intent.putExtra("project_key", project)
            intent.putExtra("page_name_key", page)
            return intent
        }

        @JvmStatic
        @Keep
        fun getLuaIntent(context: Context, file: File, vararg args: Any?): Intent {
            val intent = Intent()
            intent.setClass(context, FusionActivity::class.java)
            intent.putExtra("file_lua_key", file.absolutePath)
            intent.putExtra("args", args as Serializable)
            return intent
        }
    }
}
