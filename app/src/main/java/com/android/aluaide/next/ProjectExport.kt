package com.android.aluaide.next

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 把项目目录压缩成标准 ZIP 内容、扩展名为 .fap 的项目包。
 * 项目文件直接位于压缩包根目录（app.json 在根），与 ProjectImporter「导入项目」完全兼容。
 */
object ProjectExporter {

    /**
     * 生成导出文件名，沿用原版规则：`项目名_版本名.fap`（版本名为空时退化为 `项目名.fap`）。
     */
    fun fileName(name: String, versionName: String = ""): String {
        val base = sanitize(name).ifEmpty { "project" }
        val ver = sanitize(versionName)
        return if (ver.isEmpty()) "$base.fap" else "${base}_$ver.fap"
    }

    private fun sanitize(raw: String): String = raw.trim()
        .replace(Regex("[\\\\/:*?\"<>|\\r\\n\\t]"), "_")
        .replace(Regex("\\.+"), ".")
        .trim('.')

    /** 压缩项目目录到 cacheDir/exports/<名称>.fap，返回生成的文件。 */
    suspend fun pack(ctx: Context, projectDir: File, displayName: String, versionName: String = ""): File =
        withContext(Dispatchers.IO) {
            if (!projectDir.isDirectory) throw IllegalStateException("项目目录不存在")
            val outDir = File(ctx.cacheDir, "exports")
            if (!outDir.exists() && !outDir.mkdirs()) throw IllegalStateException("无法创建导出目录")
            val out = File(outDir, fileName(displayName, versionName))
            if (out.exists()) out.delete()
            var zos: ZipOutputStream? = null
            try {
                zos = ZipOutputStream(BufferedOutputStream(FileOutputStream(out)))
                val base = projectDir.canonicalPath
                zipDir(projectDir, base, zos)
            } catch (t: Throwable) {
                try {
                    zos?.close()
                } catch (_: Throwable) {
                }
                out.delete()
                throw t
            } finally {
                try {
                    zos?.close()
                } catch (_: Throwable) {
                }
            }
            if (!out.isFile || out.length() <= 0L) throw IllegalStateException("导出文件为空")
            out
        }

    /** 把已生成的 .fap 写入用户通过系统保存对话框选定的位置。 */
    suspend fun writeTo(ctx: Context, src: File, uri: Uri): Unit = withContext(Dispatchers.IO) {
        val out = ctx.contentResolver.openOutputStream(uri)
            ?: throw IllegalStateException("无法写入所选位置")
        out.use { target ->
            src.inputStream().use { input -> input.copyTo(target) }
        }
    }

    private fun zipDir(dir: File, base: String, zos: ZipOutputStream) {
        val children = dir.listFiles()?.sortedBy { it.name } ?: return
        for (f in children) {
            val rel = f.canonicalPath.removePrefix(base).trimStart(File.separatorChar)
            if (rel.isEmpty()) continue
            when {
                f.isDirectory -> {
                    zos.putNextEntry(ZipEntry("$rel/"))
                    zos.closeEntry()
                    zipDir(f, base, zos)
                }
                f.isFile -> {
                    zos.putNextEntry(ZipEntry(rel))
                    f.inputStream().use { it.copyTo(zos) }
                    zos.closeEntry()
                }
            }
        }
    }
}
