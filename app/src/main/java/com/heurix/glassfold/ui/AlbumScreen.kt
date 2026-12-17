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
import androidx.compose.foundation.lazy.grid.GridItemSpan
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

/** One album as a grid of photos under a blurred header made from its cover. */
@Composable
fun AlbumScreen(album: Album, onBack: () -> Unit, onAdd: () -> Unit, onOpen: (Int) -> Unit) {
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val ctx = LocalContext.current
    val cover = album.items.firstOrNull()

    LazyVerticalGrid(
        columns = GridCells.Adaptive(112.dp),
        contentPadding = PaddingValues(bottom = bottom + 24.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "head") {
            Box(Modifier.fillMaxWidth().height(top + 210.dp).clip(RoundedCornerShape(bottomStart = 30.dp, bottomEnd = 30.dp))) {
                BlurredImage(cover?.uri, Modifier.fillMaxSize(), scale = 1.5f, saturation = 1.6f)
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.15f), Color.White.copy(alpha = 0.55f)))
                    )
                )
                Row(
                    Modifier.padding(top = top + 10.dp, start = 16.dp, end = 16.dp).fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlossButton(42.dp, ButtonStyle.Light, onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Ink, modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    GlossButton(42.dp, ButtonStyle.Dark, onClick = onAdd) {
                        Icon(Icons.Rounded.Add, "Add photos", tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                }
                Column(Modifier.align(Alignment.BottomStart).padding(start = 22.dp, end = 22.dp, bottom = 22.dp)) {
                    Text(
                        album.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 30.sp, color = Ink, letterSpacing = (-0.5).sp),
                    )
                    Text(
                        "${album.items.size} items" + (cover?.let { " · latest ${shortDate(it.dateMs)}" } ?: ""),
                        style = TextStyle(fontFamily = Mono, fontSize = 12.sp, color = Ink.copy(alpha = 0.6f)),
                    )
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }, key = "gap") { Spacer(Modifier.height(6.dp)) }
        itemsIndexed(album.items, key = { _, m -> m.id }) { i, item ->
            Box(Modifier.aspectRatio(1f).background(PaperLo).clickable { onOpen(i) }) {
                val req = remember(item.uri) {
                    ImageRequest.Builder(ctx).data(item.uri).size(360).crossfade(150).build()
                }
                AsyncImage(req, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                if (item.isVideo) {
                    Row(
                        Modifier.align(Alignment.BottomEnd).padding(6.dp)
                            .clip(RoundedCornerShape(8.dp)).background(Color(0x99000000))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(12.dp))
                        Spacer(Modifier.width(2.dp))
                        Text(duration(item.durationMs), style = TextStyle(fontFamily = Mono, fontSize = 10.sp, color = Color.White))
                    }
                }
            }
        }
    }
}
