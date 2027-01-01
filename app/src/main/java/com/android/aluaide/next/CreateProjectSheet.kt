package com.android.aluaide.next

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import e.b.a.a.b as PinyinEngine
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateProjectSheet(
    onDismiss: () -> Unit,
    onConfirm: (String, String, String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by rememberSaveable { mutableStateOf("") }
    var pkg by rememberSaveable { mutableStateOf("com.example.myapp") }
    var pkgEdited by rememberSaveable { mutableStateOf(false) }
    var templateIndex by rememberSaveable { mutableIntStateOf(0) }
    var showGallery by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val shakeX = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    BackHandler(enabled = showGallery) {
        showGallery = false
    }

    val triggerError: (String) -> Unit = { msg ->
        error = msg
        scope.launch {
            shakeX.animateTo(9f, tween(45))
            shakeX.animateTo(-8f, tween(45))
            shakeX.animateTo(6f, tween(45))
            shakeX.animateTo(-4f, tween(45))
            shakeX.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
        tonalElevation = 3.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 18.dp)
        ) {
            AnimatedContent(
                targetState = showGallery,
                transitionSpec = {
                    if (targetState) {
                        (slideInHorizontally(tween(300)) { it / 2 } + fadeIn(tween(240))) togetherWith
                            (slideOutHorizontally(tween(280)) { -it / 3 } + fadeOut(tween(180)))
                    } else {
                        (slideInHorizontally(tween(300)) { -it / 2 } + fadeIn(tween(240))) togetherWith
                            (slideOutHorizontally(tween(280)) { it / 3 } + fadeOut(tween(180)))
                    }
                },
                label = "createProjectStep"
            ) { gallery ->
                if (gallery) {
                    val current = ProjectStore.templates.getOrElse(templateIndex) {
                        ProjectStore.templates.first()
                    }
                    TemplateGalleryContent(
                        selectedIndex = templateIndex,
                        onSelect = { templateIndex = it },
                        onBack = { showGallery = false },
                        onApply = {
                            focusManager.clearFocus()
                            showGallery = false
                        },
                        selectedTitle = current.title
                    )
                } else {
                    CreateFormContent(
                        onClose = onDismiss,
                        name = name,
                        onNameChange = { value ->
                            name = value
                            error = null
                            if (!pkgEdited) {
                                pkg = "com.example." + pinyinSuffix(value)
                            }
                        },
                        pkg = pkg,
                        onPkgChange = { value ->
                            pkg = value
                            pkgEdited = true
                            error = null
                        },
                        onResetPkgToPinyin = {
                            pkgEdited = false
                            pkg = "com.example." + pinyinSuffix(name)
                        },
                        pkgEdited = pkgEdited,
                        selectedTemplate = ProjectStore.templates.getOrElse(templateIndex) {
                            ProjectStore.templates.first()
                        },
                        onOpenGallery = {
                            focusManager.clearFocus()
                            showGallery = true
                        },
                        error = error,
                        shakeX = shakeX.value,
                        onSubmit = {
                            focusManager.clearFocus()
                            val n = name.trim()
                            val p = pkg.trim()
                            when {
                                n.isEmpty() -> triggerError("请输入项目名称")
                                n == "." || n == ".." || n.any { it in "\\/:*?\"<>|" } ->
                                    triggerError("项目名称不能包含特殊字符")
                                !p.matches(Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")) ->
                                    triggerError("包名格式不正确，例如 com.example.app")
                                else -> onConfirm(n, p, ProjectStore.templates.getOrElse(templateIndex) {
                                    ProjectStore.templates.first()
                                }.dirName)
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun CreateFormContent(
    onClose: () -> Unit,
    name: String,
    onNameChange: (String) -> Unit,
    pkg: String,
    onPkgChange: (String) -> Unit,
    onResetPkgToPinyin: () -> Unit,
    pkgEdited: Boolean,
    selectedTemplate: ProjectTemplate,
    onOpenGallery: () -> Unit,
    error: String?,
    shakeX: Float,
    onSubmit: () -> Unit
) {
    val focusManager = LocalFocusManager.current
    val templateCardInteraction = remember { MutableInteractionSource() }
    val submitInteraction = remember { MutableInteractionSource() }

    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Add, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(26.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("新建项目", style = MaterialTheme.typography.titleLarge)
                Text(
                    "创建属于你的 Lua 应用",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = {
                focusManager.clearFocus()
                onClose()
            }) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "关闭",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        OutlinedTextField(
            value = name,
            onValueChange = onNameChange,
            label = { Text("应用名称") },
            placeholder = { Text("例如：我的应用") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = shakeX.dp.toPx() }
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = pkg,
            onValueChange = onPkgChange,
            label = { Text("应用包名") },
            supportingText = {
                AnimatedVisibility(visible = !pkgEdited && name.isNotBlank()) {
                    Text(
                        "已根据名称拼音自动生成",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            },
            trailingIcon = {
                if (pkgEdited) {
                    TextButton(onClick = onResetPkgToPinyin) {
                        Text("拼音生成", style = MaterialTheme.typography.labelMedium)
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(4.dp))
        Text(
            "启动页初始化模板",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 2.dp, bottom = 8.dp)
        )
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .pressScale(templateCardInteraction, 0.975f)
                .clickable(
                    interactionSource = templateCardInteraction,
                    indication = LocalIndication.current,
                    onClick = onOpenGallery
                ),
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.26f)
            )
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(72.dp)
                        .aspectRatio(0.86f)
                        .clip(RoundedCornerShape(10.dp))
                ) {
                    TemplatePreview(kind = selectedTemplate.dirName, modifier = Modifier.fillMaxSize())
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    AnimatedContent(targetState = selectedTemplate, label = "selectedTemplateText") { tpl ->
                        Column {
                            Text(
                                tpl.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                tpl.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "点击查看缩略图选择 ›",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Icon(
                    Icons.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        AnimatedVisibility(visible = error != null) {
            Text(
                text = error.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(start = 4.dp, top = 10.dp)
            )
        }

        Spacer(Modifier.height(18.dp))
        Button(
            onClick = onSubmit,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .pressScale(submitInteraction, 0.98f),
            interactionSource = submitInteraction,
            shape = RoundedCornerShape(15.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
        ) {
            Text("创建项目", style = MaterialTheme.typography.titleSmall)
        }
    }
}

@Composable
private fun TemplateGalleryContent(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onBack: () -> Unit,
    onApply: () -> Unit,
    selectedTitle: String
) {
    val applyInteraction = remember { MutableInteractionSource() }
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Rounded.ArrowBack, contentDescription = "返回")
            }
            Spacer(Modifier.width(4.dp))
            Column(Modifier.weight(1f)) {
                Text("选取初始化模板", style = MaterialTheme.typography.titleLarge)
                Text(
                    "带界面缩略预览 · 双击已选卡片可直接使用",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.fillMaxWidth().heightIn(max = 440.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(count = ProjectStore.templates.size) { index ->
                val tpl = ProjectStore.templates[index]
                TemplateGalleryCard(
                    template = tpl,
                    selected = selectedIndex == index,
                    onClick = {
                        if (selectedIndex == index) onApply() else onSelect(index)
                    }
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("返回修改") }
            Spacer(Modifier.width(12.dp))
            Button(
                onClick = onApply,
                modifier = Modifier.weight(1f).height(48.dp).pressScale(applyInteraction, 0.98f),
                interactionSource = applyInteraction,
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("使用「$selectedTitle」模板", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun TemplateGalleryCard(
    template: ProjectTemplate,
    selected: Boolean,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val borderColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.outlineVariant,
        animationSpec = tween(220),
        label = "tplBorder"
    )
    val borderWidth by animateDpAsState(
        targetValue = if (selected) 2.dp else 1.dp,
        animationSpec = tween(200),
        label = "tplBorderWidth"
    )
    val cardBg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        animationSpec = tween(220),
        label = "tplCardBg"
    )

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(interaction, 0.955f)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick
            ),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(borderWidth, borderColor),
        colors = CardDefaults.cardColors(containerColor = cardBg)
    ) {
        Column(Modifier.fillMaxWidth().padding(8.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.86f)
                    .clip(RoundedCornerShape(11.dp))
            ) {
                TemplatePreview(kind = template.dirName, modifier = Modifier.fillMaxSize())
                androidx.compose.animation.AnimatedVisibility(
                    visible = selected,
                    enter = scaleIn(spring(dampingRatio = Spring.DampingRatioMediumBouncy)) + fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    template.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                RadioButton(
                    selected = selected,
                    onClick = { onClick() },
                    modifier = Modifier.size(26.dp)
                )
            }
        }
    }
}

@Composable
private fun Modifier.pressScale(
    interaction: MutableInteractionSource,
    pressedScale: Float = 0.97f
): Modifier {
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "pressScale"
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * 与原版一致的拼音链路：e.b.a.a.b.e 转拼音，再提取英文字母并转小写。
 */
private fun pinyinSuffix(rawName: String): String {
    val trimmed = rawName.trim()
    if (trimmed.isEmpty()) return "myapp"
    val fromPinyin = runCatching {
        val py = PinyinEngine.e(trimmed, "")
        com.android.aluaide.g.t.b(py).lowercase(Locale.ROOT)
    }.getOrDefault("")
    if (fromPinyin.matches(Regex("^[a-z][a-z0-9_]*$"))) return fromPinyin
    if (fromPinyin.isNotEmpty() && fromPinyin.first() in '0'..'9') return "a$fromPinyin"
    val fallback = trimmed.lowercase(Locale.ROOT)
        .map { ch -> if (ch in 'a'..'z' || ch in '0'..'9') ch else '_' }
        .joinToString("")
        .trim('_')
        .let { if (it.firstOrNull() in '0'..'9') "a$it" else it }
    return fallback.ifBlank { "myapp" }
}

/**
 * 使用当前 Material 主题表面色的线框缩略预览，深色模式自动适配。
 */
@Composable
private fun TemplatePreview(kind: String, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val bg = if (cs.background.red > 0.5f) Color.White else cs.surfaceVariant
    val bar = cs.primary
    val onBar = cs.onPrimary
    val accentSoft = cs.primaryContainer
    val skeleton = if (cs.background.red > 0.5f) Color(0xFFE7E0EC) else Color(0xFF49454F)
    val skeletonDark = if (cs.background.red > 0.5f) Color(0xFFCAC4D0) else Color(0xFF79747E)
    val drawerPanel = if (cs.background.red > 0.5f) Color(0xFFFFFBFE) else cs.surface

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val r = w * 0.05f
        drawRoundRect(color = bg, cornerRadius = CornerRadius(r, r), size = size)

        val barH = h * 0.15f
        val strokeW = w * 0.022f

        when (kind) {
            "drawer" -> {
                // 底层页面 + 右侧露出的悬浮按钮与遮罩
                drawBarContentLines(w, h, skeleton, startY = 0.20f, count = 3)
                drawCircle(bar, radius = w * 0.085f, center = Offset(w * 0.97f, h * 0.88f))
                drawRect(color = Color(0x26000000), topLeft = Offset(w * 0.68f, barH), size = Size(w * 0.32f, h - barH))

                // 左侧抽屉面板
                drawRect(color = drawerPanel, topLeft = Offset(0f, 0f), size = Size(w * 0.68f, h))
                drawRect(color = bar, topLeft = Offset(0f, 0f), size = Size(w * 0.68f, h * 0.31f))
                drawCircle(accentSoft, radius = w * 0.085f, center = Offset(w * 0.13f, h * 0.13f))
                drawRoundRect(
                    color = onBar.copy(alpha = 0.85f),
                    topLeft = Offset(w * 0.08f, h * 0.235f),
                    size = Size(w * 0.42f, h * 0.024f),
                    cornerRadius = CornerRadius(20f, 20f)
                )
                for (i in 0..3) {
                    val y = h * (0.37f + i * 0.115f)
                    if (i == 0) {
                        drawRoundRect(
                            color = accentSoft.copy(alpha = 0.75f),
                            topLeft = Offset(w * 0.04f, y - h * 0.035f),
                            size = Size(w * 0.58f, h * 0.085f),
                            cornerRadius = CornerRadius(16f, 16f)
                        )
                    }
                    drawCircle(if (i == 0) bar else skeletonDark, radius = w * 0.032f, center = Offset(w * 0.11f, y))
                    drawRoundRect(
                        color = if (i == 0) bar else skeletonDark,
                        topLeft = Offset(w * 0.19f, y - h * 0.012f),
                        size = Size(w * (if (i == 3) 0.28f else 0.36f), h * 0.024f),
                        cornerRadius = CornerRadius(20f, 20f)
                    )
                }
            }

            else -> {
                drawRect(color = bar, topLeft = Offset(0f, 0f), size = Size(w, barH))

                if (kind == "empty") {
                    drawRoundRect(
                        color = onBar.copy(alpha = 0.92f),
                        topLeft = Offset(w * 0.07f, barH * 0.39f),
                        size = Size(w * 0.36f, barH * 0.2f),
                        cornerRadius = CornerRadius(20f, 20f)
                    )
                } else {
                    drawBackArrow(onBar, barH, strokeW)
                }

                if (kind == "basic" || kind == "tab") {
                    drawMenuDots(onBar, w, barH)
                }

                when (kind) {
                    "basic" -> {
                        drawBarContentLines(w, h, skeleton, startY = 0.23f, count = 2)
                        drawRoundRect(
                            color = skeleton.copy(alpha = 0.7f),
                            topLeft = Offset(w * 0.07f, h * 0.38f),
                            size = Size(w * 0.86f, h * 0.24f),
                            cornerRadius = CornerRadius(20f, 20f)
                        )
                        drawRoundRect(
                            color = skeletonDark,
                            topLeft = Offset(w * 0.14f, h * 0.44f),
                            size = Size(w * 0.55f, h * 0.03f),
                            cornerRadius = CornerRadius(20f, 20f)
                        )
                        drawRoundRect(
                            color = skeletonDark.copy(alpha = 0.7f),
                            topLeft = Offset(w * 0.14f, h * 0.52f),
                            size = Size(w * 0.40f, h * 0.025f),
                            cornerRadius = CornerRadius(20f, 20f)
                        )
                        drawFab(w, h, bar, onBar)
                    }

                    "empty" -> Unit

                    "custom" -> {
                        drawRoundRect(
                            color = skeletonDark,
                            topLeft = Offset(w * 0.08f, h * 0.22f),
                            size = Size(w * 0.24f, h * 0.022f),
                            cornerRadius = CornerRadius(20f, 20f)
                        )
                        drawRoundRect(
                            color = skeletonDark,
                            topLeft = Offset(w * 0.07f, h * 0.255f),
                            size = Size(w * 0.86f, h * 0.11f),
                            cornerRadius = CornerRadius(18f, 18f),
                            style = Stroke(width = w * 0.01f)
                        )
                        drawRoundRect(
                            color = skeleton,
                            topLeft = Offset(w * 0.07f, h * 0.42f),
                            size = Size(w * 0.68f, h * 0.035f),
                            cornerRadius = CornerRadius(20f, 20f)
                        )
                        drawRoundRect(
                            color = skeleton,
                            topLeft = Offset(w * 0.07f, h * 0.49f),
                            size = Size(w * 0.50f, h * 0.035f),
                            cornerRadius = CornerRadius(20f, 20f)
                        )
                        drawRoundRect(
                            color = bar,
                            topLeft = Offset(w * 0.07f, h * 0.61f),
                            size = Size(w * 0.42f, h * 0.105f),
                            cornerRadius = CornerRadius(22f, 22f)
                        )
                    }

                    "bottom" -> {
                        for (i in 0..1) {
                            val y = h * (0.23f + i * 0.23f)
                            drawRoundRect(
                                color = skeleton.copy(alpha = 0.7f),
                                topLeft = Offset(w * 0.07f, y),
                                size = Size(w * 0.86f, h * 0.18f),
                                cornerRadius = CornerRadius(20f, 20f)
                            )
                            drawCircle(skeletonDark, radius = w * 0.045f, center = Offset(w * 0.16f, y + h * 0.07f))
                            drawRoundRect(
                                color = skeletonDark,
                                topLeft = Offset(w * 0.26f, y + h * 0.05f),
                                size = Size(w * 0.48f, h * 0.026f),
                                cornerRadius = CornerRadius(20f, 20f)
                            )
                            drawRoundRect(
                                color = skeletonDark.copy(alpha = 0.7f),
                                topLeft = Offset(w * 0.26f, y + h * 0.10f),
                                size = Size(w * 0.34f, h * 0.022f),
                                cornerRadius = CornerRadius(20f, 20f)
                            )
                        }
                        val navTop = h * 0.85f
                        drawRect(color = bg, topLeft = Offset(0f, navTop), size = Size(w, h - navTop))
                        drawRect(color = skeleton, topLeft = Offset(0f, navTop), size = Size(w, h * 0.004f))
                        for (i in 0..2) {
                            val cx = w * (0.2f + i * 0.3f)
                            if (i == 0) {
                                drawRoundRect(
                                    color = accentSoft,
                                    topLeft = Offset(cx - w * 0.11f, navTop + h * 0.025f),
                                    size = Size(w * 0.22f, h * 0.075f),
                                    cornerRadius = CornerRadius(50f, 50f)
                                )
                            }
                            drawCircle(
                                color = if (i == 0) bar else skeletonDark,
                                radius = w * 0.035f,
                                center = Offset(cx, navTop + h * 0.062f)
                            )
                        }
                    }

                    "tab" -> {
                        for (i in 0..2) {
                            drawRoundRect(
                                color = if (i == 0) onBar else onBar.copy(alpha = 0.5f),
                                topLeft = Offset(w * (0.08f + i * 0.31f), barH * 0.68f),
                                size = Size(w * 0.2f, barH * 0.15f),
                                cornerRadius = CornerRadius(20f, 20f)
                            )
                        }
                        drawRect(
                            color = onBar,
                            topLeft = Offset(w * 0.07f, barH * 0.9f),
                            size = Size(w * 0.22f, barH * 0.08f)
                        )
                        drawBarContentLines(w, h, skeleton, startY = 0.23f, count = 4)
                    }
                }
            }
        }

        // 外框细描边
        drawRoundRect(
            color = skeletonDark.copy(alpha = 0.45f),
            size = size,
            cornerRadius = CornerRadius(r, r),
            style = Stroke(width = w * 0.008f)
        )
    }
}

private fun DrawScope.drawBackArrow(color: Color, barH: Float, strokeW: Float) {
    val cx = size.width * 0.11f
    val cy = barH * 0.5f
    val arm = barH * 0.14f
    drawLine(color, Offset(cx + arm, cy - arm), Offset(cx - arm * 0.4f, cy), strokeW, cap = StrokeCap.Round)
    drawLine(color, Offset(cx - arm * 0.4f, cy), Offset(cx + arm, cy + arm), strokeW, cap = StrokeCap.Round)
    drawLine(color, Offset(cx - arm * 0.2f, cy), Offset(cx + barH * 0.28f, cy), strokeW, cap = StrokeCap.Round)
}

private fun DrawScope.drawMenuDots(color: Color, w: Float, barH: Float) {
    for (i in 0..2) {
        drawCircle(color, radius = w * 0.016f, center = Offset(w * 0.9f, barH * (0.3f + i * 0.2f)))
    }
}

private fun DrawScope.drawFab(w: Float, h: Float, bar: Color, onBar: Color) {
    val cx = w * 0.84f
    val cy = h * 0.87f
    val rad = w * 0.095f
    drawCircle(bar, radius = rad, center = Offset(cx, cy))
    val len = rad * 0.55f
    drawLine(onBar, Offset(cx - len, cy), Offset(cx + len, cy), w * 0.018f, cap = StrokeCap.Round)
    drawLine(onBar, Offset(cx, cy - len), Offset(cx, cy + len), w * 0.018f, cap = StrokeCap.Round)
}

private fun DrawScope.drawBarContentLines(w: Float, h: Float, color: Color, startY: Float, count: Int) {
    for (i in 0 until count) {
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.07f, h * (startY + i * 0.12f)),
            size = Size(w * (if (i % 2 == 0) 0.72f else 0.52f), h * 0.04f),
            cornerRadius = CornerRadius(24f, 24f)
        )
    }
}
