package com.android.aluaide.next

import android.content.Context
import androidx.compose.runtime.Immutable
import com.android.aluaide.core.config.AppConfig
import com.android.aluaide.project.ProjectManifest
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.Collections
import java.util.zip.ZipInputStream

@Immutable
data class ProjectInfo(
    val dir: File,
    val name: String,
    val packageName: String,
    val versionName: String,
    val updatedAt: Long
)

data class ProjectTemplate(
    val dirName: String,
    val title: String,
    val description: String,
    val tag: String
)

object ProjectStore {

    val templates: List<ProjectTemplate> = listOf(
        ProjectTemplate("basic", "基础", "标准应用栏、浮动按钮与示例菜单，适合快速上手", "推荐"),
        ProjectTemplate("empty", "标准空白", "干净的空白页面与标题栏，适合从零编写界面", "极简"),
        ProjectTemplate("custom", "自定义视图", "使用 ALY 布局文件搭配 Material 输入框与卡片视图", "ALY 布局"),
        ProjectTemplate("drawer", "侧滑栏", "左侧抽屉菜单与页面切换，自带专用主题和夜间配色", "含专用主题"),
        ProjectTemplate("bottom", "底栏", "底部导航栏配合多标签页面切换，适合多模块应用", "底部导航"),
        ProjectTemplate("tab", "标签栏", "顶部标签指示器与左右滑动切换页面", "顶部标签")
    )

    private val defaultPermissions = listOf(
        "android.permission.INTERNET",
        "android.permission.ACCESS_NETWORK_STATE",
        "android.permission.ACCESS_WIFI_STATE",
        "android.permission.REQUEST_INSTALL_PACKAGES"
    )

    private val cacheLock = Any()
    private val cache = HashMap<String, CacheEntry>()

    private data class CacheEntry(
        val jsonModified: Long,
        val jsonSize: Long,
        val dirModified: Long,
        val info: ProjectInfo
    )

    /**
     * 扫描项目目录。按 app.json 的修改时间 / 大小与项目目录时间做缓存，
     * 首页每次 onResume 刷新时不再重复读取并解析所有 app.json。
     */
    fun load(c: Context): List<ProjectInfo> {
        val root = Kernel.projectsRoot(c)
        val children = root.listFiles()
        if (children == null) {
            synchronized(cacheLock) { cache.clear() }
            return emptyList()
        }
        val result = ArrayList<ProjectInfo>(children.size)
        val seen = HashSet<String>(children.size)
        synchronized(cacheLock) {
            for (dir in children) {
                if (!dir.isDirectory) continue
                val path = dir.absolutePath
                seen.add(path)
                val appFile = File(dir, "app.json")
                if (!appFile.isFile) {
                    cache.remove(path)
                    continue
                }
                val jsonModified = appFile.lastModified()
                val jsonSize = appFile.length()
                val dirModified = dir.lastModified()
                val cached = cache[path]
                if (cached != null &&
                    cached.jsonModified == jsonModified &&
                    cached.jsonSize == jsonSize &&
                    cached.dirModified == dirModified
                ) {
                    result.add(cached.info)
                    continue
                }
                val json = readJson(appFile) ?: continue
                val info = ProjectInfo(
                    dir = dir,
                    name = json.optString("name", dir.name).ifBlank { dir.name },
                    packageName = json.optString("packageName", ""),
                    versionName = json.optString("versionName", "1.0.0"),
                    updatedAt = dirModified
                )
                cache[path] = CacheEntry(jsonModified, jsonSize, dirModified, info)
                result.add(info)
            }
            cache.keys.retainAll(seen)
        }
        Collections.sort(result) { a, b -> b.updatedAt.compareTo(a.updatedAt) }
        return result
    }

    @JvmOverloads
    fun create(c: Context, name: String, pkg: String, templateDir: String = "basic"): Result<File> = runCatching {
        val template = templates.firstOrNull { it.dirName == templateDir }
            ?: throw IllegalStateException("未找到所选模板：$templateDir")
        if (name.isBlank() || name == "." || name == "..") {
            throw IllegalStateException("项目名称无效")
        }
        val root = Kernel.projectsRoot(c)
        if (!root.exists() && !root.mkdirs()) {
            throw IllegalStateException("无法访问项目存储目录")
        }
        val dir = File(root, name)
        if (dir.exists()) throw IllegalStateException("同名项目已存在")

        try {
            val pages = File(dir, "pages/main")
            val theme = File(dir, "theme")
            pages.mkdirs()
            theme.mkdirs()

            copyAsset(c, "project/Default_Light.json", File(theme, "Default_Light.json"))
            val extracted = copyTemplate(c, "templates.zip", "${template.dirName}/", pages)
            if (extracted <= 0) {
                throw IllegalStateException("模板「${template.title}」解压失败或内容为空")
            }
            if (!File(pages, "main.lua").isFile) {
                throw IllegalStateException("模板「${template.title}」缺少 main.lua")
            }

            // 与原版 project.b 一致：模板内的 theme、images 提升到项目根目录
            for (sub in listOf("theme", "images")) {
                val src = File(pages, sub)
                if (src.isDirectory) {
                    val dst = File(dir, sub)
                    if (!src.copyRecursively(dst, overwrite = true)) {
                        throw IllegalStateException("模板资源目录 $sub 复制失败")
                    }
                    src.deleteRecursively()
                }
            }
            File(pages, "control.json").writeText("[]", Charsets.UTF_8)

            val permArray = JSONArray()
            for (p in defaultPermissions) permArray.put(p)

            val json = JSONObject()
                .put("name", name)
                .put("packageName", pkg)
                .put("versionCode", 1)
                .put("versionName", "1.0.0")
                .put("userPermission", permArray)
                .put("theme", "Default_Light.json")
            File(dir, "app.json").writeText(json.toString(2), Charsets.UTF_8)

            val config = AppConfig().apply {
                setName(name)
                setPackageName(pkg)
                setVersionCode(1)
                setVersionName("1.0.0")
                setTheme("Default_Light.json")
                setUserPermission(ArrayList(defaultPermissions))
            }
            ProjectManifest.ensure(c, dir, config)
            dir
        } catch (t: Throwable) {
            try {
                dir.deleteRecursively()
            } catch (_: Throwable) {
            }
            throw t
        }
    }

    fun delete(dir: File): Boolean {
        return try {
            dir.deleteRecursively()
        } catch (t: Throwable) {
            false
        }
    }

    private fun readJson(f: File): JSONObject? {
        return try {
            if (!f.isFile) return null
            JSONObject(f.readText(Charsets.UTF_8))
        } catch (t: Throwable) {
            JSONObject()
        }
    }

    private fun copyAsset(c: Context, asset: String, out: File) {
        try {
            c.assets.open(asset).use { input ->
                FileOutputStream(out).use { output -> input.copyTo(output) }
            }
        } catch (t: Throwable) {
            // 默认主题缺失时由运行内核使用内置主题兜底
        }
    }

    private fun copyTemplate(c: Context, zipAsset: String, prefix: String, outDir: File): Int {
        var count = 0
        val baseCanonical = outDir.canonicalPath + File.separator
        c.assets.open(zipAsset).use { raw ->
            ZipInputStream(raw).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    val entryName = entry.name
                    if (!entry.isDirectory && entryName.startsWith(prefix)) {
                        val rel = entryName.substring(prefix.length)
                        if (rel.isNotEmpty()) {
                            val target = File(outDir, rel)
                            if (!target.canonicalPath.startsWith(baseCanonical)) {
                                throw IllegalStateException("模板路径不合法：$entryName")
                            }
                            target.parentFile?.mkdirs()
                            FileOutputStream(target).use { out -> zip.copyTo(out) }
                            count++
                        }
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        }
        return count
    }
}
