package com.android.aluaide.next

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.android.aluaide.R
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 关于页：应用信息、联系方式与技术栈，独立 Activity 从“我的 → 关于”进入。 */
class AboutActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setFusionPage { AboutScreen(onBack = { finish() }) }
    }
}

@Composable
private fun AboutScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val versionName = UpdateChecker.currentVersionName(ctx)

    FusionPage(title = "关于", onBack = onBack) { inner ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner),
            contentPadding = PaddingValues(
                start = 18.dp,
                end = 18.dp,
                top = 8.dp,
                bottom = 40.dp
            )
        ) {
            item {
                AboutCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Image(
                            painter = painterResource(R.mipmap.ic_launch),
                            contentDescription = "FusionApp+",
                            modifier = Modifier
                                .size(88.dp)
                                .clip(RoundedCornerShape(24.dp))
                        )
                        Spacer(Modifier.height(18.dp))
                        Text(
                            "FusionApp+",
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "学习、构建、启动，一切尽在你的 Android 设备上。",
                            fontSize = 16.sp,
                            lineHeight = 22.sp,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(18.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "v$versionName",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                " (release/official)",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 14.sp,
                                color = Color(0xFF43A047)
                            )
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(14.dp)) }

            item {
                AboutCard {
                    AboutCardTitle("链接")
                    AboutItem(
                        icon = Icons.Rounded.Groups,
                        title = "QQ 群",
                        subtitle = "FusionApp+交流群 · $QQ_GROUP_NUMBER",
                        onClick = { joinQqGroup(ctx) }
                    )
                    AboutItem(
                        icon = Icons.Rounded.Email,
                        title = "邮箱",
                        subtitle = CONTACT_EMAIL,
                        onClick = { sendEmail(ctx, CONTACT_EMAIL) }
                    )
                }
            }

            item { Spacer(Modifier.height(14.dp)) }

            item {
                AboutCard {
                    AboutCardTitle("技术栈")
                    AboutItem(
                        icon = Icons.Rounded.Palette,
                        title = "界面",
                        subtitle = "Kotlin · Jetpack Compose · Material 3"
                    )
                    AboutItem(
                        icon = Icons.Rounded.Code,
                        title = "运行时",
                        subtitle = "Lua（AndroLua / LuaJava）· Android WebView"
                    )
                    AboutItem(
                        icon = Icons.Rounded.Cloud,
                        title = "服务",
                        subtitle = "MCP Streamable HTTP · JSON-RPC 2.0"
                    )
                    AboutItem(
                        icon = Icons.Rounded.Build,
                        title = "构建",
                        subtitle = "Android Gradle Plugin · AndroidX"
                    )
                }
            }
        }
    }
}

@Composable
private fun AboutCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(content = content)
    }
}

@Composable
private fun AboutCardTitle(text: String) {
    Text(
        text,
        modifier = Modifier.padding(start = 20.dp, top = 18.dp, bottom = 6.dp),
        fontSize = 20.sp,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurface
    )
}

@Composable
private fun AboutItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) Modifier.clickable(onClick = onClick)
                else Modifier
            )
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(24.dp)
        )
        Spacer(Modifier.width(18.dp))
        Column(Modifier.fillMaxWidth()) {
            Text(
                title,
                fontSize = 17.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(2.dp))
            Text(
                subtitle,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private const val QQ_GROUP_NUMBER = "1136938846"
private const val QQ_GROUP_KEY = "S-d1EiBnEdtcGTBPPg7B9XhcGYhwzfBj"
private const val CONTACT_EMAIL = "vip8865@yeah.net"

/** 优先拉起手 Q 加群页，未安装 QQ 时回退浏览器，仍失败则复制群号。 */
private fun joinQqGroup(ctx: Context) {
    val webUrl = "https://qm.qq.com/cgi-bin/qm/qr?from=app&p=android&jump_from=webapi&k=$QQ_GROUP_KEY"
    val qqUri = Uri.parse(
        "mqqopensdkapi://bizAgent/qm/qr?url=" + Uri.encode(webUrl)
    )
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, qqUri))
        return
    } catch (_: Throwable) {
    }
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(webUrl)))
    } catch (_: Throwable) {
        copyText(ctx, QQ_GROUP_NUMBER, "无法打开加群页，已复制群号")
    }
}

/** 调起邮件客户端；没有可用客户端时复制邮箱地址。 */
private fun sendEmail(ctx: Context, email: String) {
    try {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$email"))
        intent.putExtra(Intent.EXTRA_SUBJECT, "FusionApp+ 反馈")
        ctx.startActivity(intent)
    } catch (_: Throwable) {
        copyText(ctx, email, "未找到邮件应用，已复制邮箱")
    }
}

private fun copyText(ctx: Context, text: String, tip: String) {
    try {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("FusionApp+", text))
        Toast.makeText(ctx, tip, Toast.LENGTH_SHORT).show()
    } catch (_: Throwable) {
        Toast.makeText(ctx, text, Toast.LENGTH_LONG).show()
    }
}
