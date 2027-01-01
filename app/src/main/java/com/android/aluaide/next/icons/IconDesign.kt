package com.android.aluaide.next.icons

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import com.icon.designer.IconEntry

/**
 * 图标设计器状态（由原 DesignState.java 转换而来，字段改为 Compose 可观察状态）。
 * 蒙版 = 图标背景；图标居中叠在蒙版上。
 */
class IconDesignState {
    var maskBgColor by mutableIntStateOf(Color.rgb(63, 81, 181))
    var maskBgColorEnd by mutableIntStateOf(Color.rgb(0, 150, 136))
    var maskGradient by mutableStateOf(false)
    var maskGradientType by mutableIntStateOf(0)
    var maskGradientAngle by mutableIntStateOf(0)
    var maskAlpha by mutableIntStateOf(255)
    var maskCorner by mutableFloatStateOf(0.22f)
    var maskEnabled by mutableStateOf(true)
    var maskInset by mutableFloatStateOf(0f)

    var icon by mutableStateOf<IconEntry?>(null)
    var iconColor by mutableIntStateOf(Color.WHITE)
    var iconColorEnd by mutableIntStateOf(Color.WHITE)
    var iconGradient by mutableStateOf(false)
    var iconGradientType by mutableIntStateOf(0)
    var iconGradientAngle by mutableIntStateOf(90)
    var iconAlpha by mutableIntStateOf(255)
    var iconScale by mutableFloatStateOf(0.50f)
    var iconRotation by mutableFloatStateOf(0f)
    var iconOffsetX by mutableFloatStateOf(0f)
    var iconOffsetY by mutableFloatStateOf(0f)
    var shadowEnabled by mutableStateOf(false)
    var shadowColor by mutableIntStateOf(0x55000000)
    var shadowRadius by mutableFloatStateOf(18f)
    var shadowDx by mutableFloatStateOf(0f)
    var shadowDy by mutableFloatStateOf(8f)

    /** 从 Intent.data 载入的外部图片（作为内容层） */
    var inputBitmap by mutableStateOf<Bitmap?>(null)

    /** 读取全部渲染相关状态，用于驱动 Compose 重组与预览重绘 */
    val revision: Int
        get() = listOf(
            maskBgColor, maskBgColorEnd, maskGradient, maskGradientType, maskGradientAngle,
            maskAlpha, maskCorner, maskEnabled, maskInset,
            icon, iconColor, iconColorEnd, iconGradient, iconGradientType, iconGradientAngle,
            iconAlpha, iconScale, iconRotation, iconOffsetX, iconOffsetY,
            shadowEnabled, shadowColor, shadowRadius, shadowDx, shadowDy, inputBitmap
        ).hashCode()

    /** 恢复全部参数为默认值（保留当前图标与外部图片） */
    fun reset() {
        maskBgColor = Color.rgb(63, 81, 181)
        maskBgColorEnd = Color.rgb(0, 150, 136)
        maskGradient = false
        maskGradientType = 0
        maskGradientAngle = 0
        maskAlpha = 255
        maskCorner = 0.22f
        maskEnabled = true
        maskInset = 0f
        iconColor = Color.WHITE
        iconColorEnd = Color.WHITE
        iconGradient = false
        iconGradientType = 0
        iconGradientAngle = 90
        iconAlpha = 255
        iconScale = 0.50f
        iconRotation = 0f
        iconOffsetX = 0f
        iconOffsetY = 0f
        shadowEnabled = false
        shadowColor = 0x55000000
        shadowRadius = 18f
        shadowDx = 0f
        shadowDy = 8f
    }

    companion object {
        const val ICON_SCALE_MIN = 0.20f
        const val ICON_SCALE_MAX = 0.80f

        fun clampScale(v: Float): Float = v.coerceIn(ICON_SCALE_MIN, ICON_SCALE_MAX)
    }
}

/** 把设计渲染到画布/位图（由原 DesignCanvas.java 转换而来）。 */
object IconDesignRenderer {
    private const val CONTENT_RATIO = 1.0f

    fun renderInto(canvas: Canvas, canvasSquare: RectF, s: IconDesignState) {
        val side = minOf(canvasSquare.width(), canvasSquare.height())
        val contentSide = side * CONTENT_RATIO
        val cx = canvasSquare.centerX()
        val cy = canvasSquare.centerY()
        val area = RectF(
            cx - contentSide / 2f, cy - contentSide / 2f,
            cx + contentSide / 2f, cy + contentSide / 2f
        )

        // ---- 蒙版 ----
        if (s.maskEnabled) {
            val inset = area.width() * s.maskInset
            val mask = RectF(area.left + inset, area.top + inset, area.right - inset, area.bottom - inset)
            val radius = minOf(mask.width(), mask.height()) / 2f * s.maskCorner
            val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            maskPaint.alpha = s.maskAlpha
            val sh = makeShader(s.maskBgColor, s.maskBgColorEnd, s.maskGradientType, s.maskGradientAngle, mask)
            if (s.maskGradient && sh != null) maskPaint.shader = sh else maskPaint.color = s.maskBgColor
            canvas.drawRoundRect(mask, radius, radius, maskPaint)
        }

        // ---- 内容层：外部图片 与 矢量图标 二选一 ----
        val bmp = s.inputBitmap
        if (bmp != null) {
            val avail = minOf(area.width(), area.height()) * 0.86f
            val bw = bmp.width.toFloat()
            val bh = bmp.height.toFloat()
            val scale = minOf(avail / bw, avail / bh)
            val dw = bw * scale
            val dh = bh * scale
            val dst = RectF(
                area.centerX() - dw / 2f, area.centerY() - dh / 2f,
                area.centerX() + dw / 2f, area.centerY() + dh / 2f
            )
            canvas.drawBitmap(bmp, null, dst, Paint(Paint.ANTI_ALIAS_FLAG))
        } else {
            val icon = s.icon
            val paths: List<Path>? = icon?.paths
            if (icon != null && !paths.isNullOrEmpty()) {
                val ratio = s.iconScale.coerceIn(0.20f, 0.80f)
                val minSide = minOf(area.width(), area.height())
                val iconSize = minSide * ratio
                val vbW = icon.viewWidth()
                val vbH = icon.viewHeight()
                val scale = minOf(iconSize / vbW, iconSize / vbH)

                val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG)
                iconPaint.alpha = s.iconAlpha
                val sh = makeShader(s.iconColor, s.iconColorEnd, s.iconGradientType, s.iconGradientAngle, RectF(0f, 0f, vbW, vbH))
                if (s.iconGradient && sh != null) iconPaint.shader = sh else iconPaint.color = s.iconColor

                val doShadow = s.shadowEnabled && s.shadowRadius > 0f
                var shadowPaint: Paint? = null
                if (doShadow) {
                    val sp = Paint(Paint.ANTI_ALIAS_FLAG)
                    sp.color = s.iconColor
                    sp.alpha = s.iconAlpha
                    val base = side / 512f
                    val inv = 1f / scale
                    sp.setShadowLayer(s.shadowRadius * base * inv, s.shadowDx * base * inv, s.shadowDy * base * inv, s.shadowColor)
                    shadowPaint = sp
                }

                canvas.save()
                val offX = s.iconOffsetX * area.width() / 2f
                val offY = s.iconOffsetY * area.height() / 2f
                canvas.translate(area.centerX() + offX, area.centerY() + offY)
                canvas.rotate(s.iconRotation)
                canvas.scale(scale, scale)
                canvas.translate(-vbW / 2f, -vbH / 2f)
                if (shadowPaint != null) {
                    for (p in paths) canvas.drawPath(p, shadowPaint)
                }
                for (p in paths) canvas.drawPath(p, iconPaint)
                canvas.restore()
            }
        }
    }

    private fun makeShader(c0: Int, c1: Int, type: Int, angle: Int, r: RectF): Shader? {
        if (type == 1) {
            val cx = r.centerX()
            val cy = r.centerY()
            val radius = maxOf(r.width(), r.height()) / 2f
            if (radius <= 0f) return null
            return RadialGradient(cx, cy, radius, c0, c1, Shader.TileMode.CLAMP)
        }
        val pts = gradientEndpoints(r, angle)
        return LinearGradient(pts[0], pts[1], pts[2], pts[3], c0, c1, Shader.TileMode.CLAMP)
    }

    private fun gradientEndpoints(r: RectF, angleDeg: Int): FloatArray {
        val a = Math.toRadians((angleDeg % 180).toDouble())
        val cx = r.centerX()
        val cy = r.centerY()
        val dx = (Math.cos(a) * r.width() / 2f).toFloat()
        val dy = (Math.sin(a) * r.height() / 2f).toFloat()
        return floatArrayOf(cx - dx, cy - dy, cx + dx, cy + dy)
    }

    fun renderToBitmap(s: IconDesignState, size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR)
        renderInto(c, RectF(0f, 0f, size.toFloat(), size.toFloat()), s)
        return bmp
    }
}

/** 设计预览画布 View，保留原 DesignCanvas 的棋盘格底与阴影绘制行为。 */
class IconDesignView @JvmOverloads constructor(
    context: Context,
    private val state: IconDesignState = IconDesignState(),
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val checkPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun setCheckerColor(color: Int) {
        checkPaint.color = color
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return

        // 棋盘格
        val cell = 20
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                if (((x / cell) + (y / cell)) % 2 == 0) {
                    canvas.drawRect(
                        x.toFloat(), y.toFloat(),
                        minOf(x + cell, w).toFloat(), minOf(y + cell, h).toFloat(), checkPaint
                    )
                }
                x += cell
            }
            y += cell
        }

        if (state.shadowEnabled && state.shadowRadius > 0f && state.inputBitmap == null) {
            setLayerType(LAYER_TYPE_SOFTWARE, null)
        } else if (layerType != LAYER_TYPE_HARDWARE) {
            setLayerType(LAYER_TYPE_SOFTWARE, null)
        }

        val size = minOf(w, h).toFloat()
        val bounds = RectF(
            w / 2f - size / 2f, h / 2f - size / 2f,
            w / 2f + size / 2f, h / 2f + size / 2f
        )
        IconDesignRenderer.renderInto(canvas, bounds, state)
    }
}

/** 在 Compose 中绘制一个图标条目（用于网格、预览等）。 */
@Composable
fun IconGlyph(
    entry: IconEntry?,
    tint: ComposeColor,
    modifier: Modifier = Modifier,
    insetFraction: Float = 0.10f
) {
    Canvas(modifier = modifier) {
        if (entry == null) return@Canvas
        val paths = entry.paths
        if (paths.isEmpty()) return@Canvas
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val drawSize = minOf(w, h) * (1f - insetFraction * 2f)
        val vbW = entry.viewWidth()
        val vbH = entry.viewHeight()
        if (vbW <= 0f || vbH <= 0f) return@Canvas
        val scale = minOf(drawSize / vbW, drawSize / vbH)
        val offsetX = (w - vbW * scale) / 2f
        val offsetY = (h - vbH * scale) / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tint.toArgb()
            style = Paint.Style.FILL
        }
        drawIntoCanvas { canvas ->
            val c = canvas.nativeCanvas
            c.save()
            c.translate(offsetX, offsetY)
            c.scale(scale, scale)
            for (p in paths) c.drawPath(p, paint)
            c.restore()
        }
    }
}
