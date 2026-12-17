package com.heurix.glassfold.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.heurix.glassfold.data.Album

/** One album: a fixed bar with its name on top, and its photos in a grid underneath. */
@Composable
fun AlbumScreen(album: Album, onBack: () -> Unit, onAdd: () -> Unit, onOpen: (Int) -> Unit) {
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val ctx = LocalContext.current
    val cover = album.items.firstOrNull()
    val videos = album.items.count { it.isVideo }
    val photos = album.items.size - videos

    Column(Modifier.fillMaxSize().background(Paper)) {
        // ---------- fixed title bar: stays put while the grid scrolls ----------
        Box(
            Modifier.fillMaxWidth()
                .shadow(6.dp, RectangleShape, clip = false, ambientColor = Color(0x22000000), spotColor = Color(0x33000000))
                .background(Paper)
                .zIndex(1f),
        ) {
            BlurredImage(cover?.uri, Modifier.matchParentSize().graphicsLayer { alpha = 0.35f }, scale = 1.5f, saturation = 1.4f)
            Box(Modifier.matchParentSize().background(Paper.copy(alpha = 0.72f)))
            Row(
                Modifier.fillMaxWidth().padding(top = top + 8.dp, start = 12.dp, end = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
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
                        countLine(photos, videos), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = Ink.copy(alpha = 0.68f)),
                    )
                }
                Spacer(Modifier.width(10.dp))
                GlossButton(46.dp, ButtonStyle.Dark, onClick = onAdd) {
                    Icon(Icons.Rounded.Add, "Add photos", tint = Color.White, modifier = Modifier.size(24.dp))
                }
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(108.dp),
            contentPadding = PaddingValues(top = 3.dp, bottom = bottom + 24.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.fillMaxWidth().weight(1f),
        ) {
            itemsIndexed(album.items, key = { _, m -> m.id }) { i, item ->
                Box(Modifier.aspectRatio(1f).background(PaperLo).clickable { onOpen(i) }) {
                    val req = remember(item.uri) {
                        ImageRequest.Builder(ctx).data(item.uri).size(360).crossfade(150).build()
                    }
                    AsyncImage(req, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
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
                }
            }
        }
    }
}

private fun countLine(photos: Int, videos: Int): String {
    fun n(k: Int, one: String) = "$k $one${if (k == 1) "" else "s"}"
    return when {
        photos + videos == 0 -> "Empty"
        videos == 0 -> n(photos, "photo")
        photos == 0 -> n(videos, "video")
        else -> "${n(photos, "photo")} · ${n(videos, "video")}"
    }
}
