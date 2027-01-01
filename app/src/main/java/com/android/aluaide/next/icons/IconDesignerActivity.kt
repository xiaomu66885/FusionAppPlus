package com.android.aluaide.next.icons

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.android.aluaide.next.FusionPage
import com.android.aluaide.next.setFusionPage
import com.icon.designer.IconEntry
import com.icon.designer.IconRepository
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

/**
 * 图标设计器（由原 com.icon.designer.IconDesignerActivity.java 转换重写）。
 *
 * - 界面使用 Compose + Material3，骨架与主界面等页面保持一致；
 * - 渲染沿用 [IconDesignRenderer] / [IconDesignView]（原 DesignState/DesignCanvas 的 Kotlin 版本）；
 * - 外部契约保持不变：callingActivity 非空时主按钮为「保存」，输出 192px PNG 并以 file:// Uri 回传；
 *   否则为「导出」，输出 6 种密度的 mipmap 目录；
 * - 支持从图标仓库通过 EXTRA_ICON_SVG 预载图标，也兼容 ACTION_SEND + Intent.data 传入外部图片。
 */
class IconDesignerActivity : ComponentActivity() {

    private val state = IconDesignState()
    private var needReturn = false
    private var returning = false
    private var lastReturnAt = 0L
    private var busy by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        needReturn = callingActivity != null
        if (savedInstanceState == null) {
            loadInitialContent()
        }
        setFusionPage {
            DesignerScreen(
                state = state,
                needReturn = needReturn,
                busy = busy,
                onBack = {
                    setResult(RESULT_CANCELED)
                    finish()
                },
                onReset = ::resetDesign,
                onPrimary = {
                    if (needReturn) returnResult() else exportDensities()
                },
                onPicked = ::applyPickedIcon
            )
        }
    }

    // ==================== Intent 输入 ====================

    private fun loadInitialContent() {
        val it0 = intent
        val svg = it0?.getStringExtra(EXTRA_ICON_SVG)
        if (!svg.isNullOrBlank()) {
            val name = it0.getStringExtra(EXTRA_ICON_NAME) ?: "icon"
            val category = it0.getStringExtra(EXTRA_ICON_CATEGORY) ?: "local"
            Thread({
                val entry = runCatching { IconRepository.parseSvg(category, name, svg) }.getOrNull()
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    if (entry != null) {
                        state.icon = entry
                        state.inputBitmap = null
                    } else {
                        toast("图标解析失败")
                    }
                }
            }, "icon-load-svg").start()
            return
        }
        val uri = it0?.data ?: return
        Thread({
            val bmp = decodeUriBitmap(uri)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (bmp != null) {
                    state.inputBitmap = bmp
                    state.icon = null
                } else {
                    toast("无法读取外部图片")
                }
            }
        }, "icon-load-image").start()
    }

    private fun decodeUriBitmap(uri: Uri): Bitmap? {
        var bmp: Bitmap? = null
        try {
            contentResolver.openInputStream(uri)?.use { input ->
                bmp = BitmapFactory.decodeStream(input)
            }
            if (bmp == null) {
                val path = uri.path
                if (!path.isNullOrEmpty()) bmp = BitmapFactory.decodeFile(path)
            }
        } catch (_: Exception) {
            // 外部 Uri 不可读或格式不支持时静默降级
        }
        return bmp
    }

    private fun applyPickedIcon(icon: IconEntry) {
        state.icon = icon
        state.inputBitmap = null
        toast("已添加：${icon.name}")
    }

    private fun resetDesign() {
        state.reset()
        toast("已恢复默认样式")
    }

    // ==================== 导出（多密度 PNG） ====================

    private fun exportDensities() {
        if (busy) return
        busy = true
        toast("正在导出 6 种密度…")
        Thread({
            var folder: File? = null
            var error: String? = null
            try {
                val sizes = intArrayOf(48, 72, 96, 144, 192, 512)
                val dirs = arrayOf(
                    "mipmap-mdpi", "mipmap-hdpi", "mipmap-xhdpi",
                    "mipmap-xxhdpi", "mipmap-xxxhdpi", "play-512"
                )
                val base = getExternalFilesDir("myicon") ?: File(cacheDir, "myicon")
                val dir = File(base, System.currentTimeMillis().toString())
                dir.mkdirs()
                for (i in sizes.indices) {
                    val sub = File(dir, dirs[i])
                    sub.mkdirs()
                    val rendered = IconDesignRenderer.renderToBitmap(state, sizes[i])
                    FileOutputStream(File(sub, "ic_launcher.png")).use { fos ->
                        rendered.compress(Bitmap.CompressFormat.PNG, 100, fos)
                        fos.flush()
                    }
                }
                folder = dir
            } catch (e: Exception) {
                error = e.message ?: "未知错误"
            }
            runOnUiThread {
                busy = false
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (error != null) toast("保存失败：$error")
                else toast("已导出 6 种密度：${folder?.absolutePath}")
            }
        }, "icon-export").start()
    }

    // ==================== 结果回传 ====================

    private fun returnResult() {
        if (returning || isFinishing || busy) return
        val now = System.currentTimeMillis()
        if (now - lastReturnAt < 500L) return
        returning = true
        lastReturnAt = now
        busy = true
        Thread({
            val base = externalCacheDir ?: cacheDir
            val file = File(File(base, "temporary"), "ic_launcher_$now.png")
            var error: String? = null
            try {
                file.parentFile?.mkdirs()
                val rendered = IconDesignRenderer.renderToBitmap(state, 192)
                FileOutputStream(file).use { fos ->
                    rendered.compress(Bitmap.CompressFormat.PNG, 100, fos)
                    fos.flush()
                }
            } catch (e: Exception) {
                error = e.message ?: "画布渲染结果为空"
            }
            runOnUiThread {
                busy = false
                if (error != null) {
                    returning = false
                    lastReturnAt = 0L
                    if (!isFinishing) toast("回传失败：$error")
                } else if (!isFinishing) {
                    val data = Intent().setData(Uri.fromFile(file))
                    setResult(RESULT_OK, data)
                    finish()
                }
            }
        }, "icon-return").start()
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    companion object {
        const val EXTRA_ICON_SVG = "icon_svg"
        const val EXTRA_ICON_NAME = "icon_name"
        const val EXTRA_ICON_CATEGORY = "icon_category"
    }
}

// ==================== 颜色选择目标 ====================

private enum class ColorSlot {
    MASK_BG_QUICK, MASK_BG, MASK_END, ICON_COLOR, ICON_END, SHADOW
}

// ==================== 页面 ====================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DesignerScreen(
    state: IconDesignState,
    needReturn: Boolean,
    busy: Boolean,
    onBack: () -> Unit,
    onReset: () -> Unit,
    onPrimary: () -> Unit,
    onPicked: (IconEntry) -> Unit
) {
    var mode by remember { mutableIntStateOf(0) }
    var advTab by remember { mutableIntStateOf(0) }
    var showPicker by remember { mutableStateOf(false) }
    var colorSlot by remember { mutableStateOf<ColorSlot?>(null) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    FusionPage(
        title = "图标设计器",
        subtitle = if (needReturn) "保存后回传给调用方" else "导出多密度图标",
        onBack = onBack,
        actions = {
            TextButton(onClick = onReset, enabled = !busy) {
                Text("重置")
            }
            Button(
                onClick = onPrimary,
                enabled = !busy,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                modifier = Modifier.padding(start = 4.dp, end = 8.dp)
            ) {
                Text(if (needReturn) "保存" else "导出")
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            IconSegmentedTabs(
                options = listOf("快速", "高级"),
                selected = mode,
                onSelect = { mode = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
            )
            PreviewCard(state = state, onAdd = { showPicker = true })
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp)
            ) {
                if (mode == 0) {
                    QuickPanel(state = state, onPickColor = { colorSlot = it })
                } else {
                    AdvancedPanel(
                        state = state,
                        advTab = advTab,
                        onTab = { advTab = it },
                        onPickColor = { colorSlot = it }
                    )
                }
            }
        }
    }

    if (showPicker) {
        ModalBottomSheet(
            onDismissRequest = { showPicker = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "选择图标",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { showPicker = false }) { Text("关闭") }
                }
                Box(Modifier.fillMaxWidth().fillMaxHeight(0.78f)) {
                    IconBrowserContent { icon ->
                        showPicker = false
                        onPicked(icon)
                    }
                }
            }
        }
    }

    colorSlot?.let { slot ->
        val initial = when (slot) {
            ColorSlot.MASK_BG_QUICK, ColorSlot.MASK_BG -> state.maskBgColor
            ColorSlot.MASK_END -> state.maskBgColorEnd
            ColorSlot.ICON_COLOR -> state.iconColor
            ColorSlot.ICON_END -> state.iconColorEnd
            ColorSlot.SHADOW -> state.shadowColor
        }
        ColorPickerDialog(
            initial = initial,
            onDismiss = { colorSlot = null },
            onPicked = { c ->
                when (slot) {
                    ColorSlot.MASK_BG_QUICK -> {
                        state.maskBgColor = c
                        state.maskGradient = false
                    }

                    ColorSlot.MASK_BG -> state.maskBgColor = c
                    ColorSlot.MASK_END -> {
                        state.maskBgColorEnd = c
                        state.maskGradient = true
                    }

                    ColorSlot.ICON_COLOR -> {
                        state.iconColor = c
                        state.iconGradient = false
                    }

                    ColorSlot.ICON_END -> {
                        state.iconColorEnd = c
                        state.iconGradient = true
                    }

                    ColorSlot.SHADOW -> {
                        state.shadowColor = c
                        state.shadowEnabled = true
                    }
                }
                colorSlot = null
            }
        )
    }
}

// ==================== 预览卡片 ====================

@Composable
private fun PreviewCard(state: IconDesignState, onAdd: () -> Unit) {
    val checker = MaterialTheme.colorScheme.surfaceVariant
    val iconName = when {
        state.icon != null -> state.icon?.name ?: ""
        state.inputBitmap != null -> "外部图片"
        else -> "未选择图标"
    }
    val category = state.icon?.category
    // 在组合期读取 revision：任意设计参数变化都会驱动本卡片重组，从而刷新下方画布
    val revision = state.revision
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            ) {
                AndroidView(
                    factory = { c ->
                        IconDesignView(c, state).also { it.setCheckerColor(checker.toArgb()) }
                    },
                    update = { v ->
                        v.setCheckerColor(checker.toArgb())
                        // 捕获 revision，确保重组后 update 必然重新执行并重绘画布
                        if (revision != Int.MIN_VALUE) v.invalidate()
                    },
                    modifier = Modifier.size(148.dp).clip(RoundedCornerShape(22.dp))
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        iconName,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!category.isNullOrEmpty()) {
                        Text(
                            category,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                TextButton(onClick = onAdd) {
                    Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("添加图标")
                }
            }
        }
    }
}

// ==================== 快速面板 ====================

@Composable
private fun QuickPanel(state: IconDesignState, onPickColor: (ColorSlot) -> Unit) {
    SettingCard("背景") {
        ColorSettingRow("背景颜色 / 透明度", state.maskBgColor) {
            onPickColor(ColorSlot.MASK_BG_QUICK)
        }
        SliderSettingRow(
            label = "背景圆角",
            value = (state.maskCorner * 100).roundToInt(),
            range = 0..100,
            suffix = "%"
        ) { state.maskCorner = it / 100f }
    }
    Spacer(Modifier.height(10.dp))
    SettingCard("图标") {
        ColorSettingRow("图标颜色 / 透明度", state.iconColor) {
            onPickColor(ColorSlot.ICON_COLOR)
        }
        SliderSettingRow(
            label = "图标大小",
            value = (state.iconScale * 100).roundToInt(),
            range = 20..80,
            suffix = "%"
        ) { state.iconScale = IconDesignState.clampScale(it / 100f) }
        SwitchSettingRow("图标阴影", state.shadowEnabled) { state.shadowEnabled = it }
    }
}

// ==================== 高级面板 ====================

@Composable
private fun AdvancedPanel(
    state: IconDesignState,
    advTab: Int,
    onTab: (Int) -> Unit,
    onPickColor: (ColorSlot) -> Unit
) {
    IconSegmentedTabs(
        options = listOf("蒙版", "图标"),
        selected = advTab,
        onSelect = onTab,
        modifier = Modifier.fillMaxWidth()
    )
    Spacer(Modifier.height(10.dp))
    if (advTab == 0) {
        MaskPanel(state, onPickColor)
    } else {
        IconPanel(state, onPickColor)
    }
}

@Composable
private fun MaskPanel(state: IconDesignState, onPickColor: (ColorSlot) -> Unit) {
    SettingCard("蒙版背景") {
        SwitchSettingRow("显示蒙版", state.maskEnabled) { state.maskEnabled = it }
        SwitchSettingRow("使用渐变", state.maskGradient) { state.maskGradient = it }
        SegmentSettingRow(
            label = "渐变方式",
            options = listOf("线性", "径向"),
            selected = state.maskGradientType
        ) { state.maskGradientType = it }
        ColorSettingRow("背景颜色", state.maskBgColor) { onPickColor(ColorSlot.MASK_BG) }
        ColorSettingRow("渐变终点色", state.maskBgColorEnd) { onPickColor(ColorSlot.MASK_END) }
        SliderSettingRow(
            label = "渐变角度",
            value = state.maskGradientAngle,
            range = 0..180,
            suffix = "°"
        ) { state.maskGradientAngle = it }
        SliderSettingRow(
            label = "透明度",
            value = state.maskAlpha,
            range = 0..255,
            suffix = ""
        ) { state.maskAlpha = it }
        SliderSettingRow(
            label = "圆角",
            value = (state.maskCorner * 100).roundToInt(),
            range = 0..100,
            suffix = "%"
        ) { state.maskCorner = it / 100f }
        SliderSettingRow(
            label = "蒙版内缩",
            value = (state.maskInset * 100).roundToInt(),
            range = 0..30,
            suffix = "%"
        ) { state.maskInset = it / 100f }
    }
}

@Composable
private fun IconPanel(state: IconDesignState, onPickColor: (ColorSlot) -> Unit) {
    SettingCard("颜色与渐变") {
        ColorSettingRow("图标颜色", state.iconColor) { onPickColor(ColorSlot.ICON_COLOR) }
        ColorSettingRow("渐变终点色", state.iconColorEnd) { onPickColor(ColorSlot.ICON_END) }
        SwitchSettingRow("使用渐变", state.iconGradient) { state.iconGradient = it }
        SegmentSettingRow(
            label = "渐变方式",
            options = listOf("线性", "径向"),
            selected = state.iconGradientType
        ) { state.iconGradientType = it }
        SliderSettingRow(
            label = "渐变角度",
            value = state.iconGradientAngle,
            range = 0..180,
            suffix = "°"
        ) { state.iconGradientAngle = it }
    }
    Spacer(Modifier.height(10.dp))
    SettingCard("变换") {
        SliderSettingRow(
            label = "图标大小",
            value = (state.iconScale * 100).roundToInt(),
            range = 20..80,
            suffix = "%"
        ) { state.iconScale = IconDesignState.clampScale(it / 100f) }
        SliderSettingRow(
            label = "旋转",
            value = state.iconRotation.roundToInt(),
            range = -180..180,
            suffix = "°"
        ) { state.iconRotation = it.toFloat() }
        SliderSettingRow(
            label = "水平偏移",
            value = (state.iconOffsetX * 100).roundToInt(),
            range = -60..60,
            suffix = "%"
        ) { state.iconOffsetX = it / 100f }
        SliderSettingRow(
            label = "垂直偏移",
            value = (state.iconOffsetY * 100).roundToInt(),
            range = -60..60,
            suffix = "%"
        ) { state.iconOffsetY = it / 100f }
        SliderSettingRow(
            label = "透明度",
            value = state.iconAlpha,
            range = 0..255,
            suffix = ""
        ) { state.iconAlpha = it }
    }
    Spacer(Modifier.height(10.dp))
    SettingCard("阴影") {
        SwitchSettingRow("启用阴影", state.shadowEnabled) { state.shadowEnabled = it }
        ColorSettingRow("阴影颜色", state.shadowColor) { onPickColor(ColorSlot.SHADOW) }
        SliderSettingRow(
            label = "阴影半径",
            value = state.shadowRadius.roundToInt(),
            range = 0..60,
            suffix = ""
        ) { state.shadowRadius = it.toFloat() }
        SliderSettingRow(
            label = "阴影偏移X",
            value = state.shadowDx.roundToInt(),
            range = -30..30,
            suffix = ""
        ) { state.shadowDx = it.toFloat() }
        SliderSettingRow(
            label = "阴影偏移Y",
            value = state.shadowDy.roundToInt(),
            range = -30..30,
            suffix = ""
        ) { state.shadowDy = it.toFloat() }
    }
}

// ==================== 通用设置组件 ====================

@Composable
private fun SettingCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp)
        ) {
            Text(
                title,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 2.dp)
            )
            content()
        }
    }
}

@Composable
private fun ColorSettingRow(label: String, color: Int, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        AlphaColorSwatch(color, Modifier.size(32.dp))
    }
}

@Composable
private fun SwitchSettingRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun SegmentSettingRow(
    label: String,
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        IconSegmentedTabs(
            options = options,
            selected = selected,
            onSelect = onSelect,
            modifier = Modifier.width(124.dp)
        )
    }
}

@Composable
private fun SliderSettingRow(
    label: String,
    value: Int,
    range: IntRange,
    suffix: String,
    onChange: (Int) -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Text(
                "$value$suffix",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Slider(
            value = value.toFloat().coerceIn(range.first.toFloat(), range.last.toFloat()),
            onValueChange = { onChange(it.roundToInt().coerceIn(range.first, range.last)) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
        )
    }
}

/** 带透明通道预览的色块（透明区域叠加棋盘格底纹）。 */
@Composable
private fun AlphaColorSwatch(color: Int, modifier: Modifier = Modifier) {
    val cellColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    val outline = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier.clip(RoundedCornerShape(8.dp))) {
        drawChecker(cell = 6.dp.toPx(), color = cellColor)
        drawRect(Color(color))
        drawRoundRect(
            color = outline,
            style = Stroke(1.dp.toPx()),
            cornerRadius = CornerRadius(8.dp.toPx())
        )
    }
}

private fun DrawScope.drawChecker(cell: Float, color: Color) {
    var y = 0f
    var iy = 0
    while (y < size.height) {
        var x = 0f
        var ix = 0
        while (x < size.width) {
            if ((ix + iy) % 2 == 0) {
                drawRect(
                    color = color,
                    topLeft = Offset(x, y),
                    size = Size(
                        minOf(cell, size.width - x).coerceAtLeast(0f),
                        minOf(cell, size.height - y).coerceAtLeast(0f)
                    )
                )
            }
            x += cell
            ix++
        }
        y += cell
        iy++
    }
}

// ==================== 颜色选择弹窗 ====================

@Composable
private fun ColorPickerDialog(
    initial: Int,
    onDismiss: () -> Unit,
    onPicked: (Int) -> Unit
) {
    val hsv = remember(initial) {
        FloatArray(3).also { AndroidColor.colorToHSV(initial, it) }
    }
    var hue by remember { mutableFloatStateOf(hsv[0].coerceIn(0f, 359.99f)) }
    var sat by remember { mutableFloatStateOf(hsv[1]) }
    var value by remember { mutableFloatStateOf(hsv[2]) }
    var alpha by remember { mutableIntStateOf(AndroidColor.alpha(initial)) }
    val color = remember(hue, sat, value, alpha) {
        AndroidColor.HSVToColor(alpha, floatArrayOf(hue, sat, value))
    }
    var hex by remember { mutableStateOf(String.format("#%06X", color and 0xFFFFFF)) }
    LaunchedEffect(color) {
        val want = String.format("#%06X", color and 0xFFFFFF)
        if (!hex.equals(want, ignoreCase = true)) hex = want
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择颜色", fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(Modifier.fillMaxWidth()) {
                SaturationValueArea(
                    hue = hue,
                    sat = sat,
                    value = value,
                    onChange = { s, v ->
                        sat = s
                        value = v
                    },
                    modifier = Modifier.fillMaxWidth().height(150.dp)
                )
                Spacer(Modifier.height(10.dp))
                HueBar(
                    hue = hue,
                    onChange = { hue = it },
                    modifier = Modifier.fillMaxWidth().height(20.dp)
                )
                Spacer(Modifier.height(8.dp))
                AlphaBar(
                    alpha = alpha,
                    rgb = AndroidColor.HSVToColor(floatArrayOf(hue, sat, value)),
                    onChange = { alpha = it },
                    modifier = Modifier.fillMaxWidth().height(20.dp)
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AlphaColorSwatch(color, Modifier.size(42.dp))
                    Spacer(Modifier.width(10.dp))
                    OutlinedTextField(
                        value = hex,
                        onValueChange = { input ->
                            val filtered = input.filterIndexed { i, c ->
                                c.isDigit() || c in 'a'..'f' || c in 'A'..'F' || (c == '#' && i == 0)
                            }.take(7)
                            hex = filtered
                            val t = filtered.trimStart('#')
                            if (t.length == 6) {
                                val rgb = t.toLongOrNull(16)
                                if (rgb != null) {
                                    val h = FloatArray(3)
                                    AndroidColor.colorToHSV(
                                        AndroidColor.rgb(
                                            (rgb shr 16 and 0xFF).toInt(),
                                            (rgb shr 8 and 0xFF).toInt(),
                                            (rgb and 0xFF).toInt()
                                        ),
                                        h
                                    )
                                    hue = h[0].coerceIn(0f, 359.99f)
                                    sat = h[1]
                                    value = h[2]
                                }
                            }
                        },
                        singleLine = true,
                        label = { Text("HEX") },
                        textStyle = TextStyle(fontSize = 14.sp),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(6.dp))
                PresetSwatches(
                    onPick = { c ->
                        val h = FloatArray(3)
                        AndroidColor.colorToHSV(c, h)
                        hue = h[0].coerceIn(0f, 359.99f)
                        sat = h[1]
                        value = h[2]
                        alpha = 255
                    }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onPicked(color) }) { Text("确定") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

private val COLOR_PRESETS = intArrayOf(
    0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFFF44336.toInt(), 0xFFE91E63.toInt(),
    0xFF9C27B0.toInt(), 0xFF673AB7.toInt(), 0xFF3F51B5.toInt(), 0xFF2196F3.toInt(),
    0xFF03A9F4.toInt(), 0xFF00BCD4.toInt(), 0xFF009688.toInt(), 0xFF4CAF50.toInt(),
    0xFF8BC34A.toInt(), 0xFFCDDC39.toInt(), 0xFFFFEB3B.toInt(), 0xFFFFC107.toInt(),
    0xFFFF9800.toInt(), 0xFFFF5722.toInt(), 0xFF795548.toInt(), 0xFF607D8B.toInt()
)

@Composable
private fun PresetSwatches(onPick: (Int) -> Unit) {
    val outline = MaterialTheme.colorScheme.outlineVariant
    for (row in 0 until 2) {
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            for (col in 0 until 10) {
                val c = COLOR_PRESETS[row * 10 + col]
                Box(
                    Modifier
                        .weight(1f)
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(c))
                        .border(1.dp, outline.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                        .clickable { onPick(c) }
                )
            }
        }
    }
}

@Composable
private fun SaturationValueArea(
    hue: Float,
    sat: Float,
    value: Float,
    onChange: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val hueColor = Color(AndroidColor.HSVToColor(floatArrayOf(hue, 1f, 1f)))
    Canvas(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .pointerInput(Unit) {
                detectTapGestures { p ->
                    onChange(
                        (p.x / size.width).coerceIn(0f, 1f),
                        (1f - p.y / size.height).coerceIn(0f, 1f)
                    )
                }
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { p ->
                        onChange(
                            (p.x / size.width).coerceIn(0f, 1f),
                            (1f - p.y / size.height).coerceIn(0f, 1f)
                        )
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        val p = change.position
                        onChange(
                            (p.x / size.width).coerceIn(0f, 1f),
                            (1f - p.y / size.height).coerceIn(0f, 1f)
                        )
                    }
                )
            }
    ) {
        drawRect(Brush.horizontalGradient(listOf(Color.White, hueColor)))
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
        val cx = sat * size.width
        val cy = (1f - value) * size.height
        val r = 8.dp.toPx()
        drawCircle(Color.Black.copy(alpha = 0.3f), (r + 1.5.dp.toPx()), Offset(cx, cy), style = Stroke(3.dp.toPx()))
        drawCircle(Color.White, r, Offset(cx, cy), style = Stroke(2.dp.toPx()))
    }
}

@Composable
private fun HueBar(hue: Float, onChange: (Float) -> Unit, modifier: Modifier = Modifier) {
    val colors = remember {
        (0..6).map { Color(AndroidColor.HSVToColor(floatArrayOf(it * 60f, 1f, 1f))) }
    }
    Canvas(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .pointerInput(Unit) {
                detectTapGestures { p ->
                    onChange((p.x / size.width).coerceIn(0f, 1f) * 359.99f)
                }
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { p ->
                        onChange((p.x / size.width).coerceIn(0f, 1f) * 359.99f)
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        onChange((change.position.x / size.width).coerceIn(0f, 1f) * 359.99f)
                    }
                )
            }
    ) {
        drawRect(Brush.horizontalGradient(colors))
        val x = (hue / 360f).coerceIn(0f, 1f) * size.width
        val cy = size.height / 2f
        drawCircle(Color.Black.copy(alpha = 0.3f), 8.dp.toPx(), Offset(x, cy), style = Stroke(3.dp.toPx()))
        drawCircle(Color.White, 6.dp.toPx(), Offset(x, cy), style = Stroke(2.dp.toPx()))
    }
}

@Composable
private fun AlphaBar(alpha: Int, rgb: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    val opaque = Color(rgb or (0xFF shl 24))
    val checkerCol = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    Canvas(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .pointerInput(Unit) {
                detectTapGestures { p ->
                    onChange(((p.x / size.width).coerceIn(0f, 1f) * 255f).roundToInt())
                }
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { p ->
                        onChange(((p.x / size.width).coerceIn(0f, 1f) * 255f).roundToInt())
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        onChange(((change.position.x / size.width).coerceIn(0f, 1f) * 255f).roundToInt())
                    }
                )
            }
    ) {
        drawChecker(cell = 5.dp.toPx(), color = checkerCol)
        drawRect(Brush.horizontalGradient(listOf(Color.Transparent, opaque)))
        val x = (alpha / 255f).coerceIn(0f, 1f) * size.width
        val cy = size.height / 2f
        drawCircle(Color.Black.copy(alpha = 0.3f), 8.dp.toPx(), Offset(x, cy), style = Stroke(3.dp.toPx()))
        drawCircle(Color.White, 6.dp.toPx(), Offset(x, cy), style = Stroke(2.dp.toPx()))
    }
}
