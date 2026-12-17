package com.heurix.glassfold.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.heurix.glassfold.data.Album
import com.heurix.glassfold.data.AlbumKind
import com.heurix.glassfold.data.MediaItem

/** What can be done to a set of chosen photos. */
class SelectionActions(
    val share: (List<MediaItem>) -> Unit,
    val move: (List<MediaItem>) -> Unit,
    val favourite: (List<MediaItem>, Boolean) -> Unit,
    val delete: (List<MediaItem>) -> Unit,
    val restore: (List<MediaItem>) -> Unit,
    val deleteForever: (List<MediaItem>) -> Unit,
)

/** One album: a fixed bar with its name on top and its photos in a grid. Long-press a photo to pick several. */
@Composable
fun AlbumScreen(
    album: Album,
    favourites: Set<Long>,
    onBack: () -> Unit,
    onAdd: (() -> Unit)?,
    onOpen: (Int) -> Unit,
    actions: SelectionActions,
) {
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val cover = album.items.firstOrNull()
    val videos = album.items.count { it.isVideo }
    val photos = album.items.size - videos
    val bin = album.kind == AlbumKind.Bin

    var selected by remember(album.id) { mutableStateOf(emptySet<Long>()) }
    val selecting = selected.isNotEmpty()
    // Drop anything that is no longer in the album (deleted or moved).
    LaunchedEffect(album.items) {
        val ids = album.items.mapTo(HashSet()) { it.id }
        selected = selected.filterTo(HashSet()) { it in ids }
    }
    BackHandler(enabled = selecting) { selected = emptySet() }
    fun chosen() = album.items.filter { it.id in selected }

    Column(Modifier.fillMaxSize().background(Paper)) {
        // ---------- fixed title bar ----------
        Box(
            Modifier.fillMaxWidth()
                .shadow(6.dp, RectangleShape, clip = false, ambientColor = Color(0x22000000), spotColor = Color(0x33000000))
                .background(Paper)
                .zIndex(1f),
        ) {
            if (!selecting) {
                BlurredImage(cover?.uri, Modifier.matchParentSize().graphicsLayer { alpha = 0.35f }, scale = 1.5f, saturation = 1.4f)
                Box(Modifier.matchParentSize().background(Paper.copy(alpha = 0.72f)))
            }
            Row(
                Modifier.fillMaxWidth().padding(top = top + 8.dp, start = 12.dp, end = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (selecting) {
                    GlossButton(46.dp, ButtonStyle.Light, onClick = { selected = emptySet() }) {
                        Icon(Icons.Rounded.Close, "Stop choosing", tint = Ink, modifier = Modifier.size(24.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Text(
                        "${selected.size} selected", modifier = Modifier.weight(1f),
                        style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, color = Ink),
                    )
                    GlossButton(46.dp, ButtonStyle.Light, onClick = {
                        selected = if (selected.size == album.items.size) emptySet() else album.items.mapTo(HashSet()) { it.id }
                    }) {
                        Icon(Icons.Rounded.SelectAll, "Select all", tint = Ink, modifier = Modifier.size(24.dp))
                    }
                } else {
                    GlossButton(46.dp, ButtonStyle.Light, onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back to albums", tint = Ink, modifier = Modifier.size(24.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            album.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, color = Ink, letterSpacing = (-0.3).sp),
                        )
                        Text(
                            when {
                                bin -> "${countLine(photos, videos)} · removed for good after 30 days"
                                album.partial -> "${countText(album.count)} · loading…"
                                album.hint != null -> "${countLine(photos, videos)} · ${album.hint}"
                                else -> countLine(photos, videos)
                            },
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = Ink.copy(alpha = 0.68f)),
                        )
                    }
                    if (onAdd != null) {
                        Spacer(Modifier.width(10.dp))
                        GlossButton(46.dp, ButtonStyle.Dark, onClick = onAdd) {
                            Icon(Icons.Rounded.Add, "Add photos", tint = Color.White, modifier = Modifier.size(24.dp))
                        }
                    }
                }
            }
        }

        Box(Modifier.fillMaxWidth().weight(1f)) {
            PhotoGrid(
                album = album,
                selected = selected,
                favourites = favourites,
                bottom = if (selecting) 90.dp else bottom,
                onTap = { i ->
                    val id = album.items[i].id
                    if (selecting) selected = if (id in selected) selected - id else selected + id
                    else onOpen(i)
                },
                onLongPress = { i -> selected = selected + album.items[i].id },
                modifier = Modifier.fillMaxSize(),
            )

            // ---------- actions for the chosen photos ----------
            androidx.compose.animation.AnimatedVisibility(
                selecting,
                enter = slideInVertically { it }, exit = slideOutVertically { it },
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                Row(
                    Modifier.fillMaxWidth().background(Color(0xF7141416))
                        .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = bottom + 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    if (bin) {
                        BarButton("Restore", Icons.Rounded.RestoreFromTrash, Color.White, Modifier.weight(1f)) { actions.restore(chosen()) }
                        BarButton("Delete for good", Icons.Rounded.DeleteForever, Danger, Modifier.weight(1f)) { actions.deleteForever(chosen()) }
                    } else {
                        val allFav = selected.isNotEmpty() && selected.all { it in favourites }
                        BarButton("Share", Icons.Rounded.Share, Color.White, Modifier.weight(1f)) { actions.share(chosen()) }
                        BarButton(
                            if (allFav) "Unfavourite" else "Favourite",
                            if (allFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            Color.White, Modifier.weight(1f),
                        ) { actions.favourite(chosen(), !allFav) }
                        BarButton("Move", Icons.Rounded.DriveFileMove, Color.White, Modifier.weight(1f)) { actions.move(chosen()) }
                        BarButton("Delete", Icons.Rounded.DeleteOutline, Danger, Modifier.weight(1f)) { actions.delete(chosen()) }
                    }
                }
            }
        }
    }
}

val Danger = Color(0xFFFF6B61)

/** A big labelled button for the dark action bars. */
@Composable
fun BarButton(label: String, icon: ImageVector, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(26.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, maxLines = 1, style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = tint))
    }
}

/** Square thumbnails. Shows ticks while choosing and a small heart on favourites. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PhotoGrid(
    album: Album,
    selected: Set<Long>,
    bottom: Dp,
    onTap: (Int) -> Unit,
    onLongPress: (Int) -> Unit,
    modifier: Modifier = Modifier,
    favourites: Set<Long> = emptySet(),
) {
    val ctx = LocalContext.current
    val selecting = selected.isNotEmpty()
    LazyVerticalGrid(
        columns = GridCells.Adaptive(108.dp),
        contentPadding = PaddingValues(top = 3.dp, bottom = bottom + 24.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
        modifier = modifier,
    ) {
        itemsIndexed(album.items, key = { _, m -> m.id }) { i, item ->
            val isSel = item.id in selected
            Box(
                Modifier.aspectRatio(1f).background(PaperLo)
                    .combinedClickable(onClick = { onTap(i) }, onLongClick = { onLongPress(i) }),
            ) {
                val req = remember(item.uri) {
                    ImageRequest.Builder(ctx).data(item.uri).size(360).crossfade(150).build()
                }
                AsyncImage(
                    req, null, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        val k = if (isSel) 0.86f else 1f
                        scaleX = k; scaleY = k
                    }.clip(RoundedCornerShape(if (isSel) 10.dp else 0.dp)),
                )
                if (item.isVideo) {
                    Row(
                        Modifier.align(Alignment.BottomEnd).padding(6.dp)
                            .clip(RoundedCornerShape(8.dp)).background(Color(0xB3000000))
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(2.dp))
                        Text(duration(item.durationMs), style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = Color.White))
                    }
                }
                if (item.id in favourites) {
                    Icon(
                        Icons.Rounded.Favorite, "Favourite", tint = Color.White,
                        modifier = Modifier.align(Alignment.BottomStart).padding(6.dp).size(18.dp)
                            .graphicsLayer { shadowElevation = 4f; shape = CircleShape },
                    )
                }
                if (selecting) {
                    Box(
                        Modifier.align(Alignment.TopStart).padding(7.dp).size(24.dp).clip(CircleShape)
                            .background(if (isSel) Color(0xFF2F6BFF) else Color(0x55000000))
                            .border(2.dp, Color.White, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isSel) Icon(Icons.Rounded.Check, "Selected", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

fun countLine(photos: Int, videos: Int): String {
    fun n(k: Int, one: String) = "$k $one${if (k == 1) "" else "s"}"
    return when {
        photos + videos == 0 -> "Empty"
        videos == 0 -> n(photos, "photo")
        photos == 0 -> n(videos, "video")
        else -> "${n(photos, "photo")} · ${n(videos, "video")}"
    }
}
