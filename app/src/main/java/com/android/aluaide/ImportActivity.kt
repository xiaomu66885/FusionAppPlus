package com.android.aluaide

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.android.aluaide.next.FusionNextTheme
import com.android.aluaide.next.ImportKind
import com.android.aluaide.next.ImportPreview
import com.android.aluaide.next.Kernel
import com.android.aluaide.next.NextMainActivity
import com.android.aluaide.next.ProjectImporter
import com.android.aluaide.next.kindLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 外部打开 .fap 文件时的导入入口（清单里注册了 VIEW intent-filter）。
 *
 * 原版实现依赖旧 MainActivity / AppConfig / ModuleConfigBean / LuaUtil，
 * 在新壳下已无法把导入结果正确落库或刷新列表；这里用 Kotlin 重写，
 * 直接复用 ProjectImporter 的解压识别与导入逻辑，与首页「导入项目 / 导入模块」保持一致。
 */
class ImportActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = intent?.data
        if (uri == null) {
            finish()
            return
        }
        setContent {
            FusionNextTheme(darkTheme = Kernel.isNight(this)) {
                ImportDialog(uri)
            }
        }
    }
}

@Composable
private fun ImportDialog(uri: Uri) {
    val ctx = LocalContext.current
    val activity = ctx as? ComponentActivity
    val scope = rememberCoroutineScope()

    var loading by remember { mutableStateOf(true) }
    var preview by remember { mutableStateOf<ImportPreview?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }

    fun close() {
        preview?.let { ProjectImporter.cleanup(it) }
        preview = null
        activity?.finish()
    }

    LaunchedEffect(uri) {
        loading = true
        try {
            preview = withContext(Dispatchers.IO) {
                ProjectImporter.prepare(ctx.applicationContext, uri)
            }
        } catch (t: Throwable) {
            error = t.message?.takeIf { it.isNotBlank() } ?: "无法读取该文件"
        } finally {
            loading = false
        }
    }

    if (loading) {
        Dialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)
        ) {
            Surface(shape = MaterialTheme.shapes.large, tonalElevation = 6.dp) {
                Row(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(14.dp))
                    Text("正在读取压缩包…", fontSize = 15.sp)
                }
            }
        }
        return
    }

    val err = error
    if (err != null) {
        AlertDialog(
            onDismissRequest = { close() },
            title = { Text("导入失败") },
            text = { Text(err) },
            confirmButton = {
                TextButton(onClick = { close() }) { Text("确定") }
            }
        )
        return
    }

    val p = preview ?: return
    AlertDialog(
        onDismissRequest = { if (!importing) close() },
        title = { Text(p.title) },
        text = {
            Column {
                Text(
                    "识别为${p.kindLabel()}",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                for (line in p.lines) {
                    Text(
                        line,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(vertical = 3.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !importing,
                onClick = {
                    importing = true
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                ProjectImporter.commit(ctx.applicationContext, p)
                            }
                            Toast.makeText(
                                ctx.applicationContext,
                                "导入成功！",
                                Toast.LENGTH_SHORT
                            ).show()
                            importing = false
                            // commit 成功后临时目录已被清理
                            preview = null
                            if (p.kind == ImportKind.PROJECT) {
                                try {
                                    ctx.startActivity(
                                        Intent(ctx, NextMainActivity::class.java).apply {
                                            addFlags(
                                                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                                    Intent.FLAG_ACTIVITY_SINGLE_TOP
                                            )
                                        }
                                    )
                                } catch (_: Throwable) {
                                }
                            }
                            activity?.finish()
                        } catch (t: Throwable) {
                            importing = false
                            error = t.message?.takeIf { it.isNotBlank() } ?: "导入失败"
                        }
                    }
                }
            ) {
                if (importing) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text("导入")
                }
            }
        },
        dismissButton = {
            TextButton(enabled = !importing, onClick = { close() }) { Text("取消") }
        }
    )
}
