package com.android.aluaide.next

import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Api
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
class NextMainActivity : ComponentActivity() {

    /** 回到首页 / 收到新 Intent 时发出刷新信号，不再用 Compose State 触发整页重组。 */
    private val refreshSignal = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        CrashRecorder.mark("NextMainActivity.onCreate begin")
        super.onCreate(savedInstanceState)
        CrashRecorder.mark("NextMainActivity.super done")
        enableEdgeToEdge(
            statusBarStyle = androidx.activity.SystemBarStyle.auto(
                AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT
            ) { Kernel.isNight(this) },
            navigationBarStyle = androidx.activity.SystemBarStyle.auto(
                AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT
            ) { Kernel.isNight(this) }
        )
        try {
            setContent {
                val dark = remember { mutableStateOf(Kernel.isNight(this)) }
                FusionNextTheme(darkTheme = dark.value) {
                    AppRoot(
                        dark = dark.value,
                        refreshSignal = refreshSignal,
                        onToggleDark = { enabled ->
                            Kernel.setNight(this, enabled)
                            dark.value = Kernel.isNight(this)
                        }
                    )
                }
            }
        } catch (t: Throwable) {
            CrashRecorder.lastCrash = t.stackTraceToString()
            CrashRecorder.mark("setContent exception")
            startActivity(Intent(this, CrashViewActivity::class.java).putExtra("trace", CrashRecorder.lastCrash))
        }
        CrashRecorder.mark("NextMainActivity.setContent done")
    }

    override fun onResume() {
        super.onResume()
        refreshSignal.tryEmit(Unit)
        // 新版入口不再经过旧 FusionAppApplication，这里补上 MCP 自动启动
        try {
            com.android.aluaide.mcp.McpAutoStart.ensure(this)
        } catch (_: Throwable) {
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // 外部导入项目后回到首页时确保列表刷新
        refreshSignal.tryEmit(Unit)
    }
}

private data class ToolEntry(val title: String, val icon: ImageVector, val cls: String)

private val toolEntries = listOf(
    ToolEntry("手册", Icons.Rounded.MenuBook, "com.android.aluaide.next.ManualActivity"),
    ToolEntry("JS 调试器", Icons.Rounded.BugReport, "com.android.aluaide.next.JsDebugActivity"),
    ToolEntry("项目修复", Icons.Rounded.Build, "com.android.aluaide.next.RepairActivity"),
    ToolEntry("MCP 服务", Icons.Rounded.Api, "com.android.aluaide.mcp.McpSettingsActivity")
)

/** 首页 UI 状态集中管理，避免弹窗/菜单等局部状态变化触发整页重组。 */
private class HomeState {
    var tab by mutableIntStateOf(0)
    var showCreate by mutableStateOf(false)
    var pendingDelete by mutableStateOf<ProjectInfo?>(null)
    var refresh by mutableIntStateOf(0)
    var projects by mutableStateOf<List<ProjectInfo>>(emptyList())
    var projectsLoaded by mutableStateOf(false)
    var importKind by mutableStateOf(ImportKind.PROJECT)
    var importPreview by mutableStateOf<ImportPreview?>(null)
    var importReading by mutableStateOf(false)
    var importing by mutableStateOf(false)
    var importError by mutableStateOf<String?>(null)
    var pendingExport by mutableStateOf<ProjectInfo?>(null)
    var exportReading by mutableStateOf(false)
    var creating by mutableStateOf(false)
    var deleting by mutableStateOf(false)
    var checkingUpdate by mutableStateOf(false)
    var availableUpdate by mutableStateOf<UpdateChecker.UpdateInfo?>(null)
    var hasUpdate by mutableStateOf(false)
    var updatePrompted by mutableStateOf(false)
}

@Composable
private fun AppRoot(dark: Boolean, refreshSignal: MutableSharedFlow<Unit>, onToggleDark: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    val state = remember { HomeState() }
    val scope = rememberCoroutineScope()

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            state.importReading = true
            scope.launch {
                try {
                    val preview = ProjectImporter.prepare(ctx, uri)
                    if (preview.kind != state.importKind) {
                        ProjectImporter.cleanup(preview)
                        state.importError = if (state.importKind == ImportKind.PROJECT) {
                            "所选压缩包是模块包（含 config.json），请使用「导入模块」"
                        } else {
                            "所选压缩包是项目包（含 app.json），请使用「导入项目」"
                        }
                    } else {
                        state.importPreview = preview
                    }
                } catch (t: Throwable) {
                    state.importError = t.message ?: "读取压缩包失败"
                } finally {
                    state.importReading = false
                }
            }
        }
    }

    // 导出项目：完全沿用原版逻辑——ACTION_CREATE_DOCUMENT + CATEGORY_OPENABLE + MIME "*/*"
    // （MIME 不能用 application/zip，否则系统会按类型自动补 .zip 后缀），
    // 建议文件名沿用原版 `项目名_版本名.fap`
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val info = state.pendingExport
        state.pendingExport = null
        val uri = result.data?.data
        if (result.resultCode == android.app.Activity.RESULT_OK && uri != null && info != null) {
            state.exportReading = true
            scope.launch {
                try {
                    val packed = ProjectExporter.pack(ctx, info.dir, info.name, info.versionName)
                    ProjectExporter.writeTo(ctx, packed, uri)
                    Toast.makeText(
                        ctx,
                        "已导出「${ProjectExporter.fileName(info.name, info.versionName)}」",
                        Toast.LENGTH_SHORT
                    ).show()
                } catch (t: Throwable) {
                    try {
                        android.provider.DocumentsContract.deleteDocument(ctx.contentResolver, uri)
                    } catch (_: Throwable) {
                    }
                    Toast.makeText(ctx, "导出失败：${t.message}", Toast.LENGTH_LONG).show()
                } finally {
                    state.exportReading = false
                }
            }
        }
    }

    // 回调尽量用 remember 固定引用，配合稳定参数让列表项可以跳过重组
    val onImportProject: () -> Unit = remember(importLauncher) {
        {
            state.importKind = ImportKind.PROJECT
            importLauncher.launch(arrayOf("*/*"))
        }
    }
    val onImportModule: () -> Unit = remember(importLauncher) {
        {
            state.importKind = ImportKind.MODULE
            importLauncher.launch(arrayOf("*/*"))
        }
    }
    val onOpenProject: (ProjectInfo) -> Unit = remember(ctx) {
        { info -> openEditor(ctx, info.dir) }
    }
    val onExportProject: (ProjectInfo) -> Unit = remember(exportLauncher) {
        { info ->
            state.pendingExport = info
            val name = ProjectExporter.fileName(info.name, info.versionName)
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*")
                .putExtra(Intent.EXTRA_TITLE, name)
            try {
                exportLauncher.launch(intent)
            } catch (t: Throwable) {
                state.pendingExport = null
                Toast.makeText(ctx, "无法打开保存界面：${t.message}", Toast.LENGTH_LONG).show()
            }
        }
    }
    val onDeleteProject: (ProjectInfo) -> Unit = remember {
        { info -> state.pendingDelete = info }
    }

    val view = LocalView.current
    LaunchedEffect(dark) {
        val window = (view.context as? ComponentActivity)?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, view)
        // 浅色模式下白色状态栏用深色图标，深色模式用浅色图标
        controller.isAppearanceLightStatusBars = !dark
        controller.isAppearanceLightNavigationBars = !dark
    }

    // 启动时 + 每次回到前台静默检查更新（60 秒内不重复请求）：
    // 有新版点亮角标；本次进程内尚未自动弹过、且未被“不再提示”拦截时弹出底部面板
    LaunchedEffect(Unit) {
        var lastAttempt = 0L
        suspend fun autoCheckUpdate() {
            val now = System.currentTimeMillis()
            if (lastAttempt != 0L && now - lastAttempt < 60_000L) return
            lastAttempt = now
            val info = withContext(Dispatchers.IO) {
                UpdateChecker.check(ctx).getOrNull()
            } ?: return
            state.hasUpdate = true
            if (!state.updatePrompted && !UpdateChecker.isVersionSkipped(ctx, info.versionName)) {
                state.updatePrompted = true
                state.availableUpdate = info
            }
        }
        autoCheckUpdate()
        refreshSignal.collect { autoCheckUpdate() }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { HomeTopBar(onImportProject = onImportProject, onImportModule = onImportModule) },
        bottomBar = { HomeBottomBar(state) },
        floatingActionButton = { HomeFab(state) }
    ) { inner ->
        HomeContent(
            state = state,
            inner = inner,
            refreshSignal = refreshSignal,
            dark = dark,
            onToggleDark = onToggleDark,
            onOpenProject = onOpenProject,
            onExportProject = onExportProject,
            onDeleteProject = onDeleteProject
        )
    }

    HomeDialogs(state)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeTopBar(onImportProject: () -> Unit, onImportModule: () -> Unit) {
    var showMenu by remember { mutableStateOf(false) }
    TopAppBar(
        title = {
            Column {
                Text("FusionApp+", fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "Lua IDE",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp
                )
            }
        },
        actions = {
            Box {
                IconButton(onClick = { showMenu = true }) {
                    Icon(Icons.Rounded.MoreVert, "菜单")
                }
                DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                    DropdownMenuItem(
                        text = { Text("导入项目") },
                        leadingIcon = { Icon(Icons.Rounded.FolderOpen, null) },
                        onClick = {
                            showMenu = false
                            onImportProject()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("导入模块") },
                        leadingIcon = { Icon(Icons.Rounded.Extension, null) },
                        onClick = {
                            showMenu = false
                            onImportModule()
                        }
                    )
                }
            }
        }
    )
}

/**
 * 标准 Material3 NavigationBar：默认高度 / 默认配色 / 默认选中指示条，
 * 三个一级页面平分底栏，内容区与系统导航栏安全区由 Scaffold 自动处理。
 */
@Composable
private fun HomeBottomBar(state: HomeState) {
    NavigationBar {
        NavigationBarItem(
            selected = state.tab == 0,
            onClick = { state.tab = 0 },
            icon = { Icon(Icons.Rounded.Folder, contentDescription = null) },
            label = { Text("项目") }
        )
        NavigationBarItem(
            selected = state.tab == 1,
            onClick = { state.tab = 1 },
            icon = { Icon(Icons.Rounded.Build, contentDescription = null) },
            label = { Text("工具") }
        )
        NavigationBarItem(
            selected = state.tab == 2,
            onClick = { state.tab = 2 },
            icon = {
                BadgedBox(
                    badge = {
                        if (state.hasUpdate) Badge()
                    }
                ) {
                    Icon(Icons.Rounded.Person, contentDescription = null)
                }
            },
            label = { Text("我的") }
        )
    }
}

@Composable
private fun HomeFab(state: HomeState) {
    if (state.tab != 0) return
    FloatingActionButton(
        onClick = { state.showCreate = true },
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        shape = RoundedCornerShape(16.dp)
    ) {
        Icon(Icons.Rounded.Add, "新建项目")
    }
}

private suspend fun reloadProjects(ctx: Context, state: HomeState) {
    val loaded = withContext(Dispatchers.IO) { ProjectStore.load(ctx) }
    if (loaded != state.projects) state.projects = loaded
    if (!state.projectsLoaded) state.projectsLoaded = true
}

@Composable
private fun HomeContent(
    state: HomeState,
    inner: PaddingValues,
    refreshSignal: MutableSharedFlow<Unit>,
    dark: Boolean,
    onToggleDark: (Boolean) -> Unit,
    onOpenProject: (ProjectInfo) -> Unit,
    onExportProject: (ProjectInfo) -> Unit,
    onDeleteProject: (ProjectInfo) -> Unit
) {
    val ctx = LocalContext.current
    val saveableState = rememberSaveableStateHolder()
    val scope = rememberCoroutineScope()

    // 首次加载 + 回到首页时的静默刷新；列表未变化时不触发任何重组
    LaunchedEffect(Unit) {
        reloadProjects(ctx, state)
        refreshSignal.collect { reloadProjects(ctx, state) }
    }
    LaunchedEffect(state.refresh) {
        if (state.refresh > 0) reloadProjects(ctx, state)
    }

    Box(Modifier.fillMaxSize().padding(inner)) {
        // 每个 Tab 独立保存滚动位置与页面状态，切回来不再重建列表
        saveableState.SaveableStateProvider(state.tab) {
            when (state.tab) {
                0 -> ProjectsScreen(
                    projects = state.projects,
                    loading = !state.projectsLoaded,
                    onOpen = onOpenProject,
                    onExport = onExportProject,
                    onDelete = onDeleteProject,
                    onCreate = { state.showCreate = true }
                )
                1 -> ToolsScreen(
                    onOpenTool = { tool ->
                        try {
                            ctx.startActivity(Kernel.toolIntent(ctx, tool.cls))
                        } catch (t: Throwable) {
                            Toast.makeText(ctx, "无法打开：${tool.title}", Toast.LENGTH_SHORT).show()
                        }
                    }
                )
                else -> MineScreen(
                    dark = dark,
                    onToggleDark = onToggleDark,
                    onOpenMcp = { ctx.startActivity(Kernel.mcpIntent(ctx)) },
                    onAbout = { ctx.startActivity(Intent(ctx, AboutActivity::class.java)) },
                    checkingUpdate = state.checkingUpdate,
                    hasUpdate = state.hasUpdate,
                    onCheckUpdate = {
                        if (!state.checkingUpdate) {
                            state.checkingUpdate = true
                            scope.launch {
                                val result = withContext(Dispatchers.IO) { UpdateChecker.check(ctx) }
                                state.checkingUpdate = false
                                result.onSuccess { info ->
                                    if (info == null) {
                                        state.hasUpdate = false
                                        Toast.makeText(ctx, "当前已是最新版本", Toast.LENGTH_SHORT).show()
                                    } else {
                                        state.hasUpdate = true
                                        state.availableUpdate = info
                                    }
                                }.onFailure { t ->
                                    Toast.makeText(
                                        ctx,
                                        "检查更新失败：${t.message ?: "未知错误"}",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun HomeDialogs(state: HomeState) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    if (state.showCreate) {
        CreateProjectSheet(
            onDismiss = { if (!state.creating) state.showCreate = false },
            onConfirm = { name, pkg, templateDir ->
                state.showCreate = false
                state.creating = true
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        ProjectStore.create(ctx, name, pkg, templateDir)
                    }
                    state.creating = false
                    result.onSuccess { dir ->
                        Toast.makeText(ctx, "已创建项目「$name」", Toast.LENGTH_SHORT).show()
                        state.refresh++
                        openEditor(ctx, dir)
                    }.onFailure { t ->
                        Toast.makeText(ctx, "创建失败：${t.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        )
    }

    if (state.creating) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("正在创建项目") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                    Spacer(Modifier.width(14.dp))
                    Text("正在生成项目文件…")
                }
            },
            confirmButton = {}
        )
    }

    state.pendingDelete?.let { info ->
        AlertDialog(
            onDismissRequest = { if (!state.deleting) state.pendingDelete = null },
            title = { Text("删除项目") },
            text = { Text("确定删除「${info.name}」及其全部文件？此操作不可撤销。") },
            confirmButton = {
                TextButton(
                    enabled = !state.deleting,
                    onClick = {
                        state.deleting = true
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { ProjectStore.delete(info.dir) }
                            state.deleting = false
                            state.pendingDelete = null
                            if (ok) {
                                Toast.makeText(ctx, "项目已删除", Toast.LENGTH_SHORT).show()
                                state.refresh++
                            } else {
                                Toast.makeText(ctx, "删除失败", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) { Text(if (state.deleting) "删除中…" else "删除") }
            },
            dismissButton = {
                TextButton(
                    enabled = !state.deleting,
                    onClick = { state.pendingDelete = null }
                ) { Text("取消") }
            }
        )
    }

    state.availableUpdate?.let { update ->
        UpdateSheet(
            update = update,
            onDismiss = {
                if (!update.forceUpdate) state.availableUpdate = null
            },
            onSkipVersion = {
                UpdateChecker.skipVersion(ctx, update.versionName)
                state.availableUpdate = null
            },
            onDownload = {
                try {
                    UpdateChecker.openDownload(ctx, update)
                    if (!update.forceUpdate) state.availableUpdate = null
                } catch (t: Throwable) {
                    Toast.makeText(ctx, "无法打开下载链接：${t.message}", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    if (state.exportReading) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("正在导出项目") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                    Spacer(Modifier.width(14.dp))
                    Text("正在压缩为 .fap 项目包…")
                }
            },
            confirmButton = {}
        )
    }

    if (state.importReading) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("正在读取压缩包") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                    Spacer(Modifier.width(14.dp))
                    Text("正在解压并识别内容…")
                }
            },
            confirmButton = {}
        )
    }

    state.importPreview?.let { preview ->
        AlertDialog(
            onDismissRequest = {
                if (!state.importing) {
                    ProjectImporter.cleanup(preview)
                    state.importPreview = null
                }
            },
            icon = {
                Icon(
                    if (preview.kind == ImportKind.PROJECT) Icons.Rounded.FolderOpen else Icons.Rounded.Extension,
                    null
                )
            },
            title = { Text("导入${preview.kindLabel()}「${preview.title}」") },
            text = {
                Column {
                    preview.lines.forEach { line ->
                        Text(
                            line,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(3.dp))
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !state.importing,
                    onClick = {
                        state.importing = true
                        scope.launch {
                            try {
                                ProjectImporter.commit(ctx, preview)
                                state.importPreview = null
                                Toast.makeText(
                                    ctx,
                                    "已导入${preview.kindLabel()}「${preview.title}」",
                                    Toast.LENGTH_SHORT
                                ).show()
                                if (preview.kind == ImportKind.PROJECT) {
                                    state.tab = 0
                                    state.refresh++
                                }
                            } catch (t: Throwable) {
                                state.importPreview = null
                                state.importError = t.message ?: "导入失败"
                            } finally {
                                state.importing = false
                            }
                        }
                    }
                ) { Text(if (state.importing) "导入中…" else "导入") }
            },
            dismissButton = {
                TextButton(
                    enabled = !state.importing,
                    onClick = {
                        ProjectImporter.cleanup(preview)
                        state.importPreview = null
                    }
                ) { Text("取消") }
            }
        )
    }

    state.importError?.let { msg ->
        AlertDialog(
            onDismissRequest = { state.importError = null },
            title = { Text("导入失败") },
            text = { Text(msg) },
            confirmButton = {
                TextButton(onClick = { state.importError = null }) { Text("知道了") }
            }
        )
    }
}

private fun openEditor(ctx: android.content.Context, dir: File) {
    try {
        ctx.startActivity(Kernel.editorIntent(ctx, dir))
    } catch (t: Throwable) {
        Toast.makeText(ctx, "无法打开项目：${t.message}", Toast.LENGTH_LONG).show()
    }
}

@Composable
private fun ProjectsScreen(
    projects: List<ProjectInfo>,
    loading: Boolean,
    onOpen: (ProjectInfo) -> Unit,
    onExport: (ProjectInfo) -> Unit,
    onDelete: (ProjectInfo) -> Unit,
    onCreate: () -> Unit
) {
    if (loading && projects.isEmpty()) {
        // 首次进入时先显示占位骨架，避免空列表闪一下“还没有项目”
        LazyColumn(
            contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(3, contentType = { "skeleton" }) {
                ProjectSkeletonCard()
            }
        }
        return
    }
    if (projects.isEmpty()) {
        Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.Folder,
                    null,
                    modifier = Modifier.size(40.dp),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            Spacer(Modifier.height(18.dp))
            Text(
                "还没有项目",
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "点击右下角 + 创建第一个 Lua 项目",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = onCreate,
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("新建项目")
            }
        }
        return
    }
    LazyColumn(
        contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "header", contentType = "header") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "我的项目",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "${projects.size} 个",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        items(
            items = projects,
            key = { it.dir.absolutePath },
            contentType = { "project" }
        ) { info ->
            ProjectCard(
                info = info,
                onOpen = onOpen,
                onExport = onExport,
                onDelete = onDelete
            )
        }
    }
}

@Composable
private fun ProjectSkeletonCard() {
    val base = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(base)
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Box(Modifier.fillMaxWidth(0.45f).height(16.dp).clip(RoundedCornerShape(4.dp)).background(base))
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth(0.7f).height(12.dp).clip(RoundedCornerShape(4.dp)).background(base))
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth(0.3f).height(10.dp).clip(RoundedCornerShape(4.dp)).background(base))
            }
        }
    }
}

@Composable
private fun ProjectCard(
    info: ProjectInfo,
    onOpen: (ProjectInfo) -> Unit,
    onExport: (ProjectInfo) -> Unit,
    onDelete: (ProjectInfo) -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    val updated = remember(info.updatedAt) {
        SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(info.updatedAt))
    }
    val subtitle = remember(info.packageName, info.versionName) {
        listOf(info.packageName, "v${info.versionName}")
            .filter { it.isNotBlank() && it != "v" }
            .joinToString(" · ")
    }
    val initial = remember(info.name) { info.name.take(1).uppercase(Locale.ROOT) }
    Card(
        onClick = { onOpen(info) },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = initial,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    info.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    "$updated 更新",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.outline
                )
            }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(
                        Icons.Rounded.MoreVert,
                        "更多",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text("打开编辑器") },
                        leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                        onClick = { menu = false; onOpen(info) }
                    )
                    DropdownMenuItem(
                        text = { Text("导出项目") },
                        leadingIcon = { Icon(Icons.Rounded.Download, null) },
                        onClick = { menu = false; onExport(info) }
                    )
                    DropdownMenuItem(
                        text = { Text("删除项目") },
                        leadingIcon = {
                            Icon(Icons.Rounded.Delete, null,
                                tint = MaterialTheme.colorScheme.error)
                        },
                        onClick = { menu = false; onDelete(info) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ToolsScreen(onOpenTool: (ToolEntry) -> Unit) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                "实用工具",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val rows = toolEntries.chunked(3)
                for ((index, row) in rows.withIndex()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        for (i in 0 until 3) {
                            val tool = row.getOrNull(i)
                            if (tool != null) {
                                ToolCard(tool, Modifier.weight(1f)) { onOpenTool(tool) }
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolCard(tool: ToolEntry, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = modifier.height(128.dp),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    tool.icon,
                    tool.title,
                    modifier = Modifier.size(26.dp),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                tool.title,
                style = MaterialTheme.typography.labelLarge,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MineScreen(
    dark: Boolean,
    onToggleDark: (Boolean) -> Unit,
    onOpenMcp: () -> Unit,
    onAbout: () -> Unit,
    checkingUpdate: Boolean,
    hasUpdate: Boolean,
    onCheckUpdate: () -> Unit
) {
    val ctx = LocalContext.current
    val prefs = remember { Kernel.prefs(ctx) }
    var abbreviation by remember { mutableStateOf(prefs.getBoolean(Kernel.PREF_ABBREVIATION, false)) }
    var fieldInput by remember { mutableStateOf(prefs.getBoolean(Kernel.PREF_FIELD_INPUT, false)) }
    var autoCache by remember { mutableStateOf(prefs.getBoolean(Kernel.PREF_CODE_AUTO_CACHE, true)) }
    var strongCleanup by remember { mutableStateOf(prefs.getBoolean(Kernel.PREF_STRONG_CLEANUP, false)) }
    var cacheTime by remember {
        mutableStateOf(
            prefs.getString(Kernel.PREF_CODE_CACHE_TIME, Kernel.cacheValues[0])
                ?: Kernel.cacheValues[0]
        )
    }
    var showCacheDialog by remember { mutableStateOf(false) }

    fun putBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "F",
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(
                            "FusionApp+",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            "com.android.aluaide · 10.5.47",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                        )
                    }
                }
            }
        }

        item { SectionLabel("外观") }
        item {
            SettingsCard {
                SwitchRow(
                    icon = Icons.Rounded.DarkMode,
                    title = "深色模式",
                    subtitle = "启用后界面使用深色配色",
                    checked = dark,
                    onCheckedChange = onToggleDark
                )
            }
        }

        item { SectionLabel("编辑器") }
        item {
            SettingsCard {
                SwitchRow(
                    icon = Icons.Rounded.Edit,
                    title = "简写方式",
                    subtitle = "代码补全使用简写触发",
                    checked = abbreviation,
                    onCheckedChange = { abbreviation = it; putBoolean(Kernel.PREF_ABBREVIATION, it) }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SwitchRow(
                    icon = Icons.Rounded.Settings,
                    title = "输入框直接输入",
                    subtitle = "属性输入框直接编辑数值",
                    checked = fieldInput,
                    onCheckedChange = { fieldInput = it; putBoolean(Kernel.PREF_FIELD_INPUT, it) }
                )
            }
        }

        item { SectionLabel("代码回溯") }
        item {
            SettingsCard {
                SwitchRow(
                    icon = Icons.Rounded.Folder,
                    title = "代码自动缓存",
                    subtitle = "自动保存代码历史以便回溯",
                    checked = autoCache,
                    onCheckedChange = { autoCache = it; putBoolean(Kernel.PREF_CODE_AUTO_CACHE, it) }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                NavRow(
                    icon = Icons.Rounded.Settings,
                    title = "缓存时间",
                    subtitle = "超过时间后自动清理历史",
                    value = Kernel.cacheEntries[Kernel.cacheValues.indexOf(cacheTime).coerceAtLeast(0)],
                    enabled = autoCache,
                    onClick = { showCacheDialog = true }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SwitchRow(
                    icon = Icons.Rounded.Delete,
                    title = "强清理",
                    subtitle = "清理缓存时同时移除关联文件",
                    checked = strongCleanup,
                    enabled = autoCache,
                    onCheckedChange = { strongCleanup = it; putBoolean(Kernel.PREF_STRONG_CLEANUP, it) }
                )
            }
        }

        item { SectionLabel("服务") }
        item {
            SettingsCard {
                NavRow(
                    icon = Icons.Rounded.Api,
                    title = "MCP 服务",
                    subtitle = "模型上下文协议工具接口",
                    onClick = onOpenMcp
                )
            }
        }

        item { SectionLabel("其他") }
        item {
            SettingsCard {
                NavRow(
                    icon = Icons.Rounded.Info,
                    title = "关于",
                    subtitle = "版本信息与项目说明",
                    onClick = onAbout
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                NavRow(
                    icon = Icons.Rounded.Download,
                    title = "检查更新",
                    subtitle = "检查是否有新版本",
                    value = if (checkingUpdate) "检查中…" else null,
                    badge = hasUpdate,
                    enabled = !checkingUpdate,
                    onClick = onCheckUpdate
                )
            }
        }
    }

    if (showCacheDialog) {
        AlertDialog(
            onDismissRequest = { showCacheDialog = false },
            title = { Text("缓存时间") },
            text = {
                Column {
                    for (i in Kernel.cacheEntries.indices) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    cacheTime = Kernel.cacheValues[i]
                                    prefs.edit()
                                        .putString(Kernel.PREF_CODE_CACHE_TIME, Kernel.cacheValues[i])
                                        .apply()
                                    showCacheDialog = false
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = cacheTime == Kernel.cacheValues[i],
                                onClick = {
                                    cacheTime = Kernel.cacheValues[i]
                                    prefs.edit()
                                        .putString(Kernel.PREF_CODE_CACHE_TIME, Kernel.cacheValues[i])
                                        .apply()
                                    showCacheDialog = false
                                }
                            )
                            Text(Kernel.cacheEntries[i], style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCacheDialog = false }) { Text("取消") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UpdateSheet(
    update: UpdateChecker.UpdateInfo,
    onDismiss: () -> Unit,
    onSkipVersion: () -> Unit,
    onDownload: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
                .padding(horizontal = 24.dp)
                .padding(bottom = 20.dp)
        ) {
            Text(
                if (update.forceUpdate) "重要版本更新" else "发现新版本",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(8.dp))
            Text(
                buildString {
                    append("v${update.versionName} · ${update.apkSize}")
                    if (update.releaseDate.isNotBlank()) append(" · ${update.releaseDate}")
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (update.releaseNotes.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Text("更新日志", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 240.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    update.releaseNotes.forEach { line ->
                        Text(
                            "• $line",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = onDownload,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("立即更新")
            }
            if (!update.forceUpdate) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onSkipVersion) { Text("不再提示") }
                    TextButton(onClick = onDismiss) { Text("稍后再说") }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column { content() }
    }
}

@Composable
private fun SwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RowIcon(icon, enabled)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                color = if (enabled) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled
        )
    }
}

@Composable
private fun NavRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    value: String? = null,
    badge: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RowIcon(icon, enabled)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                color = if (enabled) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
            )
        }
        if (value != null) {
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium,
                color = if (enabled) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
            )
            Spacer(Modifier.width(4.dp))
        }
        if (badge) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.error)
            )
            Spacer(Modifier.width(6.dp))
        }
        Icon(
            Icons.Rounded.KeyboardArrowRight,
            null,
            tint = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
        )
    }
}

@Composable
private fun RowIcon(icon: ImageVector, enabled: Boolean) {
    val alpha = if (enabled) 1f else 0.45f
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = alpha)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            null,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = alpha)
        )
    }
}

