package com.android.aluaide.next

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/** 项目修复页：扫描 projects 目录，调用内核 ProjectFixer 修复旧包名引用。 */
class RepairActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setFusionPage { RepairScreen(onBack = { finish() }) }
    }
}

private data class RepairProject(
    val dir: File,
    val name: String,
    val packageName: String,
    val versionName: String,
    val icon: Bitmap?
)

private fun loadProjects(context: android.content.Context): List<RepairProject> {
    val root = context.getExternalFilesDir("projects") ?: return emptyList()
    val dirs = root.listFiles { f -> f.isDirectory } ?: return emptyList()
    val result = ArrayList<RepairProject>()
    for (dir in dirs.sortedBy { it.name.lowercase() }) {
        val appJson = File(dir, "app.json")
        if (!appJson.isFile) continue
        try {
            val json = JSONObject(appJson.readText())
            var icon: Bitmap? = null
            val iconFile = File(dir, "icon.png")
            if (iconFile.isFile) {
                val opts = BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                icon = BitmapFactory.decodeFile(iconFile.absolutePath, opts)
            }
            result.add(
                RepairProject(
                    dir = dir,
                    name = json.optString("name", "未命名工程"),
                    packageName = json.optString("packageName", ""),
                    versionName = json.optString("versionName", "1.0.0"),
                    icon = icon
                )
            )
        } catch (_: Throwable) {
            // 跳过损坏的项目
        }
    }
    return result
}

@Composable
private fun RepairScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var projects by remember { mutableStateOf<List<RepairProject>?>(null) }
    val fixing = remember { mutableStateMapOf<String, Boolean>() }

    LaunchedEffect(Unit) {
        projects = withContext(Dispatchers.IO) { loadProjects(ctx) }
    }

    val loaded = projects
    FusionPage(
        title = "项目修复",
        subtitle = loaded?.let { "${it.size} 个项目" },
        onBack = onBack
    ) { inner ->
        Box(Modifier.fillMaxSize().padding(inner)) {
            if (loaded == null) {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            } else if (loaded.isEmpty()) {
                Text(
                    "暂无项目",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.Center)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 32.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Text(
                            "修复会把项目内的旧包名 net.fusionapp / net.fusion64j 替换为 com.android.aluaide。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }
                    items(loaded, key = { it.dir.absolutePath }) { project ->
                        ProjectRepairCard(
                            project = project,
                            fixing = fixing[project.dir.absolutePath] == true,
                            onFix = {
                                val key = project.dir.absolutePath
                                if (fixing[key] != true) {
                                    fixing[key] = true
                                    com.android.aluaide.ProjectFixer.fixProjectAsync(
                                        project.dir,
                                        object : com.android.aluaide.ProjectFixer.FixCallback {
                                            override fun onSuccess(count: Int) {
                                                fixing[key] = false
                                                val msg = if (count > 0) {
                                                    "修复完成！共修改了 $count 个 Lua 文件"
                                                } else {
                                                    "未发现需要修复的内容"
                                                }
                                                Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                                            }

                                            override fun onError(e: Exception) {
                                                fixing[key] = false
                                                Toast.makeText(
                                                    ctx,
                                                    "修复失败: ${e.message ?: e}",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        }
                                    )
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProjectRepairCard(
    project: RepairProject,
    fixing: Boolean,
    onFix: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                val bmp = project.icon
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        Icons.Rounded.Apps,
                        null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    project.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                val sub = buildString {
                    append("v").append(project.versionName)
                    if (project.packageName.isNotEmpty()) {
                        append(" • ").append(project.packageName)
                    }
                }
                Text(
                    sub,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(10.dp))
            FilledTonalButton(
                onClick = onFix,
                enabled = !fixing,
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp),
                modifier = Modifier.height(36.dp)
            ) {
                Text(if (fixing) "修复中…" else "修复", fontSize = 13.sp)
            }
        }
    }
}
