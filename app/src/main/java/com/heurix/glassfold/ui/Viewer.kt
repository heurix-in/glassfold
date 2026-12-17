package com.heurix.glassfold.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.foundation.layout.width
import com.heurix.glassfold.data.AlbumKind
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.heurix.glassfold.data.Album
import com.heurix.glassfold.data.MediaItem
import kotlinx.coroutines.launch

/** What the viewer's buttons do. */
class ViewerActions(
    val share: (MediaItem) -> Unit,
    val delete: (MediaItem) -> Unit,
    val favourite: (MediaItem, Boolean) -> Unit,
    val edit: (MediaItem) -> Unit,
    val rotate: (MediaItem) -> Unit,
    val setAs: (MediaItem) -> Unit,
    val restore: (MediaItem) -> Unit,
    val deleteForever: (MediaItem) -> Unit,
    val canRotate: (MediaItem) -> Boolean,
)

/** Full-screen photos: swipe between them, pinch or double-tap to zoom, tap to hide the bars. */
@Composable
fun Viewer(
    album: Album,
    start: Int,
    favourites: Set<Long>,
    onBack: () -> Unit,
    actions: ViewerActions,
    onTrim: (MediaItem) -> Unit = {},
) {
    val items = album.items
    val pager = rememberPagerState(initialPage = start.coerceIn(0, (items.size - 1).coerceAtLeast(0))) { items.size }
    var chrome by remember { mutableStateOf(true) }
    var zoomed by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf<MediaItem?>(null) }
    var playing by remember { mutableStateOf<MediaItem?>(null) }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bin = album.kind == AlbumKind.Bin

    BackHandler(enabled = playing != null || details != null) {
        if (playing != null) playing = null else details = null
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF0D0D0F))) {
        HorizontalPager(
            state = pager,
            userScrollEnabled = !zoomed,
            beyondViewportPageCount = 1,
            key = { items[it].id },
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val item = items[page]
            ZoomablePage(
                item = item,
                active = page == pager.currentPage,
                onTap = { chrome = !chrome },
                onZoomChange = { if (page == pager.currentPage) zoomed = it },
                onPlay = { playing = item },
            )
        }

        val current = items.getOrNull(pager.currentPage)
        AnimatedVisibility(chrome, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopCenter)) {
            Row(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent)))
                    .padding(top = top + 8.dp, start = 14.dp, end = 14.dp, bottom = 26.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlossButton(46.dp, ButtonStyle.Dark, onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(24.dp))
                }
                Spacer(Modifier.size(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(current?.let { cardTitle(it) } ?: "", style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = Color.White))
                    Text(
                        current?.let { if (bin) daysLeft(it) else cardMeta(it) } ?: "",
                        style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = Color.White.copy(alpha = 0.78f)),
                    )
                }
                Text(
                    "${pager.currentPage + 1} / ${items.size}",
                    style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = Color.White.copy(alpha = 0.85f)),
                )
            }
        }
        AnimatedVisibility(chrome, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomCenter)) {
            Row(
                Modifier.fillMaxWidth()
                    .background(Color(0xF0141416))
                    .padding(start = 6.dp, end = 6.dp, top = 8.dp, bottom = bottom + 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                if (current == null) return@Row
                if (bin) {
                    BarButton("Restore", Icons.Rounded.RestoreFromTrash, Color.White, Modifier.weight(1f)) { actions.restore(current) }
                    BarButton("Details", Icons.Outlined.Info, Color.White, Modifier.weight(1f)) { details = current }
                    BarButton("Delete for good", Icons.Rounded.DeleteForever, Danger, Modifier.weight(1f)) { actions.deleteForever(current) }
                } else {
                    val fav = current.id in favourites
                    BarButton(
                        "Favourite",
                        if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        if (fav) Color(0xFFFF7A90) else Color.White, Modifier.weight(1f),
                    ) { actions.favourite(current, !fav) }
                    BarButton("Share", Icons.Rounded.Share, Color.White, Modifier.weight(1f)) { actions.share(current) }
                    BarButton(if (current.isVideo) "Trim" else "Edit", if (current.isVideo) Icons.Rounded.ContentCut else Icons.Rounded.Edit, Color.White, Modifier.weight(1f)) { actions.edit(current) }
                    BarButton("Delete", Icons.Rounded.DeleteOutline, Danger, Modifier.weight(1f)) { actions.delete(current) }
                    Box(Modifier.weight(1f)) {
                        BarButton("More", Icons.Rounded.MoreHoriz, Color.White, Modifier.fillMaxWidth()) { more = true }
                        DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                            if (actions.canRotate(current)) DropdownMenuItem(
                                text = { MenuLine("Rotate") },
                                leadingIcon = { Icon(Icons.Rounded.RotateRight, null) },
                                onClick = { more = false; actions.rotate(current) },
                            )
                            if (!current.isVideo) DropdownMenuItem(
                                text = { MenuLine("Set as wallpaper") },
                                leadingIcon = { Icon(Icons.Rounded.Wallpaper, null) },
                                onClick = { more = false; actions.setAs(current) },
                            )
                            DropdownMenuItem(
                                text = { MenuLine("Details") },
                                leadingIcon = { Icon(Icons.Outlined.Info, null) },
                                onClick = { more = false; details = current },
                            )
                        }
                    }
                }
            }
        }

        Sheet(visible = details != null, onDismiss = { details = null }) {
            details?.let { DetailsList(it, bin) }
        }

        playing?.let { v ->
            VideoPlayer(v, onClose = { playing = null }, onTrim = if (bin) null else ({ playing = null; onTrim(v) }))
        }
    }
}

@Composable
private fun MenuLine(s: String) = Text(s, style = TextStyle(fontFamily = Sans, fontSize = 16.sp, color = Ink))

fun daysLeft(item: MediaItem): String {
    if (item.expiresMs <= 0) return "In the recycle bin"
    val d = ((item.expiresMs - System.currentTimeMillis()) / 86_400_000L).coerceAtLeast(0)
    return if (d <= 1) "Removed for good within a day" else "Removed for good in $d days"
}

@Composable
private fun DetailsList(item: MediaItem, bin: Boolean) {
    Text("Details", style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 21.sp, color = Ink))
    Spacer(Modifier.height(14.dp))
    val rows = buildList {
        add("Name" to item.name)
        add("Taken" to fullStamp(item))
        add("Type" to extOf(item) + if (item.isVideo) " video" else " photo")
        add("Size" to sizeText(item.size))
        if (item.width > 0 && item.height > 0) add("Resolution" to "${item.width} × ${item.height}")
        if (item.isVideo && item.durationMs > 0) add("Length" to duration(item.durationMs))
        item.relativePath?.let { add("Folder" to it.trimEnd('/')) }
        if (bin) add("Bin" to daysLeft(item))
    }
    rows.forEach { (k, v) ->
        Row(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
            Text(k, style = TextStyle(fontFamily = Sans, fontSize = 15.sp, color = Ink.copy(alpha = 0.6f)), modifier = Modifier.width(96.dp))
            Text(v, style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = Ink), modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun ZoomablePage(
    item: MediaItem,
    active: Boolean,
    onTap: () -> Unit,
    onZoomChange: (Boolean) -> Unit,
    onPlay: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val scale = remember { Animatable(1f) }
    val pan = remember { Animatable(Offset.Zero, Offset.VectorConverter) }

    // Leaving a page resets its zoom.
    LaunchedEffect(active) {
        if (!active) { scale.snapTo(1f); pan.snapTo(Offset.Zero) }
    }

    Box(
        Modifier.fillMaxSize()
            .pointerInput(item.id) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { at ->
                        scope.launch {
                            if (scale.value > 1.05f) {
                                launch { scale.animateTo(1f, spring(0.8f, 400f)) }
                                pan.animateTo(Offset.Zero, spring(0.8f, 400f))
                                onZoomChange(false)
                            } else {
                                val target = 2.5f
                                val c = Offset(size.width / 2f, size.height / 2f)
                                launch { scale.animateTo(target, spring(0.8f, 400f)) }
                                pan.animateTo((c - at) * (target - 1f), spring(0.8f, 400f))
                                onZoomChange(true)
                            }
                        }
                    },
                )
            }
            .pointerInput(item.id) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val multi = event.changes.size > 1
                        if (multi || scale.value > 1.01f) {
                            val z = event.calculateZoom()
                            val p = event.calculatePan()
                            val next = (scale.value * z).coerceIn(1f, 5f)
                            val maxX = size.width * (next - 1f) / 2f
                            val maxY = size.height * (next - 1f) / 2f
                            val np = Offset(
                                (pan.value.x + p.x).coerceIn(-maxX, maxX),
                                (pan.value.y + p.y).coerceIn(-maxY, maxY),
                            )
                            scope.launch { scale.snapTo(next); pan.snapTo(np) }
                            onZoomChange(next > 1.01f)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                    if (scale.value < 1.01f) scope.launch { pan.animateTo(Offset.Zero) }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val req = remember(item.uri) { ImageRequest.Builder(ctx).data(item.uri).size(2400).crossfade(200).build() }
        AsyncImage(
            req, null, contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale.value; scaleY = scale.value
                translationX = pan.value.x; translationY = pan.value.y
            },
        )
        if (item.isVideo) {
            GlossButton(68.dp, ButtonStyle.Light, onClick = onPlay, modifier = Modifier.clip(CircleShape)) {
                Icon(Icons.Rounded.PlayArrow, "Play video", tint = Ink, modifier = Modifier.size(36.dp))
            }
        }
    }
}
