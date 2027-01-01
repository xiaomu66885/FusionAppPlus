package com.android.aluaide.permpanel

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.android.aluaide.core.config.AppConfig
import com.android.aluaide.next.FusionPage
import com.android.aluaide.next.setFusionPage
import com.android.aluaide.project.PermDict
import com.android.aluaide.project.ProjectManifest
import com.android.aluaide.project.Ui
import com.android.aluaide.project.Util
import com.android.aluaide.project.XmlLanguage
import com.android.aluaide.ui.view.luaeditor.LuaEditor
import io.github.rosemoe.sora.text.Content
import io.github.rosemoe.sora.text.ContentListener
import io.github.rosemoe.sora.widget.CodeEditor
import org.json.JSONArray
import org.json.JSONObject
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.File
import java.io.StringReader
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/**
 * 每个项目的 AndroidManifest.xml 编辑器（Compose 重写版）。
 * 编辑区沿用内核的 Sora 代码编辑器（LuaEditor + XmlLanguage），
 * 顶栏、状态条、符号栏、权限抽屉、对话框全部使用 Material3 Compose 实现。
 */
class ManifestEditorActivity : ComponentActivity() {

    private lateinit var projectDir: File
    private lateinit var appJsonFile: File
    private lateinit var config: AppConfig
    private var projectLabel = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        var appJson = intent.getStringExtra("app_json")
        val dir = intent.getStringExtra("project_dir")
        if (appJson == null && dir != null) {
            appJson = File(dir, "app.json").absolutePath
        }
        if (appJson.isNullOrEmpty()) {
            Toast.makeText(this, "缺少项目信息", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        appJsonFile = File(appJson)
        val parent = appJsonFile.parentFile
        if (parent == null) {
            Toast.makeText(this, "项目目录无效", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        projectDir = parent
        projectLabel = projectDir.name
        config = loadAppConfig(appJsonFile)
        setFusionPage {
            ManifestEditorScreen(
                context = this,
                projectDir = projectDir,
                appJsonFile = appJsonFile,
                config = config,
                label = projectLabel,
                onBack = { finish() }
            )
        }
    }
}

private fun loadAppConfig(file: File): AppConfig {
    val cfg = AppConfig()
    try {
        val json = JSONObject(Util.readText(file))
        cfg.name = json.optString("name", "App")
        cfg.packageName = json.optString("packageName", "")
        cfg.versionCode = json.optInt("versionCode", 1)
        cfg.versionName = json.optString("versionName", "1.0.0")
        cfg.theme = json.optString("theme", "Default_Light.json")
        val modules = ArrayList<String>()
        json.optJSONArray("modules")?.let { arr ->
            for (i in 0 until arr.length()) modules.add(arr.optString(i))
        }
        cfg.modules = modules
        val perms = ArrayList<String>()
        json.optJSONArray("userPermission")?.let { arr ->
            for (i in 0 until arr.length()) perms.add(arr.optString(i))
        }
        cfg.userPermission = perms
    } catch (_: Throwable) {
        // keep defaults
    }
    return cfg
}

private fun XmlEditor.applyXmlPalette() {
    try {
        val scheme = (this as CodeEditor).colorScheme ?: return
        val c = context
        val dark = Ui.isNight(c)
        val surface = Ui.cardBg(c)
        val divider = Ui.divider(c)

        scheme.setColor(4, surface)                          // WHOLE_BACKGROUND
        scheme.setColor(3, surface)                          // LINE_NUMBER_BACKGROUND
        scheme.setColor(16, surface)                         // LINE_NUMBER_PANEL
        scheme.setColor(2, if (dark) 0xFF9AA0A6.toInt() else 0xFF8C959F.toInt())   // LINE_NUMBER
        scheme.setColor(17, if (dark) 0xFF9AA0A6.toInt() else 0xFF8C959F.toInt())  // LINE_NUMBER_PANEL_TEXT
        scheme.setColor(1, divider)                          // LINE_DIVIDER
        scheme.setColor(14, divider)                         // BLOCK_LINE
        scheme.setColor(9, if (dark) Ui.surfaceAlt(c) else 0xFFF3F5F6.toInt())     // CURRENT_LINE
        scheme.setColor(19, surface)                         // COMPLETION_WND_BACKGROUND
        scheme.setColor(42, if (dark) 0xFFE8EAED.toInt() else 0xFF1F2328.toInt())

        scheme.setColor(5, if (dark) 0xFFE8EAED.toInt() else 0xFF1F2328.toInt())   // text
        scheme.setColor(0x15, if (dark) 0xFF79C0FF.toInt() else 0xFF0550AE.toInt())
        scheme.setColor(0x65, if (dark) 0xFFFFA657.toInt() else 0xFFB45309.toInt())
        scheme.setColor(0x18, if (dark) 0xFF7EE787.toInt() else 0xFF1A7F37.toInt())
        scheme.setColor(0x16, if (dark) 0xFF8B949E.toInt() else 0xFF6E7781.toInt())
        scheme.setColor(0x19, if (dark) 0xFFD2A8FF.toInt() else 0xFF8250DF.toInt())
        scheme.setColor(0x1A, if (dark) 0xFFC792EA.toInt() else 0xFF6F42C1.toInt())
        scheme.setColor(0x66, if (dark) 0xFF8B949E.toInt() else 0xFF6E7781.toInt())
        if (dark) {
            scheme.setColor(6, 0xFF3C4B3C.toInt())           // SELECTED_TEXT_BACKGROUND
            scheme.setColor(30, 0xFFFFFFFF.toInt())          // TEXT_SELECTED
        }
    } catch (_: Throwable) {
        // keep the base scheme if the editor is in an unexpected state
    }
}

private class XmlEditor(context: Context) : LuaEditor(context) {
    override fun applyThemeByMode() {
        setDark(Ui.isNight(getContext()))
        applyXmlPalette()
    }

    fun setupEditor() {
        setDark(Ui.isNight(context))
        applyXmlPalette()
        (this as CodeEditor).setEditorLanguage(XmlLanguage())
        setBackgroundColor(Ui.cardBg(context))
    }

    fun sora(): CodeEditor = this as CodeEditor

    fun content(): Content? = sora().text

    fun textValue(): String = content()?.toString() ?: ""

    fun ensureCaretVisible() {
        sora().ensureSelectionVisible()
    }
}

/** 页面状态与控制逻辑（与 Compose 状态解耦，方便编辑器回调直接访问）。 */
private class ManifestController(
    val context: Context,
    val projectDir: File,
    val appJsonFile: File,
    val config: AppConfig,
    val label: String
) {
    var editor: XmlEditor? = null
    private var pendingText: String? = null

    var savedText by mutableStateOf("")
    var dirty by mutableStateOf(false)
    var statusOk by mutableStateOf(true)
    var statusMsg by mutableStateOf("正在检查语法…")
    var included by mutableStateOf<Set<String>>(emptySet())

    private var loading = false
    private val handler = Handler(Looper.getMainLooper())
    private val validateRunnable = Runnable { validateNow() }

    fun toast(msg: String) {
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    }

    fun attach(ed: XmlEditor) {
        editor = ed
        loading = true
        ed.setText("")
        loading = false
        ed.content()?.addContentListener(object : ContentListener {
            override fun beforeModification(content: Content) {}
            override fun beforeReplace(content: Content) {}
            override fun afterInsert(
                content: Content, startLine: Int, startColumn: Int,
                endLine: Int, endColumn: Int, insertedContent: CharSequence
            ) {
                onEditorChanged()
            }

            override fun afterDelete(
                content: Content, startLine: Int, startColumn: Int,
                endLine: Int, endColumn: Int, deletedContent: CharSequence
            ) {
                onEditorChanged()
            }
        })
        val pending = pendingText
        if (pending != null) {
            pendingText = null
            setEditorText(pending, true)
        }
        validateNow()
    }

    fun loadManifest() {
        val text = ProjectManifest.loadForEditor(context, projectDir, config)
        setEditorText(text, true)
        validateNow()
    }

    fun setEditorText(text: String, markSaved: Boolean) {
        val ed = editor
        if (ed == null) {
            pendingText = text
            if (markSaved) savedText = text
            return
        }
        loading = true
        ed.setText(text)
        loading = false
        if (markSaved) savedText = ed.textValue()
        updateDirty()
    }

    private fun onEditorChanged() {
        if (loading) return
        updateDirty()
        handler.removeCallbacks(validateRunnable)
        handler.postDelayed(validateRunnable, 200L)
    }

    private fun updateDirty() {
        dirty = editor != null && editor!!.textValue() != savedText
    }

    fun validateNow() {
        handler.removeCallbacks(validateRunnable)
        val ed = editor ?: return
        val text = ed.textValue()
        val result = ProjectManifest.validate(text)
        if (!result.valid) {
            statusOk = false
            statusMsg = "第 ${maxOf(1, result.line)} 行：${result.message}"
            return
        }
        val perms = result.permissions?.toSet() ?: emptySet()
        included = perms
        statusOk = true
        statusMsg = if (perms.isEmpty()) "语法正确" else "语法正确 · 已声明 ${perms.size} 个权限"
    }

    fun formatXml() {
        val ed = editor ?: return
        val text = ed.textValue()
        val check = ProjectManifest.validate(text)
        if (!check.valid) {
            statusOk = false
            statusMsg = "第 ${maxOf(1, check.line)} 行：${check.message}"
            return
        }
        try {
            val formatted = ProjectManifest.format(text)
            val content = ed.content() ?: return
            content.replace(0, content.length, formatted)
            ed.setSelection(0)
            ed.ensureCaretVisible()
            validateNow()
            toast("已格式化")
        } catch (e: Throwable) {
            statusOk = false
            statusMsg = "格式化失败：${e.message ?: e.toString()}"
        }
    }

    fun handlePermissionClick(entry: PermDict.Entry) {
        val ed = editor ?: return
        if (included.contains(entry.fullName)) {
            locatePermission(entry)
            return
        }
        val current = ed.textValue()
        val check = ProjectManifest.validate(current)
        if (!check.valid) {
            statusOk = false
            statusMsg = "第 ${maxOf(1, check.line)} 行：${check.message}"
            toast("请先修正 XML 语法错误")
            return
        }
        if (check.permissions != null && check.permissions.contains(entry.fullName)) {
            locatePermission(entry)
            return
        }
        try {
            val updated = ProjectManifest.insertPermission(current, entry.fullName, entry.label)
            if (updated == null) {
                locatePermission(entry)
                return
            }
            var maxCommon = minOf(current.length, updated.length)
            var prefix = 0
            while (prefix < maxCommon && current[prefix] == updated[prefix]) prefix++
            var suffix = 0
            while (suffix < maxCommon - prefix &&
                current[current.length - 1 - suffix] == updated[updated.length - 1 - suffix]
            ) suffix++
            val inserted = updated.substring(prefix, updated.length - suffix)
            val content = ed.content() ?: return
            content.replace(prefix, current.length - suffix, inserted)
            val caret = minOf(content.length, prefix + inserted.length)
            ed.setSelection(caret)
            ed.ensureCaretVisible()
            validateNow()
            toast("已添加：${entry.label}")
        } catch (e: Throwable) {
            statusOk = false
            statusMsg = "插入失败：${e.message ?: e.toString()}"
            toast("插入失败")
        }
    }

    fun locatePermission(entry: PermDict.Entry) {
        val ed = editor ?: return
        val text = ed.textValue()
        var pos = text.indexOf(entry.fullName)
        if (pos < 0) pos = text.indexOf(entry.shortName)
        if (pos < 0) {
            toast("未在当前清单中找到该权限")
            return
        }
        ed.setSelection(pos)
        ed.ensureCaretVisible()
        toast("已定位：${entry.label}")
    }

    fun insertSymbol(rawToken: String) {
        val ed = editor ?: return
        if (rawToken.isEmpty()) return
        val content = ed.content() ?: return
        val token = if (rawToken == "\t") "    " else rawToken
        val length = content.length
        var start = maxOf(0, minOf(ed.selectionStart, length))
        var end = maxOf(0, minOf(ed.selectionEnd, length))
        if (end < start) {
            val tmp = start
            start = end
            end = tmp
        }
        val paired = token == "()" || token == "[]" || token == "{}"
        if (!paired) {
            content.replace(start, end, token)
            ed.setSelection(minOf(content.length, start + token.length))
            ed.ensureCaretVisible()
            return
        }
        val inner = content.toString().substring(start, end)
        content.replace(start, end, token[0] + inner + token[1])
        val caret = start + 1 + inner.length
        ed.setSelection(maxOf(0, minOf(caret, content.length)))
        ed.ensureCaretVisible()
    }

    fun saveManifest(showStatus: Boolean): Boolean {
        val ed = editor ?: return false
        val text = ed.textValue()
        val result = ProjectManifest.validate(text)
        if (!result.valid) {
            statusOk = false
            statusMsg = "第 ${maxOf(1, result.line)} 行：${result.message}（无法保存）"
            toast("清单有语法错误，无法保存")
            return false
        }
        try {
            val factory = DocumentBuilderFactory.newInstance()
            factory.isNamespaceAware = false
            val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(text)))
            val root = doc.documentElement
            val pkg = root.getAttribute("package").trim()
            if (!ProjectManifest.isValidPackage(pkg)) {
                statusOk = false
                statusMsg = "package 属性不合法，无法保存"
                toast("package 属性不合法")
                return false
            }
            config.packageName = pkg
            val codeText = root.getAttribute("android:versionCode").trim()
            codeText.toIntOrNull()?.let { if (it > 0) config.versionCode = it }
            val nameText = root.getAttribute("android:versionName").trim()
            if (nameText.isNotEmpty()) config.versionName = nameText
            val apps = root.getElementsByTagName("application")
            if (apps.length > 0) {
                val app = apps.item(0) as Element
                val labelText = app.getAttribute("android:label")
                if (labelText.isNotEmpty() && !labelText.startsWith("@")) {
                    config.name = labelText
                }
            }
            val permissions = ArrayList<String>()
            val permissionNodes = root.getElementsByTagName("uses-permission")
            for (i in 0 until permissionNodes.length) {
                val name = (permissionNodes.item(i) as Element).getAttribute("android:name")
                if (name.isNotEmpty()) permissions.add(name)
            }
            config.userPermission = permissions
            val normalized = if (text.endsWith("\n")) text else "$text\n"
            Util.writeText(ProjectManifest.fileFor(projectDir), normalized)
            // 清单里若缺少 package / versionCode / versionName / label，按刚保存的配置补齐，
            // 保证与「清单」页（app.json）显示的值一致。
            ProjectManifest.syncConfigAttributes(projectDir, config)
            writeConfig()
            savedText = text
            updateDirty()
            validateNow()
            if (showStatus) {
                statusOk = true
                statusMsg = "已保存 · 包名 ${config.packageName} · 权限 ${permissions.size} 项"
            }
            return true
        } catch (e: Throwable) {
            statusOk = false
            statusMsg = "保存失败：${e.message ?: e.toString()}"
            return false
        }
    }

    fun resetToDefault() {
        val text = ProjectManifest.resetToDefault(context, projectDir, config)
        if (text == null) {
            statusOk = false
            statusMsg = "重置失败"
            return
        }
        setEditorText(text, true)
        validateNow()
        editor?.setSelection(0)
        editor?.ensureCaretVisible()
        toast("已重置为默认模板")
    }

    private fun writeConfig() {
        val json = if (appJsonFile.isFile) {
            try {
                JSONObject(Util.readText(appJsonFile))
            } catch (_: Throwable) {
                JSONObject()
            }
        } else JSONObject()
        json.put("name", config.name ?: "")
        json.put("packageName", config.packageName ?: "")
        json.put("versionCode", config.versionCode)
        json.put("versionName", config.versionName ?: "1.0.0")
        config.theme?.let { json.put("theme", it) }
        config.modules?.let { modules ->
            val arr = JSONArray()
            for (m in modules) arr.put(m)
            json.put("modules", arr)
        }
        val perms = JSONArray()
        config.userPermission?.forEach { perms.put(it) }
        json.put("userPermission", perms)
        Util.writeText(appJsonFile, json.toString(2))
    }
}

private val SYMBOL_KEYS = arrayOf(
    "\t", "<", ">", "/", "=", "\"", "'", ":", "_", "-", "?", "@", "!", ".", ","
)

private fun symbolLabel(token: String) = if (token == "\t") "Tab" else token

@Composable
private fun ManifestEditorScreen(
    context: Context,
    projectDir: File,
    appJsonFile: File,
    config: AppConfig,
    label: String,
    onBack: () -> Unit
) {
    val controller = remember {
        ManifestController(context, projectDir, appJsonFile, config, label)
    }
    val allPermissions = remember { PermDict.common() }

    var symbolsOpen by remember { mutableStateOf(false) }
    var drawerOpen by remember { mutableStateOf(false) }
    var showAddedOnly by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var menuExpanded by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }
    var showExitDialog by remember { mutableStateOf(false) }

    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    fun hideKeyboard() {
        keyboard?.hide()
        focusManager.clearFocus()
    }

    fun handleBack() {
        if (drawerOpen) {
            drawerOpen = false
            return
        }
        hideKeyboard()
        if (!controller.dirty) {
            onBack()
            return
        }
        showExitDialog = true
    }

    BackHandler { handleBack() }

    LaunchedEffect(Unit) {
        controller.loadManifest()
    }

    val pkg = controller.config.packageName ?: ""
    val base = controller.label + if (pkg.isEmpty()) "" else " · $pkg"
    val subtitle = if (controller.dirty) "$base · 未保存" else base

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val drawerWidth = minOf(332.dp, maxWidth * 0.88f)

        FusionPage(
            title = "AndroidManifest.xml",
            subtitle = subtitle,
            onBack = { handleBack() },
            actions = {
                TextButton(onClick = {
                    hideKeyboard()
                    if (controller.saveManifest(true)) controller.toast("已保存")
                }) {
                    Text("保存")
                }
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Rounded.MoreVert, "更多")
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("格式化") },
                            onClick = {
                                menuExpanded = false
                                hideKeyboard()
                                controller.formatXml()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("搜索 / 替换") },
                            onClick = {
                                menuExpanded = false
                                hideKeyboard()
                                controller.editor?.e1()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("撤销") },
                            onClick = {
                                menuExpanded = false
                                controller.editor?.sora()?.undo()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("重做") },
                            onClick = {
                                menuExpanded = false
                                controller.editor?.sora()?.redo()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("校验清单") },
                            onClick = {
                                menuExpanded = false
                                controller.validateNow()
                                controller.toast(controller.statusMsg)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (symbolsOpen) "收起符号栏" else "展开符号栏") },
                            onClick = {
                                menuExpanded = false
                                symbolsOpen = !symbolsOpen
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("重置为默认模板") },
                            onClick = {
                                menuExpanded = false
                                showResetDialog = true
                            }
                        )
                    }
                }
            }
        ) { inner ->
            Column(Modifier.fillMaxSize().padding(inner)) {
                AndroidView(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    factory = { c ->
                        XmlEditor(c).apply {
                            setupEditor()
                            controller.attach(this)
                        }
                    }
                )
                Column {
                    Spacer(Modifier.height(1.dp).fillMaxWidth().background(
                        MaterialTheme.colorScheme.outlineVariant
                    ))
                    Row(
                        Modifier.fillMaxWidth().height(44.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Spacer(Modifier.width(14.dp))
                        Box(
                            Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (controller.statusOk) Color(0xFF2E9E4F)
                                    else MaterialTheme.colorScheme.error
                                )
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            controller.statusMsg,
                            color = if (controller.statusOk)
                                MaterialTheme.colorScheme.onSurfaceVariant
                            else MaterialTheme.colorScheme.error,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = {
                            hideKeyboard()
                            controller.editor?.clearFocus()
                            drawerOpen = true
                        }) {
                            Text("权限", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                        TextButton(onClick = { symbolsOpen = !symbolsOpen }) {
                            Text(
                                "符号",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (symbolsOpen) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    AnimatedVisibility(visible = symbolsOpen) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SYMBOL_KEYS.forEach { token ->
                                Surface(
                                    onClick = {
                                        controller.insertSymbol(token)
                                        controller.editor?.requestFocus()
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant
                                ) {
                                    Box(
                                        Modifier
                                            .height(36.dp)
                                            .widthIn(min = 40.dp)
                                            .padding(horizontal = 10.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            symbolLabel(token),
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 14.5.sp,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 权限抽屉遮罩
        AnimatedVisibility(
            visible = drawerOpen,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.32f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { drawerOpen = false }
            )
        }

        // 权限抽屉
        AnimatedVisibility(
            visible = drawerOpen,
            enter = slideInHorizontally(initialOffsetX = { it }),
            exit = slideOutHorizontally(targetOffsetX = { it }),
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 3.dp,
                shadowElevation = 12.dp,
                modifier = Modifier.width(drawerWidth).fillMaxHeight()
            ) {
                PermissionDrawer(
                    allPermissions = allPermissions,
                    included = controller.included,
                    showAddedOnly = showAddedOnly,
                    query = query,
                    onShowAddedOnly = { showAddedOnly = it },
                    onQuery = { query = it },
                    onClose = { drawerOpen = false },
                    onPick = { entry ->
                        hideKeyboard()
                        drawerOpen = false
                        controller.handlePermissionClick(entry)
                    }
                )
            }
        }
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text("重置为默认模板") },
            text = {
                Text("会用默认模板覆盖当前 AndroidManifest.xml，并保留项目名称、包名、版本与权限设置。确定继续？")
            },
            confirmButton = {
                TextButton(onClick = {
                    showResetDialog = false
                    controller.resetToDefault()
                }) { Text("重置") }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) { Text("取消") }
            }
        )
    }

    if (showExitDialog) {
        AlertDialog(
            onDismissRequest = { showExitDialog = false },
            title = { Text("内容已修改") },
            text = { Text("内容已修改，是否保存？") },
            confirmButton = {
                TextButton(onClick = {
                    showExitDialog = false
                    if (controller.saveManifest(true)) onBack()
                }) { Text("保存") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        showExitDialog = false
                        onBack()
                    }) { Text("不保存") }
                    TextButton(onClick = { showExitDialog = false }) { Text("取消") }
                }
            }
        )
    }
}

@Composable
private fun PermissionDrawer(
    allPermissions: List<PermDict.Entry>,
    included: Set<String>,
    showAddedOnly: Boolean,
    query: String,
    onShowAddedOnly: (Boolean) -> Unit,
    onQuery: (String) -> Unit,
    onClose: () -> Unit,
    onPick: (PermDict.Entry) -> Unit
) {
    val needle = query.trim().lowercase(Locale.ROOT)
    val filtered = remember(allPermissions, included, showAddedOnly, needle) {
        allPermissions.filter { entry ->
            if (showAddedOnly && !included.contains(entry.fullName)) return@filter false
            if (needle.isEmpty()) return@filter true
            entry.label.lowercase(Locale.ROOT).contains(needle) ||
                entry.shortName.lowercase(Locale.ROOT).contains(needle) ||
                entry.fullName.lowercase(Locale.ROOT).contains(needle) ||
                entry.description.lowercase(Locale.ROOT).contains(needle)
        }
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "添加权限",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onClose) {
                Icon(Icons.Rounded.Close, "关闭")
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DrawerTab("全部权限", selected = !showAddedOnly, Modifier.weight(1f)) {
                onShowAddedOnly(false)
            }
            DrawerTab("已添加", selected = showAddedOnly, Modifier.weight(1f)) {
                onShowAddedOnly(true)
            }
        }
        OutlinedTextField(
            value = query,
            onValueChange = onQuery,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            placeholder = { Text("搜索权限：名称 / 权限 / 说明", fontSize = 13.5.sp) },
            leadingIcon = { Icon(Icons.Rounded.Search, null, Modifier.size(18.dp)) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQuery("") }) {
                        Icon(Icons.Rounded.Clear, "清除", Modifier.size(18.dp))
                    }
                }
            },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium,
            shape = RoundedCornerShape(12.dp)
        )
        if (filtered.isEmpty()) {
            Text(
                "没有匹配的权限",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp)
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                items(filtered, key = { it.fullName }) { entry ->
                    val added = included.contains(entry.fullName)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onPick(entry) }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(
                                    if (added) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                if (added) Icons.Rounded.Check else Icons.Rounded.Add,
                                null,
                                tint = if (added) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                entry.label,
                                fontSize = 14.5.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(1.dp))
                            Text(
                                if (entry.description.isEmpty()) entry.shortName
                                else "${entry.shortName} · ${entry.description}",
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerTab(text: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(38.dp),
        shape = RoundedCornerShape(10.dp),
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer
        else Color.Transparent
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
