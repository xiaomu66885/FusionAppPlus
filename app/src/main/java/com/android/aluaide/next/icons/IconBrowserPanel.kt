package com.android.aluaide.next.icons

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.icon.designer.IconfontApi
import com.icon.designer.IconEntry
import com.icon.designer.IconRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** 本地 / 网络图标浏览器（图标仓库与设计器的图标选择面板共用）。 */
@Composable
fun IconBrowserContent(
    modifier: Modifier = Modifier,
    onPick: (IconEntry) -> Unit
) {
    val ctx = LocalContext.current
    val api = remember { IconfontApi() }
    val scope = rememberCoroutineScope()

    var localAll by remember { mutableStateOf<List<IconEntry>?>(null) }
    var categories by remember { mutableStateOf<List<String>>(emptyList()) }
    var tab by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf<String?>(null) }

    var netItems by remember { mutableStateOf<List<IconEntry>>(emptyList()) }
    var netLoading by remember { mutableStateOf(false) }
    var netPage by remember { mutableIntStateOf(0) }
    var netTotal by remember { mutableIntStateOf(0) }
    var netHasMore by remember { mutableStateOf(false) }
    var netStatus by remember { mutableStateOf("输入关键词开始搜索网络图标") }
    var netSearched by remember { mutableStateOf(false) }
    var requestSeq by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) {
            try {
                val repo = IconRepository.get(ctx)
                Pair(repo.all.toList(), repo.categories.toList())
            } catch (_: Throwable) {
                Pair(emptyList<IconEntry>(), emptyList<String>())
            }
        }
        localAll = loaded.first
        categories = loaded.second
    }

    val gridState = rememberLazyGridState()

    val filteredLocal = remember(localAll, query, category) {
        val all = localAll ?: emptyList()
        val q = query.trim()
        when {
            q.isNotEmpty() -> all.filter {
                it.name.contains(q, ignoreCase = true) || it.category.contains(q, ignoreCase = true)
            }

            category != null -> all.filter { it.category == category }
            else -> all
        }
    }

    // 网络搜索（带防抖；切换标签或输入变化自动取消旧请求）
    LaunchedEffect(tab, query) {
        if (tab != 1) return@LaunchedEffect
        api.warmUp()
        val q = query.trim()
        val seq = ++requestSeq
        netItems = emptyList()
        netPage = 0
        netTotal = 0
        netHasMore = false
        if (q.isEmpty()) {
            netLoading = false
            netStatus = if (netSearched) "输入关键词搜索网络图标" else "输入关键词开始搜索网络图标"
            return@LaunchedEffect
        }
        netSearched = true
        netLoading = true
        netStatus = "正在搜索网络…"
        delay(280)
        try {
            val result = api.searchSuspend(q, 1, PAGE_SIZE)
            if (seq != requestSeq) return@LaunchedEffect
            val distinct = distinctIcons(result.icons)
            netItems = distinct
            netPage = 1
            netTotal = result.total
            netHasMore = distinct.isNotEmpty() && distinct.size < result.total
            netStatus = if (netHasMore) {
                "已显示 ${distinct.size} / ${result.total} 个，继续上滑加载更多"
            } else {
                "已全部加载，共 ${distinct.size} 个图标"
            }
        } catch (e: Exception) {
            if (seq != requestSeq) return@LaunchedEffect
            netHasMore = false
            netStatus = "搜索失败：${e.message ?: "未知错误"}"
        } finally {
            if (seq == requestSeq) netLoading = false
        }
    }

    fun loadMore() {
        if (tab != 1) return
        if (netLoading || !netHasMore) return
        val q = query.trim()
        if (q.isEmpty()) return
        val seq = requestSeq
        netLoading = true
        scope.launch {
            try {
                val result = api.searchSuspend(q, netPage + 1, PAGE_SIZE)
                if (seq != requestSeq) return@launch
                val merged = LinkedHashMap<String, IconEntry>()
                for (e in netItems) merged[signature(e)] = e
                for (e in result.icons) merged.putIfAbsent(signature(e), e)
                val before = netItems.size
                netItems = merged.values.toList()
                netPage += 1
                netTotal = result.total
                netHasMore = result.icons.isNotEmpty() && netItems.size > before && netItems.size < result.total
                netStatus = if (netHasMore) {
                    "已显示 ${netItems.size} / $netTotal 个，继续上滑加载更多"
                } else {
                    "已全部加载，共 ${netItems.size} 个图标"
                }
            } catch (e: Exception) {
                if (seq != requestSeq) return@launch
                netHasMore = false
                netStatus = "加载更多失败：${e.message ?: "未知错误"}"
            } finally {
                if (seq == requestSeq) netLoading = false
            }
        }
    }

    val nearEnd by remember {
        derivedStateOf {
            val info = gridState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 8
        }
    }
    LaunchedEffect(nearEnd, tab, netItems.size) {
        if (nearEnd && tab == 1) loadMore()
    }

    Column(modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text(if (tab == 0) "搜索本地图标…" else "搜索网络图标…") },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Rounded.Clear, "清空")
                    }
                }
            },
            shape = RoundedCornerShape(12.dp)
        )
        Spacer(Modifier.height(8.dp))
        IconSegmentedTabs(
            options = listOf("本地", "网络"),
            selected = tab,
            onSelect = { tab = it },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(4.dp))

        if (tab == 0) {
            LazyRow(
                contentPadding = PaddingValues(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = category == null,
                        onClick = { category = null },
                        label = { Text("全部", fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors()
                    )
                }
                items(categories, key = { it }) { cat ->
                    FilterChip(
                        selected = category == cat,
                        onClick = {
                            category = cat
                            query = ""
                        },
                        label = { Text(cat, fontSize = 12.sp) }
                    )
                }
            }
        }

        val statusText = if (tab == 0) {
            val all = localAll
            when {
                all == null -> "正在载入本地图标…"
                query.isNotBlank() -> "本地找到 ${filteredLocal.size} 个图标"
                else -> "本地共 ${all.size} 个图标"
            }
        } else {
            netStatus
        }
        Text(
            statusText,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 6.dp)
        )

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                tab == 0 && localAll == null -> {
                    CircularProgressIndicator(Modifier.align(Alignment.Center))
                }

                tab == 0 && filteredLocal.isEmpty() -> {
                    Text(
                        "没有找到相关图标",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }

                tab == 1 && netItems.isEmpty() && netLoading -> {
                    Column(
                        Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(10.dp))
                        Text("正在搜索网络…", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                tab == 1 && netItems.isEmpty() -> {
                    Text(
                        if (query.isBlank()) "输入关键词搜索在线图标" else "没有找到相关图标",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }

                else -> {
                    val data = if (tab == 0) filteredLocal else netItems
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Adaptive(74.dp),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 12.dp, top = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        items(data, key = { signature(it) }) { entry ->
                            IconGridCell(entry = entry, onClick = { onPick(entry) })
                        }
                        if (tab == 1 && netLoading) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Box(
                                    Modifier.fillMaxWidth().padding(12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                                }
                            }
                        }
                        if (tab == 0 && query.isBlank() && category == null && localAll != null) {
                            // 本地图标较多时无需额外操作
                        }
                    }
                }
            }
        }
    }
}

private const val PAGE_SIZE = 60

private fun signature(e: IconEntry): String =
    "${e.category}:${e.name}|${e.paths.size}|${e.viewWidth()}"

private fun distinctIcons(list: List<IconEntry>): List<IconEntry> {
    val map = LinkedHashMap<String, IconEntry>()
    for (e in list) map.putIfAbsent(signature(e), e)
    return map.values.toList()
}

private suspend fun IconfontApi.searchSuspend(
    query: String,
    page: Int,
    pageSize: Int
): IconfontApi.SearchResult = suspendCancellableCoroutine { cont ->
    search(query, page, pageSize, object : IconfontApi.Callback<IconfontApi.SearchResult> {
        override fun onSuccess(result: IconfontApi.SearchResult) {
            if (cont.isActive) cont.resume(result)
        }

        override fun onError(message: String) {
            if (cont.isActive) cont.resumeWithException(Exception(message))
        }
    })
}

@Composable
private fun IconGridCell(entry: IconEntry, onClick: () -> Unit) {
    Column(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        IconGlyph(
            entry = entry,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(34.dp)
        )
        Spacer(Modifier.height(4.dp))
        Text(
            entry.name,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** 统一的胶囊式分段选择控件（本地/网络、快速/高级、蒙版/图标等共用）。 */
@Composable
fun IconSegmentedTabs(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
    ) {
        Row(
            Modifier.padding(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEachIndexed { index, label ->
                val active = index == selected
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(
                            if (active) MaterialTheme.colorScheme.surface
                            else androidx.compose.ui.graphics.Color.Transparent
                        )
                        .clickable { onSelect(index) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        fontSize = 13.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (active) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
