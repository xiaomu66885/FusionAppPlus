package com.android.aluaide.core.ui.n

import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.text.format.Formatter
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.URLUtil
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.WindowCompat
import com.android.aluaide.next.FusionNextTheme
import com.android.aluaide.next.Kernel
import com.bumptech.glide.Glide
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 图片浏览弹窗（重写 com.android.aluaide.core.ui.n.m）。
 *
 * 对外保持旧类的方法签名：构造传入宿主 Activity、n(url) 设置图片地址、q() 弹出；
 * 另保留静态 g(bitmap, uri, activity, runnable) 供 WebView 菜单保存图片使用。
 * 界面改为从底部升起、铺满整屏的 Material3 底部弹层：可下拉关闭，
 * 图片支持双指缩放/双击放大，标题栏提供信息、分享、保存按钮。
 */
class m(private val host: AppCompatActivity) : AppCompatDialogFragment() {

    private var url: String? = null

    private val state = ViewerState()

    fun n(str: String): m {
        url = str
        return this
    }

    fun q() {
        show(host.supportFragmentManager, null)
    }

    override fun onStart() {
        super.onStart()
        // 确保弹层窗口铺满整屏（100% 高度），不依赖主题默认尺寸
        dialog?.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val night = Kernel.isNight(host)
        val dialog = Dialog(requireContext(), android.R.style.Theme_Translucent_NoTitleBar)
        val window = dialog.window
        if (window != null) {
            window.setBackgroundDrawable(ColorDrawable(AndroidColor.TRANSPARENT))
            window.setDimAmount(0f)
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            window.setGravity(Gravity.BOTTOM)
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            @Suppress("DEPRECATION")
            window.statusBarColor = AndroidColor.TRANSPARENT
            @Suppress("DEPRECATION")
            window.navigationBarColor = AndroidColor.TRANSPARENT
            WindowCompat.setDecorFitsSystemWindows(window, false)
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.isAppearanceLightStatusBars = !night
            controller.isAppearanceLightNavigationBars = !night
        }

        val view = ComposeView(requireContext())
        dialog.setContentView(view)
        view.setContent {
            FusionNextTheme(darkTheme = night) {
                ViewerScreen(
                    state = state,
                    onClose = { dismissAllowingStateLoss() },
                    onShare = { shareImage() },
                    onSave = { saveImage() },
                    onInfo = { showInfo() },
                    onRetry = { loadImage() }
                )
            }
        }
        loadImage()
        return dialog
    }

    private fun loadImage() {
        val target = url
        if (target.isNullOrEmpty()) {
            state.error = "图片地址为空"
            state.loading = false
            return
        }
        state.loading = true
        state.error = null
        Glide.with(host)
            .asBitmap()
            .load(target)
            .into(object : CustomTarget<Bitmap>() {
                override fun onResourceReady(resource: Bitmap, transition: Transition<in Bitmap>?) {
                    state.bitmap = resource
                    state.loading = false
                    state.error = null
                }

                override fun onLoadFailed(errorDrawable: Drawable?) {
                    state.loading = false
                    state.error = "图片加载失败"
                }

                override fun onLoadCleared(placeholder: Drawable?) {
                }
            })
    }

    private fun shareImage() {
        val bmp = state.bitmap ?: return
        try {
            val file = com.android.aluaide.core.util.b.e(host)
            com.android.aluaide.core.util.f.a(bmp, file)
            startActivity(com.android.aluaide.core.util.g.a(host, file))
        } catch (e: Throwable) {
            Toast.makeText(host, "分享失败：${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun saveImage() {
        val name = try {
            URLUtil.guessFileName(url, null, null)
        } catch (_: Throwable) {
            null
        } ?: "${System.currentTimeMillis()}.jpg"
        try {
            startActivityForResult(com.android.aluaide.core.util.g.b("image/*", name), REQ_SAVE)
        } catch (e: Throwable) {
            Toast.makeText(host, "无法打开保存面板：${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showInfo() {
        val bmp = state.bitmap
        if (bmp == null) {
            Toast.makeText(host, "图片尚未加载完成", Toast.LENGTH_SHORT).show()
            return
        }
        state.infoLoading = true
        Thread {
            var size = ""
            var md5 = ""
            try {
                val file = com.android.aluaide.core.util.b.e(host)
                com.android.aluaide.core.util.f.a(bmp, file)
                size = Formatter.formatFileSize(host, file.length())
                md5 = com.androlua.LuaUtil.getFileMD5(file) ?: ""
            } catch (_: Throwable) {
            }
            val dims = "${bmp.width}x${bmp.height}"
            val text = resString(host, "image_info", url ?: "", size, dims, md5)
            host.runOnUiThread {
                state.infoLoading = false
                state.infoText = text
            }
        }.start()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_SAVE && resultCode == Activity.RESULT_OK && data?.data != null) {
            val bmp = state.bitmap ?: return
            state.saving = true
            g(bmp, data.data!!, host) {
                state.saving = false
            }
        }
    }

    companion object {
        private const val REQ_SAVE = 5

        /**
         * 将 Bitmap 写入调用方通过 SAF 选择的 Uri（旧版 m.g 的兼容实现）。
         */
        @JvmStatic
        fun g(bitmap: Bitmap, uri: Uri, activity: Activity, runnable: Runnable?) {
            Thread(Runnable {
                try {
                    val os = activity.contentResolver.openOutputStream(uri)
                    if (os == null) {
                        activity.runOnUiThread {
                            Toast.makeText(activity, "OutputStream is Null", Toast.LENGTH_SHORT).show()
                        }
                        try {
                            DocumentsContract.deleteDocument(activity.contentResolver, uri)
                        } catch (_: Throwable) {
                        }
                    } else {
                        try {
                            bitmap.compress(Bitmap.CompressFormat.PNG, 100, os)
                            os.flush()
                        } finally {
                            try {
                                os.close()
                            } catch (_: Throwable) {
                            }
                        }
                        activity.runOnUiThread {
                            Toast.makeText(
                                activity,
                                resString(activity, "toast_save_success"),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                } catch (e: Exception) {
                    activity.runOnUiThread {
                        Toast.makeText(
                            activity,
                            String.format("Save File : %s", e.toString()),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    try {
                        DocumentsContract.deleteDocument(activity.contentResolver, uri)
                    } catch (_: Throwable) {
                    }
                } finally {
                    if (runnable != null) activity.runOnUiThread(runnable)
                }
            }, "image-viewer-save").start()
        }
    }
}

private class ViewerState {
    var bitmap by mutableStateOf<Bitmap?>(null)
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var infoLoading by mutableStateOf(false)
    var infoText by mutableStateOf<String?>(null)
    var saving by mutableStateOf(false)
}

@Composable
private fun ViewerScreen(
    state: ViewerState,
    onClose: () -> Unit,
    onShare: () -> Unit,
    onSave: () -> Unit,
    onInfo: () -> Unit,
    onRetry: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val slide = remember { Animatable(1f) }
    var dragPx by remember { mutableFloatStateOf(0f) }
    var closing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        slide.animateTo(0f, tween(durationMillis = 260, easing = FastOutSlowInEasing))
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val maxHPx = with(LocalDensity.current) { maxHeight.toPx() }.coerceAtLeast(1f)

        // 遮罩：点击关闭，透明度随弹层上滑/下拉联动
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    val hidden = (slide.value + dragPx / maxHPx).coerceIn(0f, 1f)
                    drawRect(Color.Black.copy(alpha = 0.55f * (1f - hidden)))
                }
                .pointerInput(Unit) {
                    detectTapGestures { onClose() }
                }
        )

        // 底部弹层：初始位于屏幕下方，滑入后铺满整屏（100% 高度）
        Surface(
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 12.dp,
            modifier = Modifier
                .fillMaxSize()
                .offset {
                    val hidden = (slide.value + dragPx / maxHPx).coerceIn(0f, 1f)
                    IntOffset(0, (hidden * maxHPx).roundToInt())
                }
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // 标题栏 + 拖动把手：整块区域支持下拉关闭
                Column(
                    Modifier
                        .fillMaxWidth()
                        .pointerInput(maxHPx) {
                            detectVerticalDragGestures(
                                onVerticalDrag = { change, dragAmount ->
                                    change.consume()
                                    dragPx = (dragPx + dragAmount).coerceAtLeast(0f)
                                },
                                onDragEnd = {
                                    val hidden = (slide.value + dragPx / maxHPx).coerceIn(0f, 1f)
                                    if (hidden > 0.25f) {
                                        if (!closing) {
                                            closing = true
                                            scope.launch {
                                                animate(
                                                    initialValue = dragPx,
                                                    targetValue = maxHPx,
                                                    animationSpec = tween(160)
                                                ) { value, _ -> dragPx = value }
                                                onClose()
                                            }
                                        }
                                    } else {
                                        scope.launch {
                                            animate(
                                                initialValue = dragPx,
                                                targetValue = 0f,
                                                animationSpec = tween(180)
                                            ) { value, _ -> dragPx = value }
                                        }
                                    }
                                },
                                onDragCancel = {
                                    scope.launch {
                                        animate(
                                            initialValue = dragPx,
                                            targetValue = 0f,
                                            animationSpec = tween(180)
                                        ) { value, _ -> dragPx = value }
                                    }
                                }
                            )
                        }
                ) {
                    Box(
                        Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(top = 10.dp, bottom = 8.dp)
                            .size(width = 36.dp, height = 4.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f))
                    )
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(start = 18.dp, end = 8.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "图片预览",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        val bitmap = state.bitmap
                        SheetIconButton(onClick = onInfo, enabled = !state.infoLoading) {
                            if (state.infoLoading) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                            } else {
                                Icon(Icons.Rounded.Info, "图片信息")
                            }
                        }
                        Spacer(Modifier.width(6.dp))
                        SheetIconButton(onClick = onShare, enabled = bitmap != null) {
                            Icon(Icons.Rounded.Share, "分享")
                        }
                        Spacer(Modifier.width(6.dp))
                        SheetIconButton(onClick = onSave, enabled = bitmap != null && !state.saving) {
                            if (state.saving) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                            } else {
                                Icon(Icons.Rounded.Download, "保存")
                            }
                        }
                        Spacer(Modifier.width(6.dp))
                        SheetIconButton(onClick = onClose) {
                            Icon(Icons.Rounded.Close, "关闭")
                        }
                    }
                }

                // 图片展示区
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 10.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.Black)
                ) {
                    val bitmap = state.bitmap
                    when {
                        bitmap != null -> ZoomableBitmap(bitmap)
                        state.loading -> CircularProgressIndicator(
                            color = Color.White,
                            modifier = Modifier.align(Alignment.Center)
                        )

                        state.error != null -> Column(
                            Modifier.align(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(state.error ?: "图片加载失败", color = Color.White)
                            Spacer(Modifier.height(10.dp))
                            TextButton(onClick = onRetry) { Text("重试") }
                        }
                    }
                }

                Text(
                    if (state.bitmap != null) "双指缩放 · 双击放大" else " ",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(bottom = 8.dp)
                )
            }
        }
    }

    val info = state.infoText
    if (info != null) {
        AlertDialog(
            onDismissRequest = { state.infoText = null },
            title = { Text("图片信息") },
            text = { Text(info, fontSize = 13.sp) },
            confirmButton = {
                TextButton(onClick = { state.infoText = null }) { Text("确定") }
            },
            properties = DialogProperties()
        )
    }
}

@Composable
private fun SheetIconButton(
    onClick: () -> Unit,
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    FilledTonalIconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(40.dp)
    ) {
        content()
    }
}

@Composable
private fun ZoomableBitmap(bitmap: Bitmap) {
    var scale by remember { mutableStateOf(1f) }
    var offsetX by remember { mutableStateOf(0f) }
    var offsetY by remember { mutableStateOf(0f) }
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offsetX
                translationY = offsetY
            }
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val next = (scale * zoom).coerceIn(1f, 5f)
                    scale = next
                    if (next <= 1f) {
                        offsetX = 0f
                        offsetY = 0f
                    } else {
                        offsetX += pan.x
                        offsetY += pan.y
                    }
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    if (scale > 1f) {
                        scale = 1f
                        offsetX = 0f
                        offsetY = 0f
                    } else {
                        scale = 2.5f
                    }
                })
            },
        contentAlignment = Alignment.Center
    ) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
        )
    }
}

private fun resString(activity: Activity, name: String, vararg args: Any): String {
    // 打包后的应用会被打包器改写 package（applicationId），而模板 resources.arsc 里的
    // 资源包名仍是编译时的 com.android.aluaide.core；因此逐个尝试可能的资源包名，
    // 全部未命中时回退到与 strings.xml 完全一致的内置文案，避免弹窗正文空白。
    val packages = listOf(
        activity.packageName,
        "com.android.aluaide.core",
        "com.android.aluaide.template",
        "com.android.aluaide"
    )
    for (pkg in packages) {
        val id = activity.resources.getIdentifier(name, "string", pkg)
        if (id != 0) {
            try {
                return if (args.isEmpty()) activity.getString(id) else activity.getString(id, *args)
            } catch (_: Throwable) {
            }
        }
    }
    return fallbackString(name, args)
}

private fun fallbackString(name: String, args: Array<out Any>): String {
    return when (name) {
        "image_info" -> "链接：%s\n体积：%s\n尺寸：%s\nMD5：%s".format(*args)
        "toast_save_success" -> "保存成功！"
        else -> ""
    }
}
