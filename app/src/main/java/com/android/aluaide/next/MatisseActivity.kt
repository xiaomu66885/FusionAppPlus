package com.android.aluaide.next

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.bumptech.glide.Glide
import com.bumptech.glide.Priority
import com.bumptech.glide.RequestManager
import com.bumptech.glide.load.DecodeFormat
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import com.zhihu.matisse.f.a.e as MatisseSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * 图片/视频选择页（重写 com.zhihu.matisse.ui.MatisseActivity）。
 *
 * 保持原 Matisse 的对外行为：从 SelectionSpec 读取可选数量、类型、是否可选原图等，
 * 结果通过 extra_result_selection（Uri 列表）与 extra_result_selection_path（真实路径列表）回传，
 * 调用方 com.zhihu.matisse.a（Matisse.obtainPathResult 等）无需改动。
 * 界面改为与主界面一致的 Material3 风格。
 */
class MatisseActivity : ComponentActivity() {

    private var granted = false

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        granted = result.values.any { it } || hasMediaAccess()
        reloadTick++
    }

    private var reloadTick by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val spec = MatisseSpec.b()
        if (!spec.q) {
            setResult(RESULT_CANCELED)
            finish()
            return
        }
        if (spec.c()) {
            requestedOrientation = spec.e
        }

        granted = hasMediaAccess()
        if (!granted) {
            permissionLauncher.launch(requiredPermissions())
        }

        setContent {
            FusionNextTheme(darkTheme = Kernel.isNight(this)) {
                PickerScreen(
                    maxSelectable = spec.g,
                    allowOriginal = spec.s,
                    reloadKey = reloadTick,
                    onBack = {
                        setResult(RESULT_CANCELED)
                        finish()
                    },
                    onApply = { selected, original ->
                        val data = Intent()
                        val uris = ArrayList<Uri>()
                        val paths = ArrayList<String>()
                        for (item in selected) {
                            uris.add(item.uri)
                            paths.add(item.path)
                        }
                        data.putParcelableArrayListExtra("extra_result_selection", uris)
                        data.putStringArrayListExtra("extra_result_selection_path", paths)
                        data.putExtra("extra_result_original_enable", original)
                        setResult(RESULT_OK, data)
                        finish()
                    },
                    onRequestPermission = {
                        permissionLauncher.launch(requiredPermissions())
                    }
                )
            }
        }
    }

    private fun requiredPermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    private fun hasMediaAccess(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                if (Environment.isExternalStorageManager()) return true
            } catch (_: Throwable) {
            }
        }
        val ctx = this
        val ok = requiredPermissions().any {
            ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED
        }
        return ok
    }

    companion object {
        private const val PERMISSION_DENIED_NOTICE =
            "需要媒体读取权限才能浏览设备里的图片与视频"
    }
}

@Immutable
private data class MediaItem(
    val id: Long,
    val uri: Uri,
    val path: String,
    val bucketId: String,
    val bucketName: String,
    val mimeType: String,
    val size: Long,
    val duration: Long,
    val isVideo: Boolean
)

private data class AlbumItem(
    val id: String,
    val name: String,
    val count: Int,
    val cover: Uri?
)

private fun queryMedia(context: Context): List<MediaItem> {
    val spec = MatisseSpec.b()
    val allowImage = spec.a.any { it.toString().startsWith("image/") }
    val allowVideo = spec.a.any { it.toString().startsWith("video/") }
    val allowGifOnly = spec.a.toSet() == setOf(com.zhihu.matisse.b.e) // 仅 GIF

    val result = ArrayList<MediaItem>()
    val collection = MediaStore.Files.getContentUri("external")
    val projection = arrayOf(
        MediaStore.Files.FileColumns._ID,
        MediaStore.Files.FileColumns.MEDIA_TYPE,
        MediaStore.Files.FileColumns.MIME_TYPE,
        MediaStore.Files.FileColumns.BUCKET_ID,
        MediaStore.Files.FileColumns.BUCKET_DISPLAY_NAME,
        MediaStore.Files.FileColumns.SIZE,
        MediaStore.Files.FileColumns.DURATION,
        MediaStore.Files.FileColumns.DATE_ADDED,
        MediaStore.MediaColumns.DATA
    )
    val types = ArrayList<String>()
    if (allowImage) types.add(MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString())
    if (allowVideo) types.add(MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString())
    if (types.isEmpty()) return result
    val selection = StringBuilder()
    selection.append("(")
    selection.append(types.joinToString(" OR ") { "media_type=?" })
    selection.append(")")
    selection.append(" AND _size>0")
    if (allowGifOnly) selection.append(" AND mime_type='image/gif'")

    var cursor: android.database.Cursor? = null
    try {
        cursor = context.contentResolver.query(
            collection,
            projection,
            selection.toString(),
            types.toTypedArray(),
            "${MediaStore.Files.FileColumns.DATE_ADDED} DESC"
        )
        if (cursor != null) {
            val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
            val typeIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
            val mimeIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MIME_TYPE)
            val bucketIdIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.BUCKET_ID)
            val bucketNameIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.BUCKET_DISPLAY_NAME)
            val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE)
            val durationIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DURATION)
            val dataIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATA)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idIdx)
                val mediaType = cursor.getInt(typeIdx)
                val mime = cursor.getString(mimeIdx) ?: ""
                val isVideo = mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                val baseUri = if (isVideo) {
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                } else {
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                }
                val uri = ContentUris.withAppendedId(baseUri, id)
                val path = cursor.getString(dataIdx) ?: ""
                result.add(
                    MediaItem(
                        id = id,
                        uri = uri,
                        path = path,
                        bucketId = cursor.getString(bucketIdIdx) ?: "",
                        bucketName = cursor.getString(bucketNameIdx) ?: "未命名相册",
                        mimeType = mime,
                        size = cursor.getLong(sizeIdx),
                        duration = if (durationIdx >= 0) cursor.getLong(durationIdx) else 0L,
                        isVideo = isVideo
                    )
                )
            }
        }
    } catch (_: Throwable) {
    } finally {
        try {
            cursor?.close()
        } catch (_: Throwable) {
        }
    }
    return result
}

private fun buildAlbums(items: List<MediaItem>): List<AlbumItem> {
    val albums = ArrayList<AlbumItem>()
    albums.add(AlbumItem("", "全部", items.size, items.firstOrNull()?.uri))
    val grouped = linkedMapOf<String, MutableList<MediaItem>>()
    for (item in items) {
        grouped.getOrPut(item.bucketId) { ArrayList() }.add(item)
    }
    for ((id, list) in grouped.entries.sortedByDescending { it.value.size }) {
        albums.add(AlbumItem(id, list.first().bucketName, list.size, list.first().uri))
    }
    return albums
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PickerScreen(
    maxSelectable: Int,
    allowOriginal: Boolean,
    reloadKey: Int,
    onBack: () -> Unit,
    onApply: (List<MediaItem>, Boolean) -> Unit,
    onRequestPermission: () -> Unit
) {
    val ctx = LocalContext.current
    val max = maxSelectable.coerceAtLeast(1)
    val density = LocalDensity.current
    val config = LocalConfiguration.current
    // 缩略图按格子实际像素请求，避免整张大图解码拖慢滚动
    val thumbPx = remember(config.screenWidthDp, density) {
        (((config.screenWidthDp - 8f - 12f) / 4f) * density.density)
            .roundToInt()
            .coerceAtLeast(96)
    }
    val albumCoverPx = remember(density) { with(density) { 52.dp.roundToPx() } }

    var allItems by remember { mutableStateOf<List<MediaItem>?>(null) }
    var permissionMissing by remember { mutableStateOf(false) }
    var albumId by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var original by remember { mutableStateOf(false) }
    var showAlbums by remember { mutableStateOf(false) }
    var previewIndex by remember { mutableIntStateOf(-1) }
    val requestManager = remember(ctx) { Glide.with(ctx) }
    val gridState = rememberLazyGridState()

    LaunchedEffect(reloadKey) {
        val loaded = withContext(Dispatchers.IO) { queryMedia(ctx) }
        allItems = loaded
        permissionMissing = loaded.isEmpty() && !hasPermission(ctx)
    }

    val albums = remember(allItems) { buildAlbums(allItems ?: emptyList()) }
    val currentAlbum = albums.firstOrNull { it.id == albumId } ?: albums.firstOrNull()
    val visible = remember(allItems, albumId) {
        val list = allItems ?: emptyList()
        if (albumId.isEmpty()) list else list.filter { it.bucketId == albumId }
    }
    // 选中 id -> 序号，避免每个格子重复扫描 selected 列表
    val selectedIndexById = remember(selected) {
        selected.withIndex().associate { (i, item) -> item.id to i }
    }

    fun toggle(item: MediaItem) {
        val index = selected.indexOfFirst { it.id == item.id }
        if (index >= 0) {
            selected = selected.filterIndexed { i, _ -> i != index }
        } else if (max == 1) {
            selected = listOf(item)
        } else if (selected.size >= max) {
            Toast.makeText(ctx, "最多选择 $max 项", Toast.LENGTH_SHORT).show()
        } else {
            selected = selected + item
        }
    }

    // 回调保持同一实例，避免选中项变化时整屏格子跟着重组
    val toggleHolder = rememberUpdatedState<(MediaItem) -> Unit> { item -> toggle(item) }
    val onToggle = remember { { item: MediaItem -> toggleHolder.value(item) } }

    // 滚动停止后预取后面两行缩略图，滚入时直接命中内存缓存，减少解码卡顿
    val prefetchedIds = remember(visible, thumbPx) { HashSet<Long>() }
    LaunchedEffect(gridState, visible, thumbPx) {
        snapshotFlow {
            val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            last to gridState.isScrollInProgress
        }
            .distinctUntilChanged()
            .collect { (last, scrolling) ->
                if (scrolling || last < 0) return@collect
                val end = (last + PREFETCH_AHEAD).coerceAtMost(visible.lastIndex)
                for (i in (last + 1)..end) {
                    val item = visible[i]
                    if (!prefetchedIds.add(item.id)) continue
                    thumbRequest(
                        requestManager,
                        item.uri,
                        thumbPx,
                        thumbFormat(item),
                        Priority.LOW
                    ).preload()
                }
            }
    }

    FusionPage(
        title = "选择图片",
        subtitle = (currentAlbum?.name ?: "全部") + " · " + visible.size + " 项",
        onBack = onBack,
        actions = {
            TextButton(onClick = { showAlbums = true }) {
                Icon(Icons.Rounded.Collections, null, Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("相册")
            }
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 3.dp
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = { previewIndex = 0 },
                        enabled = selected.isNotEmpty()
                    ) { Text("预览") }
                    Spacer(Modifier.weight(1f))
                    if (allowOriginal) {
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { original = !original }
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = original, onCheckedChange = { original = it })
                            Text("原图", fontSize = 13.sp)
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                    Button(
                        onClick = { onApply(selected, original) },
                        enabled = selected.isNotEmpty()
                    ) {
                        Text(if (selected.isEmpty()) "完成" else "完成(${selected.size})")
                    }
                }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            val items = allItems
            when {
                items == null -> {
                    CircularProgressIndicator(Modifier.align(Alignment.Center))
                }

                permissionMissing -> {
                    Column(
                        Modifier.align(Alignment.Center).padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("无法读取相册", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "需要媒体读取权限才能浏览设备里的图片与视频",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = onRequestPermission) { Text("授予权限") }
                    }
                }

                visible.isEmpty() -> {
                    Column(
                        Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("没有找到图片", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "当前设备相册中没有符合条件的媒体文件",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp
                        )
                    }
                }

                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(4),
                        state = gridState,
                        contentPadding = PaddingValues(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(visible, key = { it.id }) { item ->
                            MediaCell(
                                item = item,
                                selectedIndex = selectedIndexById[item.id] ?: -1,
                                thumbPx = thumbPx,
                                onToggle = onToggle
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAlbums) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showAlbums = false },
            sheetState = sheetState
        ) {
            Text(
                "选择相册",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
            )
            LazyColumn(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                items(albums, key = { it.id }) { album ->
                    val active = album.id == (currentAlbum?.id ?: "")
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                albumId = album.id
                                selected = emptyList()
                                showAlbums = false
                            }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            if (album.cover != null) {
                                GlideImage(
                                    uri = album.cover,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop,
                                    requestSize = albumCoverPx
                                )
                            }
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                album.name,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                            )
                            Text(
                                "${album.count} 项",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (active) {
                            Icon(
                                Icons.Rounded.Check,
                                null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                }
            }
        }
    }

    if (previewIndex >= 0 && selected.isNotEmpty()) {
        val start = previewIndex.coerceIn(0, selected.size - 1)
        PreviewDialog(
            items = selected,
            initialPage = start,
            onDismiss = { previewIndex = -1 },
            onApply = { onApply(selected, original) }
        )
    }
}

private fun hasPermission(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        try {
            if (Environment.isExternalStorageManager()) return true
        } catch (_: Throwable) {
        }
    }
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) ==
            PackageManager.PERMISSION_GRANTED
    } else {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED
    }
}

private const val PREFETCH_AHEAD = 8

/**
 * 缩略图使用 RGB_565 以减半内存与 GPU 上传带宽；PNG/GIF/WebP 可能含透明通道，保持 ARGB_8888。
 */
private fun thumbFormat(item: MediaItem): DecodeFormat {
    val mime = item.mimeType.lowercase()
    return if (mime.startsWith("image/jpeg") || mime.startsWith("image/jpg")) {
        DecodeFormat.PREFER_RGB_565
    } else {
        DecodeFormat.PREFER_ARGB_8888
    }
}

/**
 * 统一的缩略图请求配置：预加载与正式加载必须使用同一组参数，缓存 key 才能命中。
 */
private fun thumbRequest(
    requestManager: RequestManager,
    uri: Uri,
    size: Int,
    format: DecodeFormat,
    priority: Priority = Priority.NORMAL
): com.bumptech.glide.RequestBuilder<Bitmap> {
    return requestManager.asBitmap()
        .load(uri)
        .override(size, size)
        .centerCrop()
        .format(format)
        .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
        .dontAnimate()
        .priority(priority)
}

@Composable
private fun GlideImage(
    uri: Uri?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    requestSize: Int = 0,
    rgb565: Boolean = false
) {
    val ctx = LocalContext.current
    // 网格内已传入精确的格子像素尺寸，只有全屏预览才需要读取屏幕配置
    val wPx: Int
    val hPx: Int
    if (requestSize > 0) {
        wPx = requestSize
        hPx = requestSize
    } else {
        val density = LocalDensity.current
        val config = LocalConfiguration.current
        wPx = with(density) { config.screenWidthDp.dp.roundToPx() }.coerceAtLeast(1)
        hPx = with(density) { config.screenHeightDp.dp.roundToPx() }.coerceAtLeast(1)
    }
    // RequestManager 与页面生命周期绑定，缓存起来避免每次组合重复查找
    val requestManager = remember(ctx) { Glide.with(ctx) }
    var bitmap by remember(uri) { mutableStateOf<Bitmap?>(null) }

    DisposableEffect(uri, wPx, hPx, contentScale, rgb565) {
        var target: CustomTarget<Bitmap>? = null
        if (uri != null) {
            val t = object : CustomTarget<Bitmap>(wPx, hPx) {
                override fun onResourceReady(resource: Bitmap, transition: Transition<in Bitmap>?) {
                    bitmap = resource
                }

                override fun onLoadFailed(errorDrawable: Drawable?) {
                    bitmap = null
                }

                override fun onLoadCleared(placeholder: Drawable?) {
                    // 离开组合释放 target 时保留当前位图，避免无意义的状态写入
                }
            }
            target = t
            val format = if (rgb565) DecodeFormat.PREFER_RGB_565 else DecodeFormat.PREFER_ARGB_8888
            val builder = requestManager.asBitmap()
                .load(uri)
                .override(wPx, hPx)
                .format(format)
                .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
                .dontAnimate()
            if (contentScale == ContentScale.Fit) {
                builder.fitCenter().into(t)
            } else {
                builder.centerCrop().into(t)
            }
        }
        onDispose {
            target?.let { t -> runCatching { requestManager.clear(t) } }
        }
    }

    val bmp = bitmap
    // 缓存 ImageBitmap / Painter，避免选中状态变化重组时重复创建
    val imageBitmap = remember(bmp) { bmp?.asImageBitmap() }
    val painter = remember(imageBitmap) { imageBitmap?.let { BitmapPainter(it) } }
    if (painter != null) {
        Image(
            painter = painter,
            contentDescription = null,
            contentScale = contentScale,
            modifier = modifier
        )
    } else {
        Box(modifier = modifier) {}
    }
}

@Composable
private fun MediaCell(
    item: MediaItem,
    selectedIndex: Int,
    thumbPx: Int,
    onToggle: (MediaItem) -> Unit
) {
    val shape = RoundedCornerShape(10.dp)
    val selected = selectedIndex >= 0
    val primary = MaterialTheme.colorScheme.primary
    val badgeBg = if (selected) primary else Color.Black.copy(alpha = 0.28f)
    val durationText = remember(item.duration) {
        if (item.isVideo && item.duration > 0) formatDuration(item.duration) else ""
    }
    val format = remember(item.mimeType) { thumbFormat(item) }
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .then(
                if (selected) {
                    Modifier.border(2.dp, primary, shape)
                } else {
                    Modifier
                }
            )
            // 去掉每格的水波纹层，滚动时不创建额外的 Ripple 绘制节点
            .clickable(interactionSource = null, indication = null) { onToggle(item) }
    ) {
        GlideImage(
            uri = item.uri,
            modifier = Modifier.fillMaxSize(),
            requestSize = thumbPx,
            rgb565 = format == DecodeFormat.PREFER_RGB_565
        )
        if (item.isVideo) {
            Row(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 5.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Rounded.PlayArrow,
                    null,
                    tint = Color.White,
                    modifier = Modifier.size(12.dp)
                )
                if (durationText.isNotEmpty()) {
                    Text(
                        durationText,
                        color = Color.White,
                        fontSize = 10.sp
                    )
                }
            }
        }
        // 选择角标：用 Canvas 一次绘制底色与描边，减少节点数量
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(5.dp)
                .size(22.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val radius = size.minDimension / 2f
                val stroke = 1.5.dp.toPx()
                drawCircle(color = badgeBg, radius = radius)
                drawCircle(
                    color = Color.White,
                    radius = radius - stroke / 2f,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke)
                )
            }
            if (selected) {
                Text(
                    (selectedIndex + 1).toString(),
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

private fun formatDuration(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val m = total / 60
    val s = total % 60
    return "%d:%02d".format(m, s)
}

@Composable
private fun PreviewDialog(
    items: List<MediaItem>,
    initialPage: Int,
    onDismiss: () -> Unit,
    onApply: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val pagerState = rememberPagerState(initialPage = initialPage, pageCount = { items.size })
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                ZoomableImage(uri = items[page].uri)
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, "关闭", tint = Color.White)
                }
                Spacer(Modifier.weight(1f))
                Text(
                    "${pagerState.currentPage + 1} / ${items.size}",
                    color = Color.White,
                    fontSize = 14.sp
                )
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onApply) {
                    Text("完成", color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun ZoomableImage(uri: Uri) {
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
                    val next = (scale * zoom).coerceIn(1f, 4f)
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
        GlideImage(
            uri = uri,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit
        )
    }
}
