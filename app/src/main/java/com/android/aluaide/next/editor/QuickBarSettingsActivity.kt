package com.android.aluaide.next.editor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.aluaide.next.FusionPage
import com.android.aluaide.next.setFusionPage

/** 「快捷功能栏」自定义配置页。 */
class QuickBarSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setFusionPage {
            QuickBarSettingsScreen(onBack = { finish() })
        }
    }
}

@Composable
private fun QuickBarSettingsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var groups by remember { mutableStateOf(QuickBarStore.loadGroups(ctx)) }
    var activeIdx by remember {
        mutableIntStateOf(
            QuickBarStore.loadGroups(ctx).indexOfFirst { it.id == QuickBarStore.activeGroupId(ctx) }
                .coerceAtLeast(0)
        )
    }
    val activeGroup = groups.getOrNull(activeIdx) ?: groups.last()
    val items = remember(activeGroup.id) {
        mutableStateListOf<QuickItem>().apply { addAll(activeGroup.items) }
    }

    var showDialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<QuickItem?>(null) }
    var showMenu by remember { mutableStateOf(false) }
    var showNewGroup by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var showDeleteGroup by remember { mutableStateOf(false) }
    var showReset by remember { mutableStateOf(false) }

    fun persist() {
        val list = groups.toMutableList()
        val idx = activeIdx.coerceIn(0, list.lastIndex)
        val g = list[idx]
        list[idx] = g.copy(items = items.toList())
        groups = list
        QuickBarStore.saveGroups(ctx, groups)
    }

    fun moveItem(from: Int, to: Int) {
        if (from !in items.indices || to !in items.indices || from == to) return
        val moved = items.removeAt(from)
        items.add(to, moved)
        persist()
    }

    fun switchGroup(idx: Int) {
        if (idx !in groups.indices) return
        activeIdx = idx
        QuickBarStore.setActiveGroup(ctx, groups[idx].id)
    }

    FusionPage(
        title = "快捷功能栏",
        subtitle = groups.getOrNull(activeIdx)?.name ?: "",
        onBack = onBack,
        actions = {
            IconButton(onClick = {
                editing = null
                showDialog = true
            }) {
                Icon(Icons.Rounded.Add, "添加")
            }
            Box {
                IconButton(onClick = { showMenu = true }) {
                    Icon(Icons.Rounded.MoreVert, "更多")
                }
                DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                    DropdownMenuItem(
                        text = { Text("新建配置组") },
                        onClick = {
                            showMenu = false
                            showNewGroup = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("重命名当前配置组") },
                        onClick = {
                            showMenu = false
                            showRename = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("删除当前配置组") },
                        enabled = groups.size > 1,
                        onClick = {
                            showMenu = false
                            showDeleteGroup = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("恢复默认配置") },
                        onClick = {
                            showMenu = false
                            showReset = true
                        }
                    )
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            TabRow(selectedTabIndex = activeIdx) {
                groups.forEachIndexed { idx, g ->
                    Tab(
                        selected = idx == activeIdx,
                        onClick = { switchGroup(idx) },
                        text = { Text(g.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }
            }
            Text(
                "入口：编辑页右上角菜单「快捷功能栏设置」。点右侧 ↑ / ↓ 调整顺序，点条目编辑短按、长按功能；编辑弹窗里还可置顶 / 置底。项目启用带示例的模块时，快捷栏最左侧会显示「动作」入口；快捷项文本为类名时，点击可复制类导入代码或查看 Api。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            if (items.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "还没有快捷项，点击右上角 + 添加",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 14.sp
                    )
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    itemsIndexed(items, key = { _, it -> it.id }) { index, item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(72.dp)
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${index + 1}",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.width(24.dp)
                            )
                            // 点击正文区域编辑；右侧 ↑ / ↓ 按钮点按移动一格
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        editing = item
                                        showDialog = true
                                    }
                            ) {
                                Text(
                                    item.title,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    "短按：${item.shortPress.type.label}，长按：${item.longPress.type.label}",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            MoveButton(
                                up = true,
                                enabled = index > 0,
                                onClick = { moveItem(index, index - 1) }
                            )
                            MoveButton(
                                up = false,
                                enabled = index < items.lastIndex,
                                onClick = { moveItem(index, index + 1) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDialog) {
        val editIdx = editing?.let { e -> items.indexOfFirst { it.id == e.id } } ?: -1
        QuickItemDialog(
            isNew = editing == null,
            initial = editing,
            position = editIdx,
            total = items.size,
            onDismiss = {
                showDialog = false
                editing = null
            },
            onDelete = editing?.let { target ->
                {
                    items.removeAll { it.id == target.id }
                    persist()
                    showDialog = false
                    editing = null
                }
            },
            onMove = if (editIdx >= 0) { target ->
                moveItem(editIdx, target)
                showDialog = false
                editing = null
            } else null,
            onSave = { saved ->
                val idx = items.indexOfFirst { it.id == saved.id }
                if (idx >= 0) items[idx] = saved else items.add(saved)
                persist()
                showDialog = false
                editing = null
            }
        )
    }

    if (showNewGroup) {
        GroupNameDialog(
            title = "新建配置组",
            initial = "",
            onDismiss = { showNewGroup = false },
            onConfirm = { name ->
                val ng = QuickGroup(QuickBarStore.newId(), name, emptyList())
                val list = groups.toMutableList().apply { add(ng) }
                groups = list
                QuickBarStore.saveGroups(ctx, groups)
                switchGroup(list.lastIndex)
                showNewGroup = false
            }
        )
    }

    if (showRename) {
        GroupNameDialog(
            title = "重命名配置组",
            initial = groups.getOrNull(activeIdx)?.name ?: "",
            onDismiss = { showRename = false },
            onConfirm = { name ->
                val list = groups.toMutableList()
                val g = list[activeIdx]
                list[activeIdx] = g.copy(name = name)
                groups = list
                QuickBarStore.saveGroups(ctx, groups)
                showRename = false
            }
        )
    }

    if (showDeleteGroup) {
        AlertDialog(
            onDismissRequest = { showDeleteGroup = false },
            title = { Text("删除配置组") },
            text = { Text("确定删除配置组「${groups.getOrNull(activeIdx)?.name ?: ""}」？") },
            confirmButton = {
                TextButton(onClick = {
                    val list = groups.toMutableList()
                    list.removeAt(activeIdx.coerceIn(0, list.lastIndex))
                    val next = activeIdx.coerceAtMost(list.lastIndex).coerceAtLeast(0)
                    groups = list
                    activeIdx = next
                    QuickBarStore.saveGroups(ctx, groups)
                    QuickBarStore.setActiveGroup(ctx, list[next].id)
                    showDeleteGroup = false
                }) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteGroup = false }) { Text("取消") }
            }
        )
    }

    if (showReset) {
        AlertDialog(
            onDismissRequest = { showReset = false },
            title = { Text("恢复默认配置") },
            text = { Text("将清空所有自定义配置组并恢复为默认符号栏，确定继续？") },
            confirmButton = {
                TextButton(onClick = {
                    groups = QuickBarStore.defaultGroups()
                    activeIdx = 0
                    items.clear()
                    items.addAll(groups[0].items)
                    QuickBarStore.saveGroups(ctx, groups)
                    QuickBarStore.setActiveGroup(ctx, groups[0].id)
                    showReset = false
                }) { Text("恢复") }
            },
            dismissButton = {
                TextButton(onClick = { showReset = false }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun GroupNameDialog(
    title: String,
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("配置组名称") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                enabled = name.trim().isNotEmpty(),
                onClick = { onConfirm(name.trim()) }
            ) { Text("确定") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
private fun QuickItemDialog(
    isNew: Boolean,
    initial: QuickItem?,
    position: Int,
    total: Int,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)?,
    onMove: ((Int) -> Unit)?,
    onSave: (QuickItem) -> Unit
) {
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var shortType by remember { mutableStateOf(initial?.shortPress?.type ?: QuickActionType.INSERT) }
    var shortText by remember { mutableStateOf(initial?.shortPress?.text ?: "") }
    var longType by remember { mutableStateOf(initial?.longPress?.type ?: QuickActionType.NONE) }
    var longText by remember { mutableStateOf(initial?.longPress?.text ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "添加" else "编辑") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("标题") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                ActionTypeDropdown("短按功能", shortType) { shortType = it }
                if (shortType.needsText) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = shortText,
                        onValueChange = { shortText = it },
                        label = { Text("短按插入文本") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(8.dp))
                ActionTypeDropdown("长按功能", longType) { longType = it }
                if (longType.needsText) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = longText,
                        onValueChange = { longText = it },
                        label = { Text("长按插入文本") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "\$\$ 表示\$\n\$S 设置开始选中的位置\n\$E 设置结束选中的位置\n\$T 表示当前选中文本",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 18.sp
                )
                if (onMove != null && initial != null) {
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        TextButton(
                            onClick = { onMove(0) },
                            enabled = position > 0
                        ) { Text("置顶") }
                        TextButton(
                            onClick = { onMove(position - 1) },
                            enabled = position > 0
                        ) { Text("上移") }
                        TextButton(
                            onClick = { onMove(position + 1) },
                            enabled = position < total - 1
                        ) { Text("下移") }
                        TextButton(
                            onClick = { onMove(total - 1) },
                            enabled = position < total - 1
                        ) { Text("置底") }
                    }
                }
                if (onDelete != null) {
                    Spacer(Modifier.height(4.dp))
                    TextButton(onClick = onDelete) { Text("删除该项") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val finalTitle = title.trim().ifEmpty {
                    if (shortType == QuickActionType.INSERT) shortText.ifEmpty { "快捷项" } else shortType.label
                }
                onSave(
                    QuickItem(
                        id = initial?.id ?: QuickBarStore.newId(),
                        title = finalTitle,
                        shortPress = QuickAction(shortType, if (shortType.needsText) shortText else ""),
                        longPress = QuickAction(longType, if (longType.needsText) longText else "")
                    )
                )
            }) { Text("确定") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

/** 排序用的上移 / 下移按钮：点按一次移动一格，禁用态表示已到顶/底。 */
@Composable
private fun MoveButton(up: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .padding(start = 4.dp)
            .size(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (enabled) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                else Color.Transparent
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (up) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
            contentDescription = if (up) "上移" else "下移",
            tint = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant
            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActionTypeDropdown(
    label: String,
    selected: QuickActionType,
    onSelect: (QuickActionType) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded }
    ) {
        OutlinedTextField(
            value = selected.label,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor()
                .fillMaxWidth()
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            QuickActionType.entries.forEach { type ->
                DropdownMenuItem(
                    text = { Text(type.label) },
                    onClick = {
                        onSelect(type)
                        expanded = false
                    }
                )
            }
        }
    }
}
