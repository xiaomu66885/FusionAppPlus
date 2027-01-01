package com.android.aluaide.core

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.pm.PackageInfoCompat
import com.android.aluaide.next.FusionPalette
import com.android.aluaide.template.R
import com.google.android.material.R as MaterialR
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView

/**
 * 崩溃拦截页：运行在独立的 :crash 进程（FusionApplication 在该进程跳过 Lua 初始化），
 * 展示崩溃摘要与完整堆栈，支持复制、分享、重启应用与退出。
 */
class CrashActivity : AppCompatActivity() {

    private var report: String = ""
    private var tokens: FusionPalette.Tokens? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tokens = FusionPalette.resolve(this)?.currentTokens(this)
        report = intent.getStringExtra(CrashHandler.EXTRA_REPORT)
            ?: CrashHandler.readLastReport(this)
        if (report.isBlank()) report = "未找到崩溃日志"
        setContentView(buildContent())
    }

    // ------------------------------------------------------------------ UI

    private fun buildContent(): View {
        val t = tokens
        val surface = t?.surfaceContainerHigh
            ?: resolveColor(MaterialR.attr.colorSurface, 0xFFFFFFFF.toInt())
        val background = t?.surface
            ?: resolveColor(android.R.attr.colorBackground, surface)
        val onSurface = t?.onSurface
            ?: resolveColor(MaterialR.attr.colorOnSurface, 0xFF1C1B1F.toInt())
        val onSurfaceVariant = t?.onSurfaceVariant
            ?: resolveColor(MaterialR.attr.colorOnSurfaceVariant, 0xFF49454F.toInt())
        val primary = t?.primary
            ?: resolveColor(MaterialR.attr.colorPrimary, 0xFF6750A4.toInt())

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(background)
        }

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(12))
        }
        scroll.addView(
            content,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        root.addView(
            scroll,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        // 顶部：图标 + 标题
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val icon = ImageView(this).apply {
            setImageResource(R.drawable.icon)
            scaleType = ImageView.ScaleType.CENTER_CROP
        }
        header.addView(icon, LinearLayout.LayoutParams(dp(56), dp(56)))
        val headerText = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        headerText.addView(
            TextView(this).apply {
                text = "应用发生崩溃"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(onSurface)
            }
        )
        headerText.addView(
            TextView(this).apply {
                text = appLabel() + " · " + versionText()
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTextColor(onSurfaceVariant)
                setPadding(0, dp(2), 0, 0)
            }
        )
        header.addView(
            headerText,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(14)
            }
        )
        content.addView(
            header,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        )

        // 错误摘要卡片
        val summary = parseSummary(report)
        val summaryCard = MaterialCardView(this).apply {
            radius = dp(18).toFloat()
            cardElevation = dp(1).toFloat()
            setCardBackgroundColor(surface)
            strokeWidth = 0
        }
        val summaryColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(16))
        }
        val summaryHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        summaryHeader.addView(
            sectionLabel("错误摘要", primary),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        if (summary.time.isNotEmpty()) {
            summaryHeader.addView(
                TextView(this).apply {
                    text = summary.time
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    setTextColor(onSurfaceVariant)
                }
            )
        }
        summaryColumn.addView(summaryHeader)
        summaryColumn.addView(
            TextView(this).apply {
                text = summary.type
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(onSurface)
                setPadding(0, dp(8), 0, 0)
            }
        )
        if (summary.message.isNotEmpty()) {
            summaryColumn.addView(
                TextView(this).apply {
                    text = summary.message
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                    setTextColor(onSurfaceVariant)
                    setLineSpacing(0f, 1.15f)
                    setPadding(0, dp(4), 0, 0)
                }
            )
        }
        summaryCard.addView(summaryColumn)
        content.addView(
            summaryCard,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(18)
            }
        )

        // 完整日志卡片
        val stackCard = MaterialCardView(this).apply {
            radius = dp(18).toFloat()
            cardElevation = dp(1).toFloat()
            setCardBackgroundColor(surface)
            strokeWidth = 0
        }
        val stackColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(16))
        }
        stackColumn.addView(sectionLabel("完整日志", primary))
        stackColumn.addView(
            TextView(this).apply {
                text = report
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                typeface = Typeface.MONOSPACE
                setTextColor(onSurfaceVariant)
                setLineSpacing(0f, 1.15f)
                setTextIsSelectable(true)
                setPadding(0, dp(8), 0, 0)
            }
        )
        stackCard.addView(stackColumn)
        content.addView(
            stackCard,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(12)
            }
        )

        // 底部固定操作区
        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(16))
            setBackgroundColor(background)
        }
        val actionRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actionRow.addView(
            outlinedButton("复制日志") { copyReport() },
            LinearLayout.LayoutParams(0, dp(48), 1f)
        )
        actionRow.addView(
            outlinedButton("分享日志") { shareReport() },
            LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginStart = dp(12) }
        )
        bottom.addView(
            actionRow,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        )
        bottom.addView(
            MaterialButton(this).apply {
                text = "重启应用"
                cornerRadius = dp(14)
                tokens?.let { tk ->
                    backgroundTintList = ColorStateList.valueOf(tk.primary)
                    setTextColor(tk.onPrimary)
                }
                setOnClickListener { restartApp() }
            },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)).apply {
                topMargin = dp(12)
            }
        )
        bottom.addView(
            outlinedButton("退出") { finishAndRemoveTask() },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)).apply {
                topMargin = dp(10)
            }
        )
        root.addView(
            bottom,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        )
        return root
    }

    private fun sectionLabel(text: String, color: Int): TextView {
        return TextView(this).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(color)
        }
    }

    private fun outlinedButton(text: String, onClick: () -> Unit): MaterialButton {
        return MaterialButton(this, null, MaterialR.attr.materialButtonOutlinedStyle).apply {
            this.text = text
            cornerRadius = dp(14)
            tokens?.let { tk ->
                setTextColor(tk.primary)
                strokeColor = ColorStateList.valueOf(tk.outline)
            }
            setOnClickListener { onClick() }
        }
    }

    // ------------------------------------------------------------------ actions

    private fun copyReport() {
        try {
            val manager = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            manager.setPrimaryClip(ClipData.newPlainText("崩溃日志", report))
            Toast.makeText(this, "崩溃日志已复制到剪贴板", Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            Toast.makeText(this, "复制失败: $t", Toast.LENGTH_SHORT).show()
        }
    }

    private fun shareReport() {
        try {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "崩溃日志 - " + appLabel())
                putExtra(Intent.EXTRA_TEXT, report)
            }
            startActivity(Intent.createChooser(send, "分享崩溃日志"))
        } catch (t: Throwable) {
            Toast.makeText(this, "分享失败: $t", Toast.LENGTH_SHORT).show()
        }
    }

    private fun restartApp() {
        try {
            val launch = packageManager.getLaunchIntentForPackage(packageName)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                startActivity(launch)
            } else {
                Toast.makeText(this, "无法找到启动入口", Toast.LENGTH_SHORT).show()
                return
            }
        } catch (t: Throwable) {
            Toast.makeText(this, "重启失败: $t", Toast.LENGTH_SHORT).show()
            return
        }
        finishAndRemoveTask()
    }

    // ------------------------------------------------------------------ helpers

    private data class Summary(val time: String, val type: String, val message: String)

    private fun parseSummary(text: String): Summary {
        var time = ""
        var type = "未知异常"
        var message = ""
        text.lineSequence().forEach { line ->
            when {
                line.startsWith("崩溃时间: ") -> time = line.removePrefix("崩溃时间: ")
                line.startsWith("异常类型: ") -> type = line.removePrefix("异常类型: ")
                line.startsWith("异常信息: ") -> message = line.removePrefix("异常信息: ")
            }
        }
        if (message == "(无)") message = ""
        return Summary(time, type, message)
    }

    private fun appLabel(): String {
        return try {
            applicationInfo.loadLabel(packageManager).toString()
        } catch (_: Throwable) {
            "FusionApp"
        }
    }

    private fun versionText(): String {
        return try {
            val info = packageManager.getPackageInfo(packageName, 0)
            val name = info.versionName ?: "?"
            name + " (" + PackageInfoCompat.getLongVersionCode(info) + ")"
        } catch (_: Throwable) {
            ""
        }
    }

    private fun resolveColor(attr: Int, fallback: Int): Int {
        val tv = TypedValue()
        return if (theme.resolveAttribute(attr, tv, true)) {
            if (tv.resourceId != 0) ContextCompat.getColor(this, tv.resourceId) else tv.data
        } else {
            fallback
        }
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density + 0.5f).toInt()
    }
}
