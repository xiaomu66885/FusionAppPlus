package com.android.aluaide.next

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.android.aluaide.ui.view.luaeditor.LuaEditor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.regex.Pattern

/**
 * 手册页：解析 assets/document/foundation.txt 中的《《标题》》《《内容》》对。
 * 阅读区直接复用项目内置的 Sora 代码编辑器（LuaEditor + LuaSyntaxHighlighter），
 * 以只读模式展示内容，不再自写高亮逻辑。
 */
class ManualActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setFusionPage { ManualScreen(onBack = { finish() }) }
    }
}

private data class DocItem(val title: String, val content: String) {
    val preview: String = buildPreview(content)

    private companion object {
        fun buildPreview(src: String): String {
            if (src.isEmpty()) return ""
            val sb = StringBuilder(src.length)
            var lastSpace = false
            for (ch in src) {
                if (ch == '\n' || ch == '\r' || ch == '\t' || ch == ' ') {
                    if (!lastSpace) sb.append(' ')
                    lastSpace = true
                } else {
                    sb.append(ch)
                    lastSpace = false
                }
            }
            return sb.toString().trim()
        }
    }
}

private val DOCUMENT_PATTERN = Pattern.compile("《《(.*?)》》", Pattern.DOTALL)
private fun loadDocuments(context: Context): List<DocItem> {
    val items = ArrayList<DocItem>()
    try {
        val text = context.assets.open("document/foundation.txt")
            .bufferedReader(Charsets.UTF_8).use { it.readText() }
        val matcher = DOCUMENT_PATTERN.matcher(text)
        val tokens = ArrayList<String>()
        while (matcher.find()) {
            tokens.add(matcher.group(1)?.trim() ?: "")
        }
        var i = 0
        while (i + 1 < tokens.size) {
            items.add(DocItem(tokens[i], tokens[i + 1]))
            i += 2
        }
        if (items.isEmpty()) {
            items.add(DocItem("暂无数据", "文档中没有找到有效内容"))
        }
    } catch (e: Exception) {
        items.add(DocItem("加载失败", "无法读取文档文件: ${e.message}"))
    }
    return items
}

@Composable
private fun ManualScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var docs by remember { mutableStateOf<List<DocItem>?>(null) }
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<DocItem?>(null) }

    LaunchedEffect(Unit) {
        docs = withContext(Dispatchers.IO) { loadDocuments(ctx) }
    }

    val filtered: List<DocItem> = remember(docs, query) {
        val source = docs
        if (source == null) {
            emptyList()
        } else {
            val q = query.trim().lowercase(Locale.getDefault())
            if (q.isEmpty()) source else source.filter {
                it.title.lowercase(Locale.getDefault()).contains(q) ||
                    it.content.lowercase(Locale.getDefault()).contains(q)
            }
        }
    }

    FusionPage(title = "手册", onBack = onBack) { inner ->
        Column(Modifier.fillMaxSize().padding(inner)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                placeholder = { Text("搜索标题或内容…") },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Rounded.Clear, "清除")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp)
            )
            val list = docs
            if (list == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (filtered.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "未找到匹配的内容",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 32.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filtered) { doc ->
                        Card(
                            onClick = { selected = doc },
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surface
                            ),
                            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(16.dp)) {
                                Text(
                                    doc.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    doc.preview,
                                    style = MaterialTheme.typography.bodyMedium,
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

    selected?.let { doc ->
        // 用普通 Dialog 承载阅读面板，而不是 ModalBottomSheet：
        // BottomSheet 的下滑关闭手势会和编辑器里拖动选择光标、上下滚动抢触摸事件。
        Dialog(
            onDismissRequest = { selected = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier
                        .matchParentSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { selected = null }
                )
                Surface(
                    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 2.dp,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .pointerInput(Unit) { detectTapGestures { } }
                ) {
                    ManualSheet(doc, onClose = { selected = null })
                }
            }
        }
    }
}

/** 编译期桩类未暴露的编辑控制方法，运行时真实类存在，这里用反射调用。 */
private fun LuaEditor.invokeBool(name: String, value: Boolean) {
    try {
        javaClass.getMethod(name, Boolean::class.javaPrimitiveType).invoke(this, value)
    } catch (_: Throwable) {
    }
}

private fun LuaEditor.invokeInt(name: String, value: Int) {
    try {
        javaClass.getMethod(name, Int::class.javaPrimitiveType).invoke(this, value)
    } catch (_: Throwable) {
    }
}

private data class ManualPalette(
    val dark: Boolean,
    val background: Int,
    val text: Int,
    val lineNumber: Int,
    val divider: Int
)

/** 只读代码编辑器：复用内核 Sora LuaEditor（自带 Lua 语法高亮），配色跟随应用主题。 */
private class ManualCodeEditor(context: Context) : LuaEditor(context) {
    private var palette: ManualPalette? = null

    override fun applyThemeByMode() {
        palette?.let { applyPalette(it) }
    }

    fun applyPalette(p: ManualPalette) {
        palette = p
        setDark(p.dark)
        val scheme = colorScheme ?: return
        scheme.setColor(4, p.background)        // WHOLE_BACKGROUND
        scheme.setColor(3, p.background)        // LINE_NUMBER_BACKGROUND
        scheme.setColor(16, p.background)       // LINE_NUMBER_PANEL
        scheme.setColor(2, p.lineNumber)        // LINE_NUMBER
        scheme.setColor(17, p.lineNumber)       // LINE_NUMBER_PANEL_TEXT
        scheme.setColor(1, p.divider)           // LINE_DIVIDER
        scheme.setColor(14, p.divider)          // BLOCK_LINE
        scheme.setColor(9, p.background)        // CURRENT_LINE
        scheme.setColor(5, p.text)              // TEXT
        scheme.setColor(19, p.background)       // COMPLETION_WND_BACKGROUND
        scheme.setColor(42, p.text)             // TEXT_SELECTED
        setBackgroundColor(p.background)
    }
}

@Composable
private fun ManualSheet(doc: DocItem, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val dark = Kernel.isNight(ctx)
    val scheme = MaterialTheme.colorScheme
    val palette = ManualPalette(
        dark = dark,
        background = scheme.surfaceContainerLow.toArgb(),
        text = scheme.onSurface.toArgb(),
        lineNumber = scheme.onSurfaceVariant.toArgb(),
        divider = scheme.outlineVariant.toArgb()
    )
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                doc.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("LuaCode", doc.content))
                Toast.makeText(ctx, "内容已复制到剪贴板", Toast.LENGTH_SHORT).show()
            }) { Text("复制") }
            TextButton(onClick = onClose) { Text("关闭") }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .heightIn(min = 200.dp, max = 520.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(scheme.surfaceContainerLow)
        ) {
            AndroidView(
                modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp, max = 520.dp),
                factory = { context ->
                    ManualCodeEditor(context).apply {
                        invokeBool("setEditable", false)
                        invokeBool("setUndoEnabled", false)
                        invokeBool("setSoftKeyboardEnabled", false)
                        invokeBool("setHighlightCurrentLine", false)
                        invokeBool("setWordwrap", true)
                        invokeBool("setScrollBarEnabled", true)
                        invokeInt("setTabWidth", 4)
                        setLineNumberEnabled(true)
                        setTextSize(13f)
                        applyPalette(palette)
                        setText(doc.content)
                    }
                },
                update = { editor ->
                    editor.applyPalette(palette)
                    if (editor.text?.toString() != doc.content) editor.setText(doc.content)
                }
            )
        }
    }
}
