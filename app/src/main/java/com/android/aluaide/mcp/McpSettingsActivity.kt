package com.android.aluaide.mcp

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.aluaide.next.FusionPage
import com.android.aluaide.next.setFusionPage
import kotlinx.coroutines.delay

/** MCP 本地服务设置页（Compose 重写版）。 */
class McpSettingsActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setFusionPage { McpSettingsScreen(onBack = { finish() }) }
    }
}

@Composable
private fun McpSettingsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    var portText by remember { mutableStateOf(McpPrefs.getPort(ctx).toString()) }

    val notifPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    fun ensureNotificationPermission() {
        try {
            if (Build.VERSION.SDK_INT >= 33 &&
                ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } catch (_: Throwable) {
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(600)
            tick++
        }
    }

    val enabled = remember(tick) { McpPrefs.isEnabled(ctx) }
    val autoStart = remember(tick) { McpPrefs.isAutoStartEnabled(ctx) }
    val allowLan = remember(tick) { McpPrefs.isAllowLan(ctx) }
    val requireAuth = remember(tick) { McpPrefs.isAuthRequired(ctx) }
    val token = remember(tick) { McpPrefs.getToken(ctx) }
    val localUrl = remember(tick) { McpPrefs.localBaseUrl(ctx) }
    val lanUrl = remember(tick) { McpPrefs.lanBaseUrl(ctx) }
    val running = remember(tick) { McpServerService.isRunning() }
    val starting = remember(tick) { McpServerService.isStarting() }
    val lastError = remember(tick) { McpServerService.getLastError() }

    val statusText = when {
        running -> "运行中 · 端口 ${McpPrefs.getPort(ctx)}" +
            if (allowLan) " · 局域网可访问" else " · 仅本机"
        starting -> "正在启动…"
        enabled -> if (lastError.isNullOrEmpty()) "已启用，服务未运行" else "启动失败：$lastError"
        else -> "未启用"
    }

    fun copyText(label: String, text: String) {
        try {
            val manager = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            if (manager == null) {
                Toast.makeText(ctx, "复制失败", Toast.LENGTH_SHORT).show()
                return
            }
            manager.setPrimaryClip(ClipData.newPlainText(label, text))
            Toast.makeText(ctx, "已复制$label", Toast.LENGTH_SHORT).show()
        } catch (e: Throwable) {
            Toast.makeText(ctx, "复制失败: $e", Toast.LENGTH_SHORT).show()
        }
    }

    fun savePort(): Boolean {
        val port = portText.trim().toIntOrNull()
        if (port == null || !McpPrefs.isValidPort(port)) {
            Toast.makeText(ctx, "端口范围应为 1024 - 65535", Toast.LENGTH_SHORT).show()
            return false
        }
        McpPrefs.setPort(ctx, port)
        return true
    }

    fun restartIfNeeded() {
        if (McpPrefs.isEnabled(ctx)) {
            ensureNotificationPermission()
            McpServerService.start(ctx)
        }
    }

    FusionPage(title = "MCP 服务", subtitle = statusText, onBack = onBack) { inner ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(inner)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    ToggleRow(
                        title = "启用 MCP 服务",
                        desc = "在本地开启 Streamable HTTP MCP 端点",
                        checked = enabled,
                        onChange = { on ->
                            if (on) {
                                if (!savePort()) return@ToggleRow
                                McpPrefs.setEnabled(ctx, true)
                                ensureNotificationPermission()
                                McpServerService.start(ctx)
                                Toast.makeText(ctx, "正在启动 MCP 服务", Toast.LENGTH_SHORT).show()
                            } else {
                                McpPrefs.setEnabled(ctx, false)
                                McpServerService.stop(ctx)
                                Toast.makeText(ctx, "MCP 服务已停止", Toast.LENGTH_SHORT).show()
                            }
                            tick++
                        }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ToggleRow(
                        title = "启动应用时自动启动",
                        desc = "应用启动后自动拉起后台服务",
                        checked = autoStart,
                        onChange = { on ->
                            McpPrefs.setAutoStartEnabled(ctx, on)
                            if (on && !McpServerService.isRunning() && !McpServerService.isStarting()) {
                                ensureNotificationPermission()
                                McpAutoStart.startNow(ctx)
                            }
                            tick++
                        }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ToggleRow(
                        title = "允许局域网访问",
                        desc = "关闭时仅监听 127.0.0.1，开启后监听 0.0.0.0",
                        checked = allowLan,
                        onChange = { on ->
                            McpPrefs.setAllowLan(ctx, on)
                            restartIfNeeded()
                            tick++
                        }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ToggleRow(
                        title = "要求 Token 认证",
                        desc = "请求需携带 Authorization: Bearer <token> 或 ?token=",
                        checked = requireAuth,
                        onChange = { on ->
                            McpPrefs.setAuthRequired(ctx, on)
                            restartIfNeeded()
                            tick++
                        }
                    )
                }
            }

            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp)) {
                    FieldLabel("监听端口（1024 - 65535）")
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = portText,
                        onValueChange = { v -> portText = v.filter { it.isDigit() }.take(5) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text("8765") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            }

            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FieldLabel("连接地址（点击右侧按钮复制）")

                    EndpointRow(
                        label = "本机地址",
                        value = localUrl,
                        onCopy = { copyText("本机地址", localUrl) }
                    )
                    EndpointRow(
                        label = "局域网地址",
                        value = when {
                            !allowLan -> "未开启（打开“允许局域网访问”后显示）"
                            lanUrl == null -> "未获取到局域网 IP，请先连接 Wi-Fi"
                            else -> lanUrl
                        },
                        onCopy = { if (lanUrl != null) copyText("局域网地址", lanUrl) },
                        enabled = lanUrl != null
                    )
                    EndpointRow(
                        label = "访问 Token",
                        value = token,
                        onCopy = { copyText("Token", token) }
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            McpPrefs.regenerateToken(ctx)
                            if (McpPrefs.isEnabled(ctx)) restartIfNeeded()
                            tick++
                            Toast.makeText(ctx, "Token 已重新生成", Toast.LENGTH_SHORT).show()
                        }) { Text("重新生成 Token") }
                    }
                }
            }

            Button(
                onClick = {
                    if (!savePort()) return@Button
                    if (McpPrefs.isEnabled(ctx)) {
                        ensureNotificationPermission()
                        McpServerService.start(ctx)
                        Toast.makeText(ctx, "已保存，正在重启 MCP 服务", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(ctx, "已保存", Toast.LENGTH_SHORT).show()
                    }
                    tick++
                },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                Text("保存并应用", fontSize = 16.sp, fontWeight = FontWeight.Medium)
            }

            Text(
                "MCP 端点（Streamable HTTP）：\n" +
                    "• 本机: http://127.0.0.1:<端口>/mcp\n" +
                    "• 局域网: http://<手机局域网 IP>:<端口>/mcp\n" +
                    "• 协议: JSON-RPC 2.0（initialize / tools/list / tools/call）\n" +
                    "• 健康检查: GET /health\n\n" +
                    "客户端配置示例（无认证）：\n" +
                    "{\n" +
                    "  \"mcpServers\": {\n" +
                    "    \"fusionapp\": {\n" +
                    "      \"url\": \"http://127.0.0.1:<端口>/mcp\"\n" +
                    "    }\n" +
                    "  }\n" +
                    "}\n" +
                    "开启 Token 认证后，可在地址后追加 ?token=<token>，或加请求头 " +
                    "Authorization: Bearer <token>。",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun EndpointRow(
    label: String,
    value: String,
    onCopy: () -> Unit,
    enabled: Boolean = true
) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            SelectionContainer(Modifier.weight(1f)) {
                Text(
                    text = value,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = onCopy, enabled = enabled) {
                Text("复制")
            }
        }
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium
    )
}

@Composable
private fun ToggleRow(
    title: String,
    desc: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 15.sp
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = desc,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
