package com.android.aluaide.next

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipInputStream

/** 导入类型：项目（app.json）或模块（config.json），与旧版 ImportActivity 的判定一致。 */
enum class ImportKind { PROJECT, MODULE }

/** 解压并识别后的待确认信息。root 为解压目录内真正的包根目录。 */
data class ImportPreview(
    val kind: ImportKind,
    val root: File,
    val tempDir: File,
    val title: String,
    val lines: List<String>,
    val targetName: String,
    val renamed: Boolean
)

object ProjectImporter {

    private const val MAX_ENTRIES = 20000
    private const val MAX_TOTAL_BYTES = 512L * 1024 * 1024

    /** 解压到临时目录并识别包类型，失败时抛出带可读原因的异常。 */
    suspend fun prepare(ctx: Context, uri: Uri): ImportPreview = withContext(Dispatchers.IO) {
        val tempDir = File(ctx.cacheDir, "import_tmp/${System.currentTimeMillis()}")
        if (tempDir.exists()) tempDir.deleteRecursively()
        if (!tempDir.mkdirs()) throw IllegalStateException("无法创建临时目录")

        try {
            val fallbackName = queryDisplayName(ctx, uri)
                ?.substringBeforeLast('.')
                ?.trim()
                .orEmpty()
            unzip(ctx, uri, tempDir)
            val root = findRoot(tempDir)
                ?: throw IllegalStateException("压缩包内未找到 app.json 或 config.json，无法识别为项目或模块")

            val appJson = File(root, "app.json")
            val moduleJson = File(root, "config.json")
            return@withContext when {
                appJson.isFile -> buildProjectPreview(ctx, tempDir, root, appJson, fallbackName)
                moduleJson.isFile -> buildModulePreview(ctx, tempDir, root, moduleJson, fallbackName)
                else -> throw IllegalStateException("压缩包内未找到 app.json 或 config.json")
            }
        } catch (t: Throwable) {
            tempDir.deleteRecursively()
            throw t
        }
    }

    /** 把临时目录内容复制到正式目录，返回最终目录。成功后临时目录会被清理。 */
    suspend fun commit(ctx: Context, preview: ImportPreview): File = withContext(Dispatchers.IO) {
        var target: File? = null
        try {
            val parent = targetParent(ctx, preview.kind)
            if (!parent.exists() && !parent.mkdirs()) {
                throw IllegalStateException("无法访问${if (preview.kind == ImportKind.PROJECT) "项目" else "模块"}存储目录")
            }
            // 确认阶段目录名可能已被占用，提交时再取一次唯一名，避免覆盖已有内容
            target = uniqueTarget(parent, preview.targetName)
            copyDir(preview.root, target)
            if (!target.isDirectory || target.listFiles().isNullOrEmpty()) {
                throw IllegalStateException("复制失败，目标目录为空")
            }
            if (preview.kind == ImportKind.PROJECT) {
                // 自动改名时同步 app.json 的 name，保证列表显示名与目录名一致
                val appFile = File(target, "app.json")
                if (appFile.isFile) {
                    try {
                        val j = JSONObject(appFile.readText(Charsets.UTF_8))
                        if (j.optString("name") != target.name) {
                            j.put("name", target.name)
                            appFile.writeText(j.toString(2), Charsets.UTF_8)
                        }
                    } catch (_: Throwable) {
                    }
                }
            }
            target
        } catch (t: Throwable) {
            try {
                target?.deleteRecursively()
            } catch (_: Throwable) {
            }
            throw t
        } finally {
            preview.tempDir.deleteRecursively()
        }
    }

    fun cleanup(preview: ImportPreview) {
        try {
            preview.tempDir.deleteRecursively()
        } catch (_: Throwable) {
        }
    }

    private fun buildProjectPreview(
        ctx: Context,
        tempDir: File,
        root: File,
        appJson: File,
        fallbackName: String
    ): ImportPreview {
        val json = try {
            JSONObject(appJson.readText(Charsets.UTF_8))
        } catch (t: Throwable) {
            throw IllegalStateException("app.json 解析失败：${t.message ?: "格式错误"}")
        }
        val name = sanitizeName(json.optString("name").trim().ifEmpty { fallbackName }.ifEmpty { "导入的项目" })
        val pkg = json.optString("packageName", "")
        val versionName = json.optString("versionName", "")
        val versionCode = json.optInt("versionCode", 0)
        val permissionCount = json.optJSONArray("userPermission")?.length() ?: 0
        val lines = ArrayList<String>()
        lines.add("包名：${pkg.ifBlank { "（未设置）" }}")
        lines.add("版本名：${versionName.ifBlank { "（未设置）" }}")
        lines.add("版本号：$versionCode")
        lines.add("权限数：$permissionCount")

        val parent = targetParent(ctx, ImportKind.PROJECT)
        val (targetName, renamed) = resolveTarget(parent, name)
        if (renamed) lines.add("目标：$targetName（同名已存在，自动改名）")
        return ImportPreview(ImportKind.PROJECT, root, tempDir, name, lines, targetName, renamed)
    }

    private fun buildModulePreview(
        ctx: Context,
        tempDir: File,
        root: File,
        configJson: File,
        fallbackName: String
    ): ImportPreview {
        val json = try {
            JSONObject(configJson.readText(Charsets.UTF_8))
        } catch (t: Throwable) {
            throw IllegalStateException("config.json 解析失败：${t.message ?: "格式错误"}")
        }
        val id = json.optString("name").trim()
        val display = json.optString("displayName").trim()
        val title = display.ifEmpty { id }.ifEmpty { fallbackName }.ifEmpty { "导入的模块" }
        val dirName = sanitizeName(id.ifEmpty { display }.ifEmpty { fallbackName }.ifEmpty { "module" })
        val author = json.optString("author", "")
        val version = json.opt("version")?.toString().orEmpty()
        val description = json.optString("description", "").trim()
        val lines = ArrayList<String>()
        if (id.isNotBlank()) lines.add("标识：$id")
        lines.add("作者：${author.ifBlank { "（未填写）" }}")
        lines.add("版本：${version.ifBlank { "（未填写）" }}")
        if (description.isNotEmpty()) lines.add("说明：$description")

        val parent = targetParent(ctx, ImportKind.MODULE)
        val (targetName, renamed) = resolveTarget(parent, dirName)
        if (renamed) lines.add("目标：$targetName（同名已存在，自动改名）")
        return ImportPreview(ImportKind.MODULE, root, tempDir, title, lines, targetName, renamed)
    }

    private fun targetParent(ctx: Context, kind: ImportKind): File {
        return if (kind == ImportKind.PROJECT) {
            Kernel.projectsRoot(ctx)
        } else {
            // 与旧版 AppProjectConfig.getIDEModuleDir(context) 一致：externalFilesDir/modules
            File(ctx.getExternalFilesDir(null), "modules")
        }
    }

    /** 与原版“同名直接覆盖合并”不同，这里自动加序号避免破坏已有项目/模块。 */
    private fun resolveTarget(parent: File, base: String): Pair<String, Boolean> {
        if (!File(parent, base).exists()) return base to false
        var i = 2
        while (i < 10000) {
            val candidate = "$base ($i)"
            if (!File(parent, candidate).exists()) return candidate to true
            i++
        }
        return "$base (${System.currentTimeMillis()})" to true
    }

    private fun uniqueTarget(parent: File, preferred: String): File {
        if (!File(parent, preferred).exists()) return File(parent, preferred)
        return File(parent, resolveTarget(parent, preferred).first)
    }

    private fun sanitizeName(raw: String): String {
        var s = raw.trim()
        s = s.replace('/', '_').replace('\\', '_').replace(':', '_')
            .replace('*', '_').replace('?', '_').replace('"', '_')
            .replace('<', '_').replace('>', '_').replace('|', '_')
        s = s.trim().trimEnd('.')
        if (s.isEmpty() || s == "." || s == "..") s = "imported"
        return s
    }

    private fun queryDisplayName(ctx: Context, uri: Uri): String? {
        return try {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
        } catch (_: Throwable) {
            null
        }
    }

    private fun unzip(ctx: Context, uri: Uri, outDir: File) {
        val base = outDir.canonicalPath + File.separator
        var entries = 0
        var total = 0L
        var files = 0
        val input = openInput(ctx, uri)
        input.use { raw ->
            ZipInputStream(raw).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    entries++
                    if (entries > MAX_ENTRIES) throw IllegalStateException("压缩包内文件过多，已中止")
                    val name = entry.name.replace('\\', '/')
                    if (name.isNotBlank()) {
                        val target = File(outDir, name)
                        if (!target.canonicalPath.startsWith(base)) {
                            throw IllegalStateException("压缩包包含非法路径：${entry.name}")
                        }
                        if (entry.isDirectory) {
                            target.mkdirs()
                        } else {
                            target.parentFile?.mkdirs()
                            FileOutputStream(target).use { out ->
                                val buf = ByteArray(16 * 1024)
                                while (true) {
                                    val n = zip.read(buf)
                                    if (n < 0) break
                                    total += n
                                    if (total > MAX_TOTAL_BYTES) {
                                        throw IllegalStateException("压缩包解压后体积过大，已中止")
                                    }
                                    out.write(buf, 0, n)
                                }
                            }
                            files++
                        }
                    }
                    zip.closeEntry()
                }
            }
        }
        if (files == 0) throw IllegalStateException("压缩包为空或不是有效的 zip 文件")
    }

    /** 打开输入流；兼容外部打开 .fap 时传入的 file:// Uri。 */
    private fun openInput(ctx: Context, uri: Uri): InputStream {
        if (uri.scheme == "file") {
            val path = uri.path
            if (!path.isNullOrBlank()) {
                val f = File(path)
                if (f.isFile) return f.inputStream()
            }
        }
        return ctx.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("无法读取所选文件")
    }

    /** 包根目录：优先 temp 本身，其次唯一一层子目录（兼容带顶层文件夹的压缩包）。 */
    private fun findRoot(tempDir: File): File? {
        if (File(tempDir, "app.json").isFile || File(tempDir, "config.json").isFile) return tempDir
        val children = tempDir.listFiles()?.filter { it.isDirectory } ?: return null
        val candidates = children.filter {
            File(it, "app.json").isFile || File(it, "config.json").isFile
        }
        return when {
            candidates.size == 1 -> candidates[0]
            candidates.isEmpty() && children.size == 1 -> findRoot(children[0])
            else -> null
        }
    }

    private fun copyDir(src: File, dst: File) {
        if (!src.isDirectory) throw IllegalStateException("源目录不存在")
        if (!dst.exists() && !dst.mkdirs()) throw IllegalStateException("无法创建目标目录")
        val list = src.listFiles() ?: return
        for (f in list) {
            val to = File(dst, f.name)
            if (f.isDirectory) {
                copyDir(f, to)
            } else {
                f.inputStream().use { input ->
                    FileOutputStream(to).use { out -> input.copyTo(out) }
                }
            }
        }
    }
}

/** 给对话框显示用的小工具。 */
fun ImportPreview.kindLabel(): String =
    if (kind == ImportKind.PROJECT) "项目" else "模块"
