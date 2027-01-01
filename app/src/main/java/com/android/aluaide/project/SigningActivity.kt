package com.android.aluaide.project

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.aluaide.next.FusionPage
import com.android.aluaide.next.setFusionPage
import java.io.File

/** 项目签名配置页（Compose 重写版）：仍读写 .signing/signing.json 与 key.jks。 */
class SigningActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dir = intent.getStringExtra("project_dir")
        if (dir.isNullOrEmpty()) {
            Toast.makeText(this, "缺少项目目录", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        val projectDir = File(dir)
        setFusionPage {
            SigningScreen(
                projectDir = projectDir,
                onBack = { finish() },
                onDone = { finish() }
            )
        }
    }
}

private fun loadSigningData(projectDir: File): ProjectSigningConfig.Data {
    return try {
        ProjectSigningConfig.load(projectDir)
    } catch (_: Throwable) {
        ProjectSigningConfig.Data()
    }
}

@Composable
private fun SigningScreen(
    projectDir: File,
    onBack: () -> Unit,
    onDone: () -> Unit
) {
    val ctx = LocalContext.current
    val initial = remember { loadSigningData(projectDir) }
    var data by remember { mutableStateOf(initial) }
    var jksMode by remember { mutableStateOf(initial.isJks()) }
    var scheme by remember { mutableStateOf(initial.schemeEnum()) }
    var storePassword by remember { mutableStateOf(initial.storePassword ?: "") }
    var alias by remember { mutableStateOf(initial.keyAlias ?: "") }
    var keyPassword by remember { mutableStateOf(initial.keyPassword ?: "") }
    var pendingKeystore by remember { mutableStateOf<ByteArray?>(null) }
    var pendingName by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var showSchemeDialog by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                if (bytes == null || bytes.isEmpty()) {
                    throw IllegalArgumentException("文件为空")
                }
                pendingKeystore = bytes
                pendingName = queryDisplayName(ctx, uri)
                error = null
            } catch (e: Throwable) {
                error = "读取密钥库失败: ${e.message ?: e}"
            }
        }
    }

    fun save() {
        error = null
        val updated = ProjectSigningConfig.Data()
        updated.scheme = scheme.id
        updated.storePassword = storePassword
        updated.keyAlias = alias.trim()
        updated.keyPassword = keyPassword
        try {
            if (!jksMode) {
                updated.mode = ProjectSigningConfig.MODE_DEFAULT
                updated.originalName = data.originalName ?: ""
                ProjectSigningConfig.save(projectDir, updated)
                Toast.makeText(
                    ctx,
                    "已保存：默认签名 · ${scheme.label}",
                    Toast.LENGTH_SHORT
                ).show()
                onDone()
                return
            }
            var bytes = pendingKeystore
            if (bytes == null) {
                val keyFile = ProjectSigningConfig.keyFileFor(projectDir)
                if (!keyFile.isFile) {
                    throw IllegalArgumentException("请先选择密钥库文件（.jks/.keystore/.p12）")
                }
                bytes = keyFile.readBytes()
            }
            if (updated.keyAlias.isEmpty()) {
                throw IllegalArgumentException("请填写密钥别名（alias）")
            }
            ProjectSigningKeyLoader.load(
                bytes,
                updated.storePassword,
                updated.keyAlias,
                updated.keyPassword
            )
            updated.mode = ProjectSigningConfig.MODE_JKS
            if (pendingKeystore != null) {
                ProjectSigningConfig.saveKeystore(projectDir, bytes, pendingName)
                updated.originalName = pendingName ?: ""
            } else {
                updated.originalName = data.originalName ?: ""
            }
            ProjectSigningConfig.save(projectDir, updated)
            data = updated
            Toast.makeText(
                ctx,
                "已保存：项目 JKS · ${updated.keyAlias} · ${scheme.label}",
                Toast.LENGTH_SHORT
            ).show()
            onDone()
        } catch (e: Throwable) {
            error = "保存失败: ${e.message ?: e.toString()}"
        }
    }

    val fileText = when {
        pendingName != null -> "已选择: $pendingName"
        ProjectSigningConfig.keyFileFor(projectDir).isFile -> {
            val name = data.originalName?.takeIf { it.isNotEmpty() } ?: "key.jks"
            "当前密钥库: $name（点击更换）"
        }
        else -> "尚未选择密钥库文件（点击选择）"
    }

    FusionPage(
        title = "签名配置",
        subtitle = projectDir.name,
        onBack = onBack,
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.background) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 16.dp)
                ) {
                    Button(
                        onClick = { save() },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().height(56.dp)
                    ) {
                        Text(
                            "保存并校验签名配置",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    ) { inner ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(inner)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            SectionLabel("签名方式")
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(18.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        Row(
                            Modifier.clickable { jksMode = false },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = !jksMode,
                                onClick = { jksMode = false }
                            )
                            Text(
                                "默认签名",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Row(
                            Modifier.clickable { jksMode = true },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = jksMode,
                                onClick = { jksMode = true }
                            )
                            Text(
                                "项目 JKS",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "默认签名使用 IDE 内置调试证书；项目 JKS 使用保存在项目 .signing/ 目录里的密钥库。",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                }
            }

            SectionLabel("签名方案")
            Card(
                onClick = { showSchemeDialog = true },
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "V1 / V2 / V3 签名",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            scheme.label,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Icon(
                        Icons.Rounded.KeyboardArrowRight,
                        null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (jksMode) {
                Spacer(Modifier.height(4.dp))
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(18.dp)) {
                        Text(
                            "密钥库文件（.jks / .keystore / .p12）",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(10.dp))
                        Surface(
                            onClick = { picker.launch(arrayOf("*/*")) },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                        ) {
                            Box(
                                Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Text(
                                    fileText,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        PasswordField(
                            value = storePassword,
                            onValueChange = { storePassword = it },
                            placeholder = "密钥库密码（storePassword）"
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = alias,
                            onValueChange = { alias = it },
                            placeholder = { Text("密钥别名（alias）") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(10.dp))
                        PasswordField(
                            value = keyPassword,
                            onValueChange = { keyPassword = it },
                            placeholder = "密钥密码（keyPassword，可同库密码）"
                        )
                    }
                }
            }

            error?.let { message ->
                Text(
                    message,
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 10.dp)
                )
            }

            Text(
                "密钥库与密码只保存在项目 .signing/ 目录中，不会被复制进打包的 APK。\n" +
                    "签名方案：V1 兼容 Android 6 及以下；V2 / V3 用于 Android 7+ / 9+ 的安装校验。",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 18.dp)
            )
        }
    }

    if (showSchemeDialog) {
        val schemes = ProjectSigningConfig.Scheme.values()
        AlertDialog(
            onDismissRequest = { showSchemeDialog = false },
            title = { Text("签名方案") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    for (s in schemes) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    scheme = s
                                    showSchemeDialog = false
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = scheme == s, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                s.label,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSchemeDialog = false }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 2.dp, top = 14.dp, bottom = 4.dp)
    )
}

@Composable
private fun PasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String
) {
    var visible by remember { mutableStateOf(true) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(placeholder) },
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        visualTransformation = if (visible) VisualTransformation.None
        else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    if (visible) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                    if (visible) "隐藏密码" else "显示密码"
                )
            }
        },
        modifier = Modifier.fillMaxWidth()
    )
}

private fun queryDisplayName(ctx: Context, uri: Uri): String {
    try {
        ctx.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val name = cursor.getString(0)
                if (!name.isNullOrEmpty()) return name
            }
        }
    } catch (_: Throwable) {
        // fall through
    }
    val last = uri.lastPathSegment
    return if (last.isNullOrEmpty()) "key.jks" else last
}
