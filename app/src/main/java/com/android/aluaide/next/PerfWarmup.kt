package com.android.aluaide.next

import android.os.Process
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Api
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Settings

/**
 * 后台预热首页与工具页用到的矢量图标。
 *
 * Material Icons Extended 的每个图标都是首次访问时才构建 ImageVector，
 * 放在主线程首帧 / 切换 Tab 时容易造成一次性卡顿，这里在子线程提前构建好。
 */
object PerfWarmup {
    @JvmStatic
    fun start() {
        val t = Thread({
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            } catch (_: Throwable) {
            }
            try {
                listOf(
                    Icons.Rounded.Add,
                    Icons.Rounded.Api,
                    Icons.Rounded.BugReport,
                    Icons.Rounded.Build,
                    Icons.Rounded.DarkMode,
                    Icons.Rounded.Delete,
                    Icons.Rounded.Download,
                    Icons.Rounded.Edit,
                    Icons.Rounded.Extension,
                    Icons.Rounded.Folder,
                    Icons.Rounded.FolderOpen,
                    Icons.Rounded.Info,
                    Icons.Rounded.KeyboardArrowRight,
                    Icons.Rounded.MenuBook,
                    Icons.Rounded.MoreVert,
                    Icons.Rounded.Person,
                    Icons.Rounded.Settings
                )
            } catch (_: Throwable) {
            }
        }, "icon-warmup")
        t.isDaemon = true
        t.start()
    }
}
