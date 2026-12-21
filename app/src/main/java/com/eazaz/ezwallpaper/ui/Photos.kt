package com.eazaz.ezwallpaper.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.eazaz.ezwallpaper.AppViewModel
import com.eazaz.ezwallpaper.Screen
import com.eazaz.ezwallpaper.data.Folder
import com.eazaz.ezwallpaper.data.Photo
import com.eazaz.ezwallpaper.data.Sorts
import com.eazaz.ezwallpaper.data.Thumb
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import me.saket.telephoto.zoomable.coil3.ZoomableAsyncImage
import kotlin.math.max
import kotlin.math.min

// =================== Folders ===================

@Composable
fun PhotosScreen(vm: AppViewModel) {
    val c = LocalAppColors.current
    val s = vm.settings.state
    val folders by vm.index.folders.collectAsState()
    val progress by vm.index.progress.collectAsState()
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var showSort by remember { mutableStateOf(false) }
    BackHandler(searching) { searching = false; query = "" }

    val used = remember(vm.wall.folders) { vm.wall.folders.map { it.bucket }.toSet() }
    val sorted = remember(folders, s.folderSortKey, s.folderSortAsc, s.excludes, query) {
        val q = query.trim().lowercase()
        val all = (folders ?: emptyList()).filter { f -> s.excludes.none { f.path == it || f.path.startsWith("$it/") } }
        Sorts.folders(if (q.isEmpty()) all else all.filter { it.name.lowercase().contains(q) }, s.folderSortKey, s.folderSortAsc)
    }
    val inUse = remember(sorted, used) { sorted.filter { it.bucket in used } }
    val others = remember(sorted, used) { sorted.filter { it.bucket !in used } }
    val grid = rememberLazyGridState()
    // Flat list for the fast scroller: null = a heading
    val entries: List<Folder?> = remember(inUse, others) {
        buildList<Folder?> { if (inUse.isNotEmpty()) { add(null); addAll(inUse) }; add(null); addAll(others) }
    }
    // Only show the bar if reading takes longer than a second
    var showBar by remember { mutableStateOf(false) }
    LaunchedEffect(progress.running) { if (progress.running) { delay(1000); showBar = true } else showBar = false }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        if (searching) {
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { focus.requestFocus() }
            Row(Modifier.fillMaxWidth().height(60.dp).padding(start = 4.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBtn(AppIcons.Back, "Close search") { searching = false; query = "" }
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    placeholder = { Text("Search folders") },
                    leadingIcon = { Icon(AppIcons.Search, null, tint = c.subtext) },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = c.accent),
                    modifier = Modifier.weight(1f).focusRequester(focus),
                )
            }
        } else {
            TopBar("Photos", large = true) {
                IconBtn(AppIcons.Search, "Search folders") { searching = true }
                IconBtn(AppIcons.Sort, "Sort") { showSort = true }
            }
        }
        Text(
            "Tap the circle to use a whole folder. Tap a folder to open it.",
            fontSize = 13.sp, color = c.subtext, modifier = Modifier.padding(start = 20.dp, end = 16.dp, bottom = 8.dp),
        )
        if (progress.running && showBar) {
            LinearProgressIndicator(color = c.accent, trackColor = c.divider, modifier = Modifier.fillMaxWidth().height(3.dp))
        }
        Box(Modifier.weight(1f)) {
            if (folders != null && sorted.isEmpty()) {
                Text(
                    if (searching && query.isNotBlank()) "No folder matches \"$query\"" else if (progress.running) "Finding your photos…" else "No photos found",
                    color = c.subtext, modifier = Modifier.align(Alignment.Center),
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(s.folderCols),
                    state = grid,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (inUse.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "h_used") { SectionLabel("In your wallpaper") }
                        items(inUse, key = { it.bucket }) { f -> FolderTile(f, true, { vm.push(Screen.FolderView(f.bucket)) }) { vm.toggleFolder(f) } }
                    }
                    item(span = { GridItemSpan(maxLineSpan) }, key = "h_all") { SectionLabel("All folders") }
                    items(others, key = { it.bucket }) { f -> FolderTile(f, false, { vm.push(Screen.FolderView(f.bucket)) }) { vm.toggleFolder(f) } }
                }
                FastScroller(grid, entries.size) { idx ->
                    val f = entries.getOrNull(idx) ?: entries.getOrNull(idx + 1)
                    if (f == null) "" else when (s.folderSortKey) {
                        "name" -> f.name.take(1).uppercase()
                        "size" -> fmtSize(f.size)
                        "modified" -> fmtMonth(f.newestModified)
                        else -> fmtMonth(f.newestTaken)
                    }
                }
            }
        }
    }
    if (showSort) SortSheet(vm, "folders") { showSort = false }
}

@Composable
private fun FolderTile(f: Folder, on: Boolean, onOpen: () -> Unit, onToggle: () -> Unit) {
    val c = LocalAppColors.current
    val shape = RoundedCornerShape(14.dp)
    Column(Modifier.clickable(onClick = onOpen)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(shape).background(c.placeholder).then(if (on) Modifier.border(3.dp, c.accent, shape) else Modifier)) {
            AsyncImage(model = Thumb(f.coverId, f.coverTime), contentDescription = f.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            // Large touch area around the small circle
            Box(Modifier.align(Alignment.TopEnd).size(48.dp).clickable(onClickLabel = if (on) "Remove from wallpaper" else "Use for wallpaper", onClick = onToggle), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.size(26.dp).clip(CircleShape).background(if (on) c.accent else Color.Black.copy(alpha = 0.28f)).border(2.dp, Color.White, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { if (on) Icon(AppIcons.Check, "In your wallpaper", tint = Color.White, modifier = Modifier.size(14.dp)) }
            }
        }
        Text(f.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        Text(fmtNum(f.count), fontSize = 12.sp, color = c.subtext)
    }
}

// =================== Inside a folder ===================

/** Photos of a folder, sorted. Starts with the last list, so going back is instant. */
@Composable
fun rememberPhotos(vm: AppViewModel, bucket: Long): List<Photo>? {
    val s = vm.settings.state
    val folders by vm.index.folders.collectAsState()
    val list by produceState<List<Photo>?>(vm.cachedPhotos(bucket), bucket, s.imageSortKey, s.imageSortAsc, folders) { value = vm.photos(bucket) }
    return list
}

@Composable
fun FolderScreen(vm: AppViewModel, bucket: Long) {
    val c = LocalAppColors.current
    val s = vm.settings.state
    val images = rememberPhotos(vm, bucket)
    val list = images ?: emptyList()
    val folders by vm.index.folders.collectAsState()
    val folder = folders?.firstOrNull { it.bucket == bucket }
    val grid = rememberLazyGridState()
    val haptic = LocalHapticFeedback.current
    var selected by remember { mutableStateOf(setOf<Long>()) }
    val selecting = selected.isNotEmpty()
    var showSort by remember { mutableStateOf(false) }
    val selectedIds = { list.filter { it.id in selected }.map { it.id } }

    BackHandler(selecting) { selected = emptySet() }

    // Coming back from the viewer: make sure the last viewed photo is on screen.
    LaunchedEffect(bucket, images != null) {
        if (images == null) return@LaunchedEffect
        val idx = vm.takeLastViewed(bucket) ?: return@LaunchedEffect
        snapshotFlow { grid.layoutInfo.visibleItemsInfo }.first { it.isNotEmpty() }
        val vis = grid.layoutInfo.visibleItemsInfo
        val fully = vis.drop(s.imageCols).dropLast(s.imageCols)
        if (fully.none { it.index == idx }) grid.scrollToItem(max(0, idx - s.imageCols))
    }

    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Crossfade(targetState = selecting, animationSpec = tween(180), label = "bar") { selMode ->
            if (selMode) {
                Row(Modifier.fillMaxWidth().background(c.chipBg).height(60.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconBtn(AppIcons.Close, "Cancel selection") { selected = emptySet() }
                    Text("${fmtNum(selected.size)} selected", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Pill(if (selected.size == list.size) "Select none" else "Select all") {
                        selected = if (selected.size == list.size) emptySet() else list.map { it.id }.toSet()
                    }
                    Spacer(Modifier.width(8.dp))
                }
            } else {
                TopBar(title = folder?.name ?: "Folder", subtitle = "${fmtNum(list.size)} photos", onBack = { vm.back() }) {
                    if (folder != null) Pill(if (vm.usesFolder(folder)) "In wallpaper" else "Use folder") { vm.toggleFolder(folder) }
                    IconBtn(AppIcons.Sort, "Sort") { showSort = true }
                }
            }
        }
        Text(
            if (selecting) "Tap photos, or drag to select a range" else "Long-press to select photos",
            fontSize = 12.sp, color = c.subtext, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
        )

        Box(Modifier.weight(1f)) {
            val currentList by rememberUpdatedState(list)
            var longPressed by remember { mutableStateOf(false) }
            var dragged by remember { mutableStateOf(false) }
            var anchor by remember { mutableIntStateOf(-1) }
            var base by remember { mutableStateOf(setOf<Long>()) }
            var autoScroll by remember { mutableFloatStateOf(0f) }

            LaunchedEffect(autoScroll) {
                if (autoScroll != 0f) while (true) {
                    grid.scrollBy(autoScroll)
                    delay(16)
                }
            }

            LazyVerticalGrid(
                columns = GridCells.Fixed(s.imageCols),
                state = grid,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                modifier = Modifier.fillMaxSize()
                    .pinchToChangeColumns({ vm.settings.state.imageCols }, 2..8) { n ->
                        vm.settings.update { it.copy(imageCols = n) }
                    }
                    .pointerInput(Unit) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { off ->
                                grid.indexAt(off)?.let { i ->
                                    val l = currentList
                                    if (i < l.size) {
                                        longPressed = true
                                        dragged = false
                                        anchor = i
                                        base = selected
                                        selected = base + l[i].id
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                                }
                            },
                            onDragEnd = {
                                if (dragged) longPressed = false
                                anchor = -1; autoScroll = 0f
                            },
                            onDragCancel = {
                                if (dragged) longPressed = false
                                anchor = -1; autoScroll = 0f
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                dragged = true
                                val l = currentList
                                if (anchor >= 0) {
                                    grid.indexAt(change.position)?.let { i ->
                                        if (i < l.size) {
                                            val from = min(anchor, i)
                                            val to = max(anchor, i)
                                            selected = base + (from..to).map { l[it].id }
                                        }
                                    }
                                }
                                val h = size.height.toFloat()
                                val y = change.position.y
                                val edge = 120f
                                autoScroll = when {
                                    y < edge -> -((edge - y) / edge) * 30f
                                    y > h - edge -> ((y - (h - edge)) / edge) * 30f
                                    else -> 0f
                                }
                            },
                        )
                    },
            ) {
                itemsIndexed(list, key = { _, it -> it.id }) { i, img ->
                    ImageTile(img, img.id in selected, selecting) {
                        when {
                            longPressed -> longPressed = false
                            selecting -> selected = if (img.id in selected) selected - img.id else selected + img.id
                            else -> vm.push(Screen.Viewer(bucket, i, img.id))
                        }
                    }
                }
            }
            FastScroller(grid, list.size) { idx ->
                val img = list.getOrNull(idx)
                if (img == null) "" else when (s.imageSortKey) {
                    "name" -> img.name.take(1).uppercase()
                    "size" -> fmtSize(img.size)
                    "modified" -> fmtMonth(img.modified)
                    else -> fmtMonth(img.taken)
                }
            }
        }

        if (selecting) {
            Row(Modifier.fillMaxWidth().background(c.appBg).padding(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BigButton(if (selected.size == 1) "Add 1 photo" else "Add ${fmtNum(selected.size)} photos", AppIcons.Plus, Modifier.weight(1f)) { vm.addPhotos(selectedIds()); selected = emptySet() }
                BigButton("Use only these", null, Modifier.weight(1f), primary = false) { vm.useOnly(selectedIds()); selected = emptySet() }
            }
        }
    }
    if (showSort) SortSheet(vm, "images") { showSort = false }
}

@Composable
fun ImageTile(img: Photo, isSelected: Boolean, selecting: Boolean, onClick: () -> Unit) {
    val c = LocalAppColors.current
    val pad by animateDpAsState(if (isSelected) 8.dp else 0.dp, label = "pad")
    Box(Modifier.aspectRatio(1f).background(if (isSelected) c.chipBg else c.placeholder).clickable(onClick = onClick)) {
        AsyncImage(
            model = Thumb(img.id, img.modified), contentDescription = img.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().padding(pad).clip(if (isSelected) RoundedCornerShape(8.dp) else RectangleShape),
        )
        if (selecting) {
            Box(
                Modifier.align(Alignment.TopStart).padding(6.dp).size(22.dp).clip(CircleShape)
                    .background(if (isSelected) c.accent else Color.Black.copy(alpha = 0.15f))
                    .border(2.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (isSelected) Icon(AppIcons.Check, null, tint = Color.White, modifier = Modifier.size(13.dp))
            }
        }
    }
}

// =================== One photo ===================

@Composable
private fun SystemBars(visible: Boolean) {
    val activity = LocalActivity.current ?: return
    DisposableEffect(visible) {
        val ctl = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        if (visible) {
            ctl.show(WindowInsetsCompat.Type.systemBars())
        } else {
            ctl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            ctl.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { ctl.show(WindowInsetsCompat.Type.systemBars()) }
    }
}

@Composable
fun ViewerScreen(vm: AppViewModel, bucket: Long, startIndex: Int, targetId: Long) {
    val c = LocalAppColors.current
    val ctx = LocalContext.current
    val list = rememberPhotos(vm, bucket)
    if (list == null) { Box(Modifier.fillMaxSize().background(c.viewerBg)); return }
    if (list.isEmpty()) {
        LaunchedEffect(Unit) { vm.back() }
        Box(Modifier.fillMaxSize().background(c.viewerBg)); return
    }
    val first = list.indexOfFirst { it.id == targetId }.let { if (it >= 0) it else startIndex }
    val pager = rememberPagerState(initialPage = first.coerceIn(0, list.size - 1)) { list.size }
    var bars by remember { mutableStateOf(true) }
    val page = pager.currentPage.coerceIn(0, list.size - 1)
    val current = list[page]
    LaunchedEffect(page) { vm.setLastViewed(bucket, page) }
    SystemBars(bars)

    Box(Modifier.fillMaxSize().background(c.viewerBg)) {
        HorizontalPager(state = pager, key = { list.getOrNull(it)?.id ?: it.toLong() }, beyondViewportPageCount = 1, modifier = Modifier.fillMaxSize()) { p ->
            val img = list.getOrNull(p) ?: return@HorizontalPager
            ZoomableAsyncImage(
                model = ImageRequest.Builder(ctx).data(vm.repo.uri(img.id)).build(),
                contentDescription = img.name, modifier = Modifier.fillMaxSize(), onClick = { bars = !bars },
            )
        }
        AnimatedVisibility(
            visible = bars, enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { -it / 2 }, exit = fadeOut(tween(160)) + slideOutVertically(tween(200)) { -it / 2 },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Column(Modifier.fillMaxWidth().background(c.barBg).statusBarsPadding()) {
                TopBar(title = current.name, subtitle = "${fmtNum(page + 1)} of ${fmtNum(list.size)}", onBack = { vm.back() }, bg = c.barBg, fg = c.barText)
            }
        }
        AnimatedVisibility(
            visible = bars, enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 2 }, exit = fadeOut(tween(160)) + slideOutVertically(tween(200)) { it / 2 },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)).background(c.barBg).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 16.dp)) {
                Text("Fit for this photo", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = c.barText, modifier = Modifier.padding(bottom = 10.dp))
                ChoiceRow(listOf("" to "Default", "full" to "Full photo", "fill" to "Fill screen"), vm.wall.fits[current.id] ?: "") { v -> vm.setFit(current.id, v.ifEmpty { null }) }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BigButton("Set as wallpaper", AppIcons.Wallpaper, Modifier.weight(1.4f)) { vm.showNow(current.id) }
                    if (current.id in vm.wall.singles) BigButton("Remove", AppIcons.Close, Modifier.weight(1f), primary = false) { vm.removePhoto(current.id) }
                    else BigButton("Add to list", AppIcons.Plus, Modifier.weight(1f), primary = false) { vm.addPhotos(listOf(current.id)) }
                }
            }
        }
    }
}

// =================== Sort ===================

@Composable
fun SortSheet(vm: AppViewModel, scope: String, onDismiss: () -> Unit) {
    val s = vm.settings.state
    val forFolders = scope == "folders"
    val c = LocalAppColors.current
    var key by remember { mutableStateOf(if (forFolders) s.folderSortKey else s.imageSortKey) }
    var asc by remember { mutableStateOf(if (forFolders) s.folderSortAsc else s.imageSortAsc) }
    Sheet(onDismiss) {
        Text(if (forFolders) "Sort folders" else "Sort photos", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        listOf(
            "name" to "Name", "modified" to "Date modified",
            "taken" to (if (forFolders) "Date taken (newest photo)" else "Date taken"), "size" to (if (forFolders) "Size (total)" else "Size"),
        ).forEach { (id, label) ->
            Row(Modifier.fillMaxWidth().height(48.dp).clickable { key = id }, verticalAlignment = Alignment.CenterVertically) {
                Text(label, fontSize = 15.sp, fontWeight = if (key == id) FontWeight.Bold else FontWeight.Normal, color = if (key == id) c.accent else c.text, modifier = Modifier.weight(1f))
                if (key == id) Icon(AppIcons.Check, null, tint = c.accent, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.height(6.dp))
        ChoiceRow(
            listOf("asc" to (if (key == "name") "A to Z" else if (key == "size") "Smallest first" else "Oldest first"), "desc" to (if (key == "name") "Z to A" else if (key == "size") "Largest first" else "Newest first")),
            if (asc) "asc" else "desc",
        ) { asc = it == "asc" }
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = {
                vm.settings.update { if (forFolders) it.copy(folderSortKey = key, folderSortAsc = asc) else it.copy(imageSortKey = key, imageSortAsc = asc) }
                onDismiss()
            },
            modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp),
        ) { Text("Apply", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
    }
}
