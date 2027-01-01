import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.appcompat.app.AppCompatActivity
import com.android.aluaide.R
import com.android.aluaide.core.config.AppConfig
import com.android.aluaide.next.FusionNextTheme
import com.android.aluaide.next.Kernel
import com.android.aluaide.project.ProjectManifest
import com.android.aluaide.project.g
import com.google.android.material.appbar.AppBarLayout
import org.json.JSONObject
import java.io.File

/**
 * 项目编辑器「清单」页（Material3 Compose 重写版）。
 *
 * 原实现位于运行时 jar 的默认包类 d，版本等配置只改内存里的 AppConfig，离开页面时才写 app.json，
 * 与 AndroidManifest.xml 编辑页互相覆盖。这里改为：
 * - 保存时立即写 app.json，并调用 ProjectManifest.syncConfigAttributes 同步清单里的
 *   包名 / versionCode / versionName / 应用名称；
 * - 从 AndroidManifest.xml 编辑页返回时按磁盘 app.json 内容刷新字段（并回写编辑器内存对象），
 *   两边始终一致。
 */
class d : com.android.aluaide.editor.ui.fragment.s() {

    companion object {
        private const val REQ_GALLERY = 2
        private const val REQ_DESIGNER = 3

        @JvmField
        val r = a()
    }

    class a {
        fun a(): d = d()
    }

    private var appJsonFile: File? = null
    private var themeDir: File? = null
    private var projectDir: File? = null
    private var project: g? = null
    private var lastJson: String? = null
    private var lastIconStamp: Long = -1L
    private var savedToolbarScrollFlags: Int? = null

    private var appName by mutableStateOf("")
    private var packageName by mutableStateOf("")
    private var versionName by mutableStateOf("")
    private var versionCode by mutableStateOf("")
    private var theme by mutableStateOf("Default_Light.json")
    private var dirty by mutableStateOf(false)
    private var iconBitmap by mutableStateOf<Bitmap?>(null)
    private var showIconDialog by mutableStateOf(false)
    private var showThemeDialog by mutableStateOf(false)
    private var themes by mutableStateOf<List<String>>(emptyList())

    /** 由 EditorActivity 在 attach 前调用，传入项目 app.json 路径。 */
    fun w(file: File) {
        appJsonFile = file
        if (projectDir == null) projectDir = file.parentFile
    }

    /** 由 EditorActivity 在 attach 前调用，传入项目主题目录。 */
    fun x(file: File) {
        themeDir = file
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        f()?.j(false)
        setHasOptionsMenu(true)
        resolveProject()
        reloadFromDisk(force = true)
        refreshIcon(force = true)
        (activity as? AppCompatActivity)?.supportActionBar?.setSubtitle(R.string.manifest)
    }

    private fun resolveProject() {
        if (project == null) {
            try {
                val vm = ViewModelProvider(requireActivity())[com.android.aluaide.e.c.a::class.java]
                project = vm.c().value
            } catch (_: Throwable) {
                project = null
            }
        }
        val dir = projectDir
            ?: appJsonFile?.parentFile
            ?: project?.j()
        if (dir != null) {
            projectDir = dir
            if (appJsonFile == null) appJsonFile = File(dir, "app.json")
            if (themeDir == null) themeDir = File(dir, "theme")
        }
        if (project == null) {
            val dir2 = projectDir
            if (dir2 != null) {
                try {
                    project = g(dir2)
                } catch (_: Throwable) {
                }
            }
        }
    }

    /**
     * 编辑器 Activity 的 Toolbar 带有 layout_scrollFlags，CoordinatorLayout 会把 fragment 容器
     * 测量成「屏幕高度 + 可折叠高度」，导致页面底部多出约一个 Toolbar 高度的不可见区域，
     * 清单页最底部的保存按钮会被截掉一半。这里在清单页显示期间取消折叠，页面高度恢复正常；
     * 离开页面时在 onDestroyView 还原。
     */
    private fun pinEditorToolbar() {
        val appbar = activity?.findViewById<AppBarLayout>(R.id.appbar) ?: return
        val toolbar = appbar.findViewById<View>(R.id.toolbar) ?: return
        val lp = toolbar.layoutParams as? AppBarLayout.LayoutParams ?: return
        if (savedToolbarScrollFlags == null) {
            savedToolbarScrollFlags = lp.scrollFlags
        }
        if (lp.scrollFlags != 0) {
            lp.scrollFlags = 0
            toolbar.layoutParams = lp
            appbar.requestLayout()
        }
        appbar.setExpanded(true, false)
    }

    private fun restoreEditorToolbar() {
        val flags = savedToolbarScrollFlags ?: return
        savedToolbarScrollFlags = null
        val appbar = activity?.findViewById<AppBarLayout>(R.id.appbar) ?: return
        val toolbar = appbar.findViewById<View>(R.id.toolbar) ?: return
        val lp = toolbar.layoutParams as? AppBarLayout.LayoutParams ?: return
        lp.scrollFlags = flags
        toolbar.layoutParams = lp
        appbar.requestLayout()
    }

    override fun onDestroyView() {
        restoreEditorToolbar()
        super.onDestroyView()
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val ctx = requireContext()
        pinEditorToolbar()
        return ComposeView(ctx).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                FusionNextTheme(darkTheme = Kernel.isNight(ctx)) {
                    ManifestConfigScreen(
                        appName = appName,
                        packageName = packageName,
                        versionName = versionName,
                        versionCode = versionCode,
                        theme = theme,
                        iconBitmap = iconBitmap,
                        themes = themes,
                        showIconDialog = showIconDialog,
                        showThemeDialog = showThemeDialog,
                        onNameChange = { appName = it; dirty = true },
                        onPackageChange = { packageName = it; dirty = true },
                        onVersionNameChange = { versionName = it; dirty = true },
                        onVersionCodeChange = { versionCode = it; dirty = true },
                        onPickIcon = { showIconDialog = true },
                        onDismissIcon = { showIconDialog = false },
                        onPickDesigner = {
                            showIconDialog = false
                            openIconDesigner()
                        },
                        onPickGallery = {
                            showIconDialog = false
                            openGallery()
                        },
                        onPickTheme = {
                            themes = loadThemes()
                            showThemeDialog = true
                        },
                        onDismissTheme = { showThemeDialog = false },
                        onSelectTheme = {
                            showThemeDialog = false
                            selectTheme(it)
                        },
                        onOpenManifest = { openManifestEditor() },
                        onSave = { saveConfig(true) }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resolveProject()
        // 从 AndroidManifest.xml 编辑页返回或其它入口改动 app.json 后，按磁盘内容刷新。
        reloadFromDisk(force = false)
        refreshIcon(force = false)
    }

    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        super.onCreateOptionsMenu(menu, inflater)
        inflater.inflate(R.menu.editor_manifest_menu, menu)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == R.id.save) {
            hideKeyboard()
            saveConfig(true)
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != android.app.Activity.RESULT_OK || data == null) return
        when (requestCode) {
            REQ_GALLERY -> {
                val paths = try {
                    com.android.aluaide.g.m.d(data)
                } catch (_: Throwable) {
                    null
                }
                val path = paths?.firstOrNull()
                if (!path.isNullOrEmpty()) applyIcon(File(path))
            }
            REQ_DESIGNER -> {
                val uri: Uri? = data.data
                val path = uri?.path
                if (!path.isNullOrEmpty()) applyIcon(File(path))
            }
        }
    }

    // ------------------------------------------------------------------ data

    private fun reloadFromDisk(force: Boolean) {
        val file = appJsonFile ?: return
        if (!file.isFile) return
        val text = try {
            file.readText()
        } catch (_: Throwable) {
            return
        }
        if (!force && text == lastJson) return
        lastJson = text
        val json = try {
            JSONObject(text)
        } catch (_: Throwable) {
            return
        }
        val cfg = project?.b()
        val name = json.optString("name", cfg?.name ?: "")
        val pkg = json.optString("packageName", cfg?.packageName ?: "")
        val code = json.optInt("versionCode", cfg?.versionCode?.takeIf { it > 0 } ?: 1)
        val vName = json.optString("versionName", cfg?.versionName ?: "1.0.0")
        val th = json.optString("theme", cfg?.theme ?: "Default_Light.json")
        appName = name
        packageName = pkg
        versionName = vName
        versionCode = code.toString()
        theme = th
        dirty = false
        // 同步编辑器内存里的项目配置，避免其它页面/打包读到旧值。
        if (cfg != null) {
            cfg.name = name
            cfg.packageName = pkg
            cfg.versionCode = code
            cfg.versionName = vName
            cfg.theme = th
            val perms = json.optJSONArray("userPermission")
            if (perms != null) {
                val list = ArrayList<String>()
                for (i in 0 until perms.length()) list.add(perms.optString(i))
                cfg.userPermission = list
            }
        }
    }

    private fun writeAppJson(cfg: AppConfig) {
        val file = appJsonFile ?: return
        val json = if (file.isFile) {
            try {
                JSONObject(file.readText())
            } catch (_: Throwable) {
                JSONObject()
            }
        } else {
            JSONObject()
        }
        json.put("name", cfg.name ?: "")
        json.put("packageName", cfg.packageName ?: "")
        json.put("versionCode", cfg.versionCode)
        json.put("versionName", cfg.versionName ?: "1.0.0")
        json.put("theme", cfg.theme ?: "Default_Light.json")
        val text = json.toString(2)
        file.writeText(text, Charsets.UTF_8)
        lastJson = text
    }

    private fun saveConfig(showToast: Boolean): Boolean {
        resolveProject()
        val name = appName.trim()
        val pkg = packageName.trim()
        val vName = versionName.trim()
        val code = versionCode.trim().toIntOrNull()
        if (name.isEmpty()) {
            toast("应用名称不能为空")
            return false
        }
        if (!ProjectManifest.isValidPackage(pkg)) {
            toast("包名格式不正确，应类似 com.example.app")
            return false
        }
        if (vName.isEmpty()) {
            toast("版本名不能为空")
            return false
        }
        if (code == null || code <= 0) {
            toast("版本代码必须是正整数")
            return false
        }
        val cfg = project?.b() ?: AppConfig()
        cfg.name = name
        cfg.packageName = pkg
        cfg.versionCode = code
        cfg.versionName = vName
        cfg.theme = theme
        try {
            writeAppJson(cfg)
        } catch (t: Throwable) {
            toast("写入 app.json 失败：${t.message}")
            return false
        }
        val dir = projectDir
        if (dir != null) {
            try {
                ProjectManifest.ensure(requireContext(), dir, cfg)
                ProjectManifest.syncConfigAttributes(dir, cfg)
            } catch (_: Throwable) {
            }
        }
        dirty = false
        if (showToast) toast("已保存，并同步 AndroidManifest.xml")
        return true
    }

    private fun openManifestEditor() {
        hideKeyboard()
        // 有未保存的版本设置时先落盘并同步清单，再进入清单编辑页，避免两边显示不一致。
        if (dirty && !saveConfig(false)) return
        resolveProject()
        val file = appJsonFile ?: project?.c() ?: return
        try {
            val intent = Intent(requireContext(), com.android.aluaide.permpanel.ManifestEditorActivity::class.java)
            intent.putExtra("app_json", file.absolutePath)
            startActivity(intent)
        } catch (t: Throwable) {
            toast("打开清单编辑页失败：${t.message}")
        }
    }

    private fun openIconDesigner() {
        try {
            val intent = Intent()
            intent.setClassName(requireContext(), "com.icon.designer.IconDesignerActivity")
            startActivityForResult(intent, REQ_DESIGNER)
        } catch (t: Throwable) {
            toast("无法打开图标设计器：${t.message}")
        }
    }

    private fun openGallery() {
        try {
            com.android.aluaide.g.m.b(this, REQ_GALLERY, 1)
        } catch (t: Throwable) {
            toast("无法打开相册：${t.message}")
        }
    }

    private fun loadThemes(): List<String> {
        val dir = themeDir ?: projectDir?.let { File(it, "theme") }
        val files = dir?.listFiles { f -> f.isFile && f.name.endsWith(".json") } ?: emptyArray()
        return files.map { it.name }.sorted()
    }

    private fun selectTheme(name: String) {
        theme = name
        val cfg = project?.b()
        if (cfg != null) cfg.theme = name
        // 主题选择与原实现一致：立即持久化，不必等离开页面。
        val file = appJsonFile
        if (file != null) {
            try {
                val json = if (file.isFile) {
                    JSONObject(file.readText())
                } else {
                    JSONObject()
                }
                json.put("theme", name)
                val text = json.toString(2)
                file.writeText(text, Charsets.UTF_8)
                lastJson = text
            } catch (_: Throwable) {
            }
        }
    }

    // ------------------------------------------------------------------ icon

    private fun iconFile(): File? {
        val dir = projectDir ?: return null
        return try {
            project?.d() ?: File(dir, "icon.png")
        } catch (_: Throwable) {
            File(dir, "icon.png")
        }
    }

    private fun refreshIcon(force: Boolean) {
        val file = iconFile() ?: return
        val stamp = if (file.isFile) file.lastModified() else -1L
        if (!force && stamp == lastIconStamp) return
        lastIconStamp = stamp
        if (!file.isFile) {
            iconBitmap = null
            return
        }
        Thread(Runnable {
            val bmp = try {
                BitmapFactory.decodeFile(file.absolutePath)
            } catch (_: Throwable) {
                null
            }
            activity?.runOnUiThread {
                if (isAdded) iconBitmap = bmp
            }
        }, "manifest-icon-load").start()
    }

    private fun applyIcon(src: File) {
        if (!src.isFile) {
            toast("未找到所选图标文件")
            return
        }
        val dst = iconFile() ?: return
        try {
            dst.parentFile?.mkdirs()
            if (src.absolutePath != dst.absolutePath) {
                src.inputStream().use { input ->
                    dst.outputStream().use { output -> input.copyTo(output) }
                }
            }
            refreshIcon(force = true)
            toast("图标已更新")
        } catch (t: Throwable) {
            toast("更新图标失败：${t.message}")
        }
    }

    private fun hideKeyboard() {
        try {
            val imm = requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.hideSoftInputFromWindow(view?.windowToken, 0)
        } catch (_: Throwable) {
        }
    }

    private fun toast(msg: String) {
        val ctx = context ?: return
        Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
    }

    override fun getViewPager(): androidx.viewpager.widget.ViewPager? = null

    override fun i(keyCode: Int, event: KeyEvent?): Boolean = false
}

// ==================== Compose 界面 ====================

@Composable
private fun ManifestConfigScreen(
    appName: String,
    packageName: String,
    versionName: String,
    versionCode: String,
    theme: String,
    iconBitmap: Bitmap?,
    themes: List<String>,
    showIconDialog: Boolean,
    showThemeDialog: Boolean,
    onNameChange: (String) -> Unit,
    onPackageChange: (String) -> Unit,
    onVersionNameChange: (String) -> Unit,
    onVersionCodeChange: (String) -> Unit,
    onPickIcon: () -> Unit,
    onDismissIcon: () -> Unit,
    onPickDesigner: () -> Unit,
    onPickGallery: () -> Unit,
    onPickTheme: () -> Unit,
    onDismissTheme: () -> Unit,
    onSelectTheme: (String) -> Unit,
    onOpenManifest: () -> Unit,
    onSave: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPickIcon() }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.size(64.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                val bmp = iconBitmap
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = "应用图标",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(56.dp).clip(RoundedCornerShape(12.dp))
                                    )
                                } else {
                                    Image(
                                        painter = painterResource(R.drawable.icon),
                                        contentDescription = "应用图标",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(56.dp).clip(RoundedCornerShape(12.dp))
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "应用图标",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "点击更换图标（图标设计器 / 相册）",
                                style = MaterialTheme.typography.bodySmall,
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
            }

            item { SectionTitle("应用信息") }
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedTextField(
                            value = appName,
                            onValueChange = onNameChange,
                            label = { Text("应用名称") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = packageName,
                            onValueChange = onPackageChange,
                            label = { Text("应用包名") },
                            supportingText = { Text("例如 com.example.app", fontSize = 11.5.sp) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedTextField(
                                value = versionName,
                                onValueChange = onVersionNameChange,
                                label = { Text("版本名") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = versionCode,
                                onValueChange = onVersionCodeChange,
                                label = { Text("版本代码") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Text(
                            "保存后会同时写入 app.json 并同步到 AndroidManifest.xml 的 package、versionCode、versionName 与应用名称。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item { SectionTitle("外观") }
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPickTheme() }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.Palette,
                            null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "主题",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                theme.removeSuffix(".json"),
                                style = MaterialTheme.typography.bodySmall,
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
            }

            item { SectionTitle("清单与权限") }
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenManifest() }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.Description,
                            null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "AndroidManifest.xml",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "编辑清单与权限，版本设置与当前页面保持一致",
                                style = MaterialTheme.typography.bodySmall,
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
            }

            item {
                Button(
                    onClick = onSave,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("保存修改", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    if (showIconDialog) {
        AlertDialog(
            onDismissRequest = onDismissIcon,
            title = { Text("更换图标") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = onPickDesigner,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("图标设计器") }
                    TextButton(
                        onClick = onPickGallery,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("从相册选择") }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = onDismissIcon) { Text("取消") }
            }
        )
    }

    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = onDismissTheme,
            title = { Text("选择主题") },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    if (themes.isEmpty()) {
                        Text(
                            "项目 theme 目录下没有主题文件",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    themes.forEach { name ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelectTheme(name) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = name == theme,
                                onClick = { onSelectTheme(name) }
                            )
                            Text(name.removeSuffix(".json"), fontSize = 15.sp)
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = onDismissTheme) { Text("取消") }
            }
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
    )
}
