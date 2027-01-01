package com.android.aluaide.next.icons

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.aluaide.next.FusionPage
import com.android.aluaide.next.setFusionPage
import com.icon.designer.IconEntry
import com.icon.designer.IconExporter

/**
 * 图标仓库（由原 IconLibraryActivity + IconBrowserPanel + IconActionSheet Java 源码重写）。
 *
 * 选择模式：点击图标即落盘 SVG 到 material-icons 目录，并以 icon_file_key 回传绝对路径；
 * 浏览模式：点击图标弹出底部操作面板，可「编辑图标」「保存到相册（PNG）」「导出 SVG」。
 */
class IconLibraryActivity : ComponentActivity() {

    private var choiceMode = false
    private var returned = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        choiceMode = intent?.getBooleanExtra(EXTRA_CHOICE_MODE, false) ?: false
        setFusionPage {
            LibraryScreen(
                choiceMode = choiceMode,
                onBack = {
                    setResult(RESULT_CANCELED)
                    finish()
                },
                onPick = { icon -> pickForResult(icon) },
                onEdit = { icon -> openDesigner(icon) },
                onSavePng = { icon -> savePng(icon) },
                onSaveSvg = { icon -> saveSvg(icon) }
            )
        }
    }

    private fun pickForResult(icon: IconEntry) {
        if (returned || isFinishing) return
        val file = IconExporter.cacheSvg(this, icon)
        if (file == null) {
            toast("无法写入 material-icons 目录，未回传")
            return
        }
        returned = true
        val data = Intent()
        data.putExtra(EXTRA_ICON_FILE, file.absolutePath)
        setResult(RESULT_OK, data)
        toast("已选择：${icon.name}")
        finish()
    }

    private fun openDesigner(icon: IconEntry) {
        val intent = Intent(this, IconDesignerActivity::class.java)
        intent.putExtra(IconDesignerActivity.EXTRA_ICON_SVG, icon.toSvgXml())
        intent.putExtra(IconDesignerActivity.EXTRA_ICON_NAME, icon.name)
        intent.putExtra(IconDesignerActivity.EXTRA_ICON_CATEGORY, icon.category)
        startActivityForResult(intent, REQ_EDIT)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_EDIT && resultCode == RESULT_OK) {
            val path = data?.data?.path
            toast(if (path != null) "已保存图标：${path.substringAfterLast('/')}" else "已保存图标")
        }
    }

    private fun savePng(icon: IconEntry) {
        toast("正在保存 PNG…")
        Thread(Runnable {
            val msg = IconExporter.savePngToGallery(applicationContext, icon)
            runOnUiThread {
                toast(msg ?: "保存失败（可能需要存储权限）")
            }
        }, "icon-save-png").start()
    }

    private fun saveSvg(icon: IconEntry) {
        val file = IconExporter.exportSvg(this, icon)
        toast(if (file != null) "已保存：${file.absolutePath}" else "保存失败")
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
    }

    companion object {
        const val EXTRA_CHOICE_MODE = "choice_mode_enabled"
        const val EXTRA_ICON_FILE = "icon_file_key"
        private const val REQ_EDIT = 1101
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryScreen(
    choiceMode: Boolean,
    onBack: () -> Unit,
    onPick: (IconEntry) -> Unit,
    onEdit: (IconEntry) -> Unit,
    onSavePng: (IconEntry) -> Unit,
    onSaveSvg: (IconEntry) -> Unit
) {
    var actionIcon by remember { mutableStateOf<IconEntry?>(null) }

    FusionPage(
        title = "图标仓库",
        subtitle = if (choiceMode) "点击图标即选中" else "本地与在线图标",
        onBack = onBack
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            IconBrowserContent(
                onPick = { icon ->
                    if (choiceMode) onPick(icon) else actionIcon = icon
                }
            )
        }
    }

    actionIcon?.let { icon ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { actionIcon = null },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 18.dp)
            ) {
                Column(
                    Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.size(92.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            IconGlyph(
                                entry = icon,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(48.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        icon.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        icon.category,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(18.dp))
                }

                ActionRow(Icons.Rounded.Edit, "编辑图标", true) {
                    actionIcon = null
                    onEdit(icon)
                }
                Spacer(Modifier.height(8.dp))
                ActionRow(Icons.Rounded.Image, "保存到相册（PNG）", false) {
                    actionIcon = null
                    onSavePng(icon)
                }
                Spacer(Modifier.height(8.dp))
                ActionRow(Icons.Rounded.Download, "导出 SVG 文件", false) {
                    actionIcon = null
                    onSaveSvg(icon)
                }
                Spacer(Modifier.height(10.dp))
                TextButton(
                    onClick = { actionIcon = null },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("取消")
                }
            }
        }
    }
}

@Composable
private fun ActionRow(
    icon: ImageVector,
    label: String,
    highlight: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (highlight) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                icon,
                null,
                tint = if (highlight) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(12.dp))
            Text(
                label,
                fontSize = 14.sp,
                fontWeight = if (highlight) FontWeight.SemiBold else FontWeight.Normal,
                color = if (highlight) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
