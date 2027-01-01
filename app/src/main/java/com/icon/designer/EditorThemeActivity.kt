package com.icon.designer

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.android.aluaide.next.FusionPage
import com.android.aluaide.next.setFusionPage
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 编辑器配色编辑页（Kotlin + Compose 重写）。
 *
 * 数据仍复用 com.icon.designer.EditorTheme / EditorThemeStore：
 * 颜色槽位、默认配色、JSON 结构与持久化位置完全不变，
 * 编辑结果实时写回编辑器（与旧版一致：220ms 防抖后 apply + refresh）。
 */
class EditorThemeActivity : ComponentActivity() {

    private var resumeTick by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setFusionPage {
            EditorThemeScreen(resumeTick = resumeTick, onBack = { finish() })
        }
    }

    override fun onResume() {
        super.onResume()
        resumeTick++
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditorThemeScreen(resumeTick: Int, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var themeData by remember { mutableStateOf(EditorThemeStore.load(ctx)) }
    var night by remember { mutableStateOf(Theme.isNight(ctx)) }
    var follow by remember { mutableStateOf(themeData.followSystem) }
    var version by remember { mutableIntStateOf(0) }
    var picking by remember { mutableStateOf<EditorTheme.Slot?>(null) }
    var pushJob by remember { mutableStateOf<Job?>(null) }

    fun pushToEditor() {
        val editor = currentEditor() ?: return
        val appNight = Theme.isNight(ctx)
        val scheme = EditorThemeStore.colorSchemeOf(editor)
        if (scheme != null) EditorThemeStore.apply(ctx, scheme, appNight)
        EditorThemeStore.refresh(editor, appNight)
    }

    fun schedulePush(delayMs: Long) {
        pushJob?.cancel()
        pushJob = scope.launch {
            if (delayMs > 0) delay(delayMs)
            pushToEditor()
        }
    }

    fun persist(delayMs: Long = 220) {
        EditorThemeStore.save(ctx, themeData)
        version++
        schedulePush(delayMs)
    }

    // 页面进入 / 回到前台时立即同步到编辑器（对应旧版 onResume → schedulePush(0)）
    LaunchedEffect(resumeTick) {
        schedulePush(0)
    }
    DisposableEffect(Unit) {
        onDispose { pushJob?.cancel() }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data
        if (result.resultCode == Activity.RESULT_OK && uri != null) {
            val ok = writeText(ctx, uri, themeData.toJson())
            toast(ctx, if (ok) "已导出配色" else "导出失败")
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data
        if (result.resultCode == Activity.RESULT_OK && uri != null) {
            val text = readText(ctx, uri)
            if (text != null && text.contains("\"light\"") && text.contains("\"dark\"")) {
                val loaded = EditorTheme.fromJson(text)
                EditorThemeStore.save(ctx, loaded)
                themeData = loaded
                night = Theme.isNight(ctx)
                follow = loaded.followSystem
                version++
                schedulePush(220)
                toast(ctx, "已导入配色")
            } else {
                toast(ctx, "不是有效的配色文件")
            }
        }
    }

    fun exportJson() {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("application/json")
            .putExtra(Intent.EXTRA_TITLE, "editor-theme.json")
        try {
            exportLauncher.launch(intent)
        } catch (_: Throwable) {
            toast(ctx, "系统没有文件选择器")
        }
    }

    fun pickJson() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*")
        try {
            importLauncher.launch(intent)
        } catch (_: Throwable) {
            toast(ctx, "系统没有文件选择器")
        }
    }

    fun resetCurrent() {
        themeData.reset(night)
        EditorThemeStore.save(ctx, themeData)
        version++
        schedulePush(220)
        toast(ctx, if (night) "深色已恢复默认" else "浅色已恢复默认")
    }

    fun switchTab(dark: Boolean) {
        if (night == dark) return
        night = dark
    }

    fun toggleFollow() {
        themeData.followSystem = !themeData.followSystem
        follow = themeData.followSystem
        EditorThemeStore.save(ctx, themeData)
        if (themeData.followSystem) {
            val systemNight = Theme.isNight(ctx)
            if (systemNight != night) {
                night = systemNight
                version++
                schedulePush(220)
            }
        }
    }

    val groups = remember { EditorTheme.SLOTS.toList().groupBy { it.group } }

    FusionPage(
        title = "编辑器配色",
        onBack = onBack,
        actions = {
            TextButton(onClick = { resetCurrent() }) { Text("重置") }
        }
    ) { inner ->
        Column(Modifier.fillMaxSize().padding(inner)) {
            TabRow(
                selectedTabIndex = if (night) 1 else 0,
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                Tab(
                    selected = !night,
                    onClick = { switchTab(false) },
                    text = { Text("浅色") }
                )
                Tab(
                    selected = night,
                    onClick = { switchTab(true) },
                    text = { Text("深色") }
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 28.dp)
            ) {
                item(key = "preview") {
                    ThemePreview(
                        themeData = themeData,
                        night = night,
                        version = version,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp)
                    )
                }
                item(key = "follow") {
                    FollowSystemRow(
                        follow = follow,
                        onToggle = { toggleFollow() },
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)
                    )
                }
                groups.forEach { (group, slots) ->
                    item(key = "group_$group") {
                        // 读取 version，保证任意槽位改色后本组所有行都刷新
                        val v = version
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                            Text(
                                group,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 8.dp)
                            )
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface,
                                tonalElevation = 1.dp
                            ) {
                                Column {
                                    slots.forEachIndexed { index, slot ->
                                        if (index > 0) {
                                            HorizontalDivider(
                                                color = MaterialTheme.colorScheme.outlineVariant,
                                                modifier = Modifier.padding(start = 58.dp)
                                            )
                                        }
                                        ColorRow(
                                            slot = slot,
                                            color = themeData.color(night, slot.index),
                                            version = v,
                                            onClick = { picking = slot }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                item(key = "io") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedButton(onClick = { pickJson() }, modifier = Modifier.weight(1f)) {
                            Text("导入 JSON")
                        }
                        OutlinedButton(onClick = { exportJson() }, modifier = Modifier.weight(1f)) {
                            Text("导出 JSON")
                        }
                    }
                }
            }
        }
    }

    picking?.let { slot ->
        ColorPickerDialog(
            initial = themeData.color(night, slot.index),
            onDismiss = { picking = null },
            onPicked = { color ->
                themeData.setColor(night, slot.index, color)
                picking = null
                persist()
            }
        )
    }
}

@Composable
private fun FollowSystemRow(follow: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onToggle() }
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("跟随系统深色模式", fontSize = 15.sp)
                Text(
                    if (follow) "开" else "关",
                    fontSize = 12.sp,
                    color = if (follow) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = follow, onCheckedChange = { onToggle() })
        }
    }
}

@Composable
private fun ColorRow(
    slot: EditorTheme.Slot,
    color: Int,
    @Suppress("UNUSED_PARAMETER") version: Int,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(color))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(slot.label, fontSize = 15.sp)
            Spacer(Modifier.height(1.dp))
            Text(
                "槽${slot.index}  ·  ${EditorTheme.hexShort(color)}",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            Icons.Rounded.KeyboardArrowRight,
            null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

// ===== 代码预览 =====

private data class PreviewSeg(val text: String, val slot: Int, val hl: Int = 0)

private val previewCode: List<List<PreviewSeg>> = listOf(
    listOf(
        PreviewSeg("local ", 21),
        PreviewSeg("function ", 21),
        PreviewSeg("greet", 27),
        PreviewSeg("(", 23, 2),
        PreviewSeg("name", 25),
        PreviewSeg(")", 23)
    ),
    listOf(PreviewSeg("-- say hello", 22)),
    listOf(
        PreviewSeg("print", 27),
        PreviewSeg("(", 23),
        PreviewSeg("\"hello \"", 24, 1),
        PreviewSeg(" .. ", 23),
        PreviewSeg("name", 25),
        PreviewSeg(")", 23)
    ),
    listOf(
        PreviewSeg("return ", 21),
        PreviewSeg("name", 26)
    )
)

private const val PREVIEW_CURRENT_LINE = 2

@Composable
private fun ThemePreview(
    themeData: EditorTheme,
    night: Boolean,
    @Suppress("UNUSED_PARAMETER") version: Int,
    modifier: Modifier = Modifier
) {
    val measurer = rememberTextMeasurer()
    Canvas(modifier.fillMaxWidth().height(196.dp)) {
        val w = size.width
        val h = size.height
        val radius = 10.dp.toPx()
        val path = Path().apply { addRoundRect(RoundRect(0f, 0f, w, h, CornerRadius(radius, radius))) }
        clipPath(path) {
            drawRect(Color(themeData.color(night, 4)))

            val top = 14.dp.toPx()
            val left = 14.dp.toPx()
            val lineH = 22.dp.toPx()
            val noW = 26.dp.toPx()
            val gap = 8.dp.toPx()

            previewCode.forEachIndexed { lineIdx, segs ->
                val lineTop = top + lineIdx * lineH
                val isCurrent = lineIdx == PREVIEW_CURRENT_LINE
                if (isCurrent) {
                    drawRect(
                        Color(themeData.color(night, 9)),
                        topLeft = Offset(0f, lineTop),
                        size = Size(w, lineH)
                    )
                }
                val noStyle = TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = Color(themeData.color(night, if (isCurrent) 45 else 2))
                )
                val noLayout = measurer.measure("${lineIdx + 1}", style = noStyle, softWrap = false)
                drawText(
                    noLayout,
                    topLeft = Offset(
                        left + noW - noLayout.size.width,
                        lineTop + (lineH - noLayout.size.height) / 2f
                    )
                )

                var x = left + noW + gap
                for (seg in segs) {
                    val bgSlot = when (seg.hl) {
                        1 -> 6
                        2 -> 41
                        else -> 0
                    }
                    val fgSlot = if (seg.hl == 1) 30 else seg.slot
                    val style = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        color = Color(themeData.color(night, fgSlot))
                    )
                    val layout = measurer.measure(seg.text, style = style, softWrap = false)
                    if (bgSlot != 0) {
                        drawRect(
                            Color(themeData.color(night, bgSlot)),
                            topLeft = Offset(x - 1.dp.toPx(), lineTop + 2.dp.toPx()),
                            size = Size(layout.size.width + 2.dp.toPx(), lineH - 4.dp.toPx())
                        )
                    }
                    drawText(
                        layout,
                        topLeft = Offset(x, lineTop + (lineH - layout.size.height) / 2f)
                    )
                    x += layout.size.width
                }
            }

            // 补全窗示意
            val pw = 156.dp.toPx()
            val ph = 56.dp.toPx()
            val px = w - pw - 10.dp.toPx()
            val py = h - ph - 10.dp.toPx()
            if (py >= 70.dp.toPx()) {
                val cr = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                drawRoundRect(
                    Color(themeData.color(night, 19)),
                    topLeft = Offset(px, py),
                    size = Size(pw, ph),
                    cornerRadius = cr
                )
                drawRoundRect(
                    Color(themeData.color(night, 20)),
                    topLeft = Offset(px, py),
                    size = Size(pw, ph),
                    cornerRadius = cr,
                    style = Stroke(1.dp.toPx())
                )
                drawRect(
                    Color(themeData.color(night, 44)),
                    topLeft = Offset(px + 1.dp.toPx(), py + 1.dp.toPx()),
                    size = Size(pw - 2.dp.toPx(), 27.dp.toPx())
                )
                val style1 = TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = Color(themeData.color(night, 42))
                )
                val l1 = measurer.measure("print", style = style1, softWrap = false)
                drawText(l1, topLeft = Offset(px + 10.dp.toPx(), py + 18.dp.toPx()))

                val style2 = TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = Color(themeData.color(night, 43))
                )
                val l2 = measurer.measure("function print(...)", style = style2, softWrap = false)
                drawText(l2, topLeft = Offset(px + 10.dp.toPx(), py + 42.dp.toPx()))
            }
        }
    }
}

// ===== 颜色选择器 =====

private val colorPresets = intArrayOf(
    0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFFF44336.toInt(), 0xFFE91E63.toInt(),
    0xFF9C27B0.toInt(), 0xFF673AB7.toInt(), 0xFF3F51B5.toInt(), 0xFF2196F3.toInt(),
    0xFF03A9F4.toInt(), 0xFF00BCD4.toInt(), 0xFF009688.toInt(), 0xFF4CAF50.toInt(),
    0xFF8BC34A.toInt(), 0xFFCDDC39.toInt(), 0xFFFFEB3B.toInt(), 0xFFFFC107.toInt(),
    0xFFFF9800.toInt(), 0xFFFF5722.toInt(), 0xFF795548.toInt(), 0xFF607D8B.toInt()
)

private fun hexOf(color: Int): String =
    if (AndroidColor.alpha(color) == 255) {
        String.format("#%06X", color and 0xFFFFFF)
    } else {
        String.format("#%08X", color)
    }

private fun parseHex(raw: String): Int? {
    var s = raw.trim()
    if (s.isEmpty()) return null
    if (!s.startsWith("#")) s = "#$s"
    return try {
        val c = AndroidColor.parseColor(s)
        if (s.length == 7) c or 0xFF000000.toInt() else c
    } catch (_: IllegalArgumentException) {
        null
    }
}

@Composable
private fun ColorPickerDialog(
    initial: Int,
    onDismiss: () -> Unit,
    onPicked: (Int) -> Unit
) {
    val initHsv = remember(initial) {
        FloatArray(3).also { AndroidColor.colorToHSV(initial, it) }
    }
    var hue by remember { mutableFloatStateOf(initHsv[0]) }
    var sat by remember { mutableFloatStateOf(initHsv[1]) }
    var value by remember { mutableFloatStateOf(initHsv[2]) }
    var alpha by remember { mutableFloatStateOf(AndroidColor.alpha(initial) / 255f) }
    var hexFocused by remember { mutableStateOf(false) }
    var hexInput by remember { mutableStateOf("") }

    val current = remember(hue, sat, value, alpha) {
        AndroidColor.HSVToColor(
            (alpha * 255f).roundToInt().coerceIn(0, 255),
            floatArrayOf(hue, sat, value)
        )
    }
    val hexShown = if (hexFocused) hexInput else hexOf(current)

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .heightIn(max = 620.dp)
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    "选择颜色",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(12.dp))

                // 预览 + HEX 输入
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(current))
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant,
                                RoundedCornerShape(12.dp)
                            )
                    )
                    Spacer(Modifier.width(12.dp))
                    OutlinedTextField(
                        value = hexShown,
                        onValueChange = { raw ->
                            hexFocused = true
                            hexInput = raw
                            parseHex(raw)?.let { parsed ->
                                val hsv = FloatArray(3)
                                AndroidColor.colorToHSV(parsed, hsv)
                                hue = hsv[0]
                                sat = hsv[1]
                                value = hsv[2]
                                alpha = AndroidColor.alpha(parsed) / 255f
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .onFocusChanged { state ->
                                if (!state.isFocused && hexFocused) {
                                    hexFocused = false
                                    hexInput = ""
                                }
                            },
                        label = { Text("HEX") },
                        placeholder = { Text("如 #FF5722") },
                        singleLine = true
                    )
                }
                Spacer(Modifier.height(14.dp))

                // 饱和度 / 明度面板
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .pointerInputSaturation(
                            onPick = { pos, w, h ->
                                sat = (pos.x / w.coerceAtLeast(1f)).coerceIn(0f, 1f)
                                value = (1f - pos.y / h.coerceAtLeast(1f)).coerceIn(0f, 1f)
                            }
                        )
                ) {
                    val pure = Color(AndroidColor.HSVToColor(floatArrayOf(hue, 1f, 1f)))
                    drawRect(Brush.horizontalGradient(listOf(Color.White, pure)))
                    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))

                    val cx = sat * size.width
                    val cy = (1f - value) * size.height
                    drawCircle(
                        color = Color.White,
                        radius = 9.dp.toPx(),
                        center = Offset(cx, cy),
                        style = Stroke(2.dp.toPx())
                    )
                    drawCircle(
                        color = Color.Black.copy(alpha = 0.45f),
                        radius = 10.5.dp.toPx(),
                        center = Offset(cx, cy),
                        style = Stroke(1.dp.toPx())
                    )
                }
                Spacer(Modifier.height(12.dp))

                // 色相条
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(22.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .pointerInputHue(
                            onPick = { x, w ->
                                hue = (x / w.coerceAtLeast(1f)).coerceIn(0f, 1f) * 360f
                            }
                        )
                ) {
                    drawRect(
                        Brush.horizontalGradient(
                            listOf(
                                Color(0xFFFF0000), Color(0xFFFFFF00), Color(0xFF00FF00),
                                Color(0xFF00FFFF), Color(0xFF0000FF), Color(0xFFFF00FF),
                                Color(0xFFFF0000)
                            )
                        )
                    )
                    val hx = (hue / 360f).coerceIn(0f, 1f) * size.width
                    drawCircle(
                        color = Color.White,
                        radius = 9.dp.toPx(),
                        center = Offset(hx, size.height / 2f),
                        style = Stroke(2.dp.toPx())
                    )
                    drawCircle(
                        color = Color.Black.copy(alpha = 0.45f),
                        radius = 10.5.dp.toPx(),
                        center = Offset(hx, size.height / 2f),
                        style = Stroke(1.dp.toPx())
                    )
                }
                Spacer(Modifier.height(10.dp))

                // 透明度条
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(22.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .pointerInputAlpha(
                            onPick = { x, w ->
                                alpha = (x / w.coerceAtLeast(1f)).coerceIn(0f, 1f)
                            }
                        )
                ) {
                    val cell = 6.dp.toPx()
                    var y = 0f
                    var row = 0
                    while (y < size.height) {
                        var x = 0f
                        var dark = row % 2 == 0
                        while (x < size.width) {
                            drawRect(
                                if (dark) Color(0xFFCCCCCC) else Color(0xFFFFFFFF),
                                topLeft = Offset(x, y),
                                size = Size(cell, cell)
                            )
                            x += cell
                            dark = !dark
                        }
                        y += cell
                        row++
                    }
                    val base = Color(AndroidColor.HSVToColor(floatArrayOf(hue, sat, value)))
                    drawRect(
                        Brush.horizontalGradient(
                            listOf(base.copy(alpha = 0f), base.copy(alpha = 1f))
                        )
                    )
                    val ax = alpha.coerceIn(0f, 1f) * size.width
                    drawCircle(
                        color = Color.White,
                        radius = 9.dp.toPx(),
                        center = Offset(ax, size.height / 2f),
                        style = Stroke(2.dp.toPx())
                    )
                    drawCircle(
                        color = Color.Black.copy(alpha = 0.45f),
                        radius = 10.5.dp.toPx(),
                        center = Offset(ax, size.height / 2f),
                        style = Stroke(1.dp.toPx())
                    )
                }
                Spacer(Modifier.height(14.dp))

                // 预设色
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    colorPresets.toList().chunked(10).forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            row.forEach { preset ->
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(Color(preset))
                                        .border(
                                            1.dp,
                                            MaterialTheme.colorScheme.outlineVariant,
                                            CircleShape
                                        )
                                        .clickable {
                                            val hsv = FloatArray(3)
                                            AndroidColor.colorToHSV(preset, hsv)
                                            hue = hsv[0]
                                            sat = hsv[1]
                                            value = hsv[2]
                                            alpha = AndroidColor.alpha(preset) / 255f
                                            hexFocused = false
                                            hexInput = ""
                                        }
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) { Text("取消") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { onPicked(current) }) { Text("确定") }
                }
            }
        }
    }
}

/** 在指定区域上按下/拖动时持续回传坐标（用于取色面板）。 */
private fun Modifier.pointerInputSaturation(onPick: (Offset, Float, Float) -> Unit): Modifier =
    this.then(
        Modifier.dragTap { pos, size ->
            onPick(pos, size.width.toFloat(), size.height.toFloat())
        }
    )

private fun Modifier.pointerInputHue(onPick: (Float, Float) -> Unit): Modifier =
    this.then(
        Modifier.dragTap { pos, size ->
            onPick(pos.x, size.width.toFloat())
        }
    )

private fun Modifier.pointerInputAlpha(onPick: (Float, Float) -> Unit): Modifier =
    this.then(
        Modifier.dragTap { pos, size ->
            onPick(pos.x, size.width.toFloat())
        }
    )

private fun Modifier.dragTap(onPick: (Offset, Size) -> Unit): Modifier =
    this.then(
        Modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                onPick(down.position, Size(size.width.toFloat(), size.height.toFloat()))
                down.consume()
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull() ?: break
                    if (!change.pressed) break
                    onPick(change.position, Size(size.width.toFloat(), size.height.toFloat()))
                    change.consume()
                }
            }
        }
    )

// ===== 工具方法 =====

/** 通过反射取当前编辑器实例（EditorThemeSheet.editor() 为包内可见静态方法）。 */
private fun currentEditor(): Any? = try {
    val method = EditorThemeSheet::class.java.getDeclaredMethod("editor")
    method.isAccessible = true
    method.invoke(null)
} catch (_: Throwable) {
    null
}

private fun readText(ctx: Context, uri: Uri): String? = try {
    ctx.contentResolver.openInputStream(uri)?.use { input ->
        String(input.readBytes(), Charsets.UTF_8)
    }
} catch (_: Throwable) {
    null
}

private fun writeText(ctx: Context, uri: Uri, text: String): Boolean = try {
    ctx.contentResolver.openOutputStream(uri)?.use { out ->
        out.write(text.toByteArray(Charsets.UTF_8))
        true
    } ?: false
} catch (_: Throwable) {
    false
}

private fun toast(ctx: Context, message: String) {
    Toast.makeText(ctx, message, Toast.LENGTH_SHORT).show()
}
