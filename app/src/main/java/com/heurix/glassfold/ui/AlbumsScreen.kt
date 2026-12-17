package com.heurix.glassfold.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.heurix.glassfold.data.Album
import kotlinx.coroutines.launch

/** The home screen: every album as a glass folder, one fanned open at a time. */
@Composable
fun AlbumsScreen(
    albums: List<Album>,
    locked: Set<Long>,
    banner: (@Composable () -> Unit)?,
    onOpenAlbum: (Album) -> Unit,
    onOpenItem: (Album, Int) -> Unit,
    onAdd: (Album) -> Unit,
    onToggleLock: (Album) -> Unit,
    onNewAlbum: () -> Unit,
) {
    var openId by remember { mutableStateOf<Long?>(null) }
    var menuFor by remember { mutableStateOf<Long?>(null) }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val total = albums.sumOf { it.items.size }

    // A folder that was locked while fanned closes itself.
    LaunchedEffect(locked) { if (openId in locked) openId = null }

    Box(
        Modifier.fillMaxSize()
            .clickable(remember { MutableInteractionSource() }, null) { openId = null }
    ) {
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = top + 14.dp, bottom = bottom + 40.dp),
            verticalArrangement = Arrangement.spacedBy(30.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "header") {
                Column(Modifier.widthIn(max = 520.dp).fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Albums", style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 32.sp, color = Ink, letterSpacing = (-0.6).sp))
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "${albums.size} ${if (albums.size == 1) "album" else "albums"} · $total items",
                                style = TextStyle(fontFamily = Mono, fontSize = 12.sp, color = Muted),
                            )
                        }
                        GlossButton(44.dp, ButtonStyle.Dark, onClick = onNewAlbum) {
                            Icon(Icons.Rounded.Add, "New album", tint = Color.White, modifier = Modifier.size(24.dp))
                        }
                    }
                    banner?.let { Spacer(Modifier.height(14.dp)); it() }
                    // Room for the first folder's photos to fan up.
                    Spacer(Modifier.height(96.dp))
                }
            }
            if (albums.isEmpty()) {
                item(key = "empty") {
                    Text(
                        "No photos yet. Tap + to make an album.",
                        style = TextStyle(fontFamily = Sans, fontSize = 15.sp, color = Muted),
                        modifier = Modifier.padding(top = 40.dp),
                    )
                }
            }
            itemsIndexed(albums, key = { _, a -> a.id }) { index, album ->
                val isLocked = album.id in locked
                Box(Modifier.widthIn(max = 520.dp).fillMaxWidth()) {
                    AlbumFolder(
                        album = album,
                        open = openId == album.id,
                        locked = isLocked,
                        onTap = {
                            if (isLocked) onOpenAlbum(album)
                            else if (openId == album.id) onOpenAlbum(album)
                            else {
                                openId = album.id
                                // Bring the fanned folder fully into view.
                                scope.launch { list.animateScrollToItem(index + 1, -260) }
                            }
                        },
                        onOpenAlbum = { onOpenAlbum(album) },
                        onCard = { k -> onOpenItem(album, k) },
                        onButton = {
                            when {
                                isLocked -> onToggleLock(album)
                                album.isCamera -> onAdd(album)
                                else -> onToggleLock(album)
                            }
                        },
                        onLongPress = { menuFor = album.id },
                    )
                    DropdownMenu(
                        expanded = menuFor == album.id,
                        onDismissRequest = { menuFor = null },
                        modifier = Modifier.align(Alignment.BottomEnd),
                    ) {
                        if (!isLocked) {
                            DropdownMenuItem(text = { MenuText("Open") }, onClick = { menuFor = null; onOpenAlbum(album) })
                            DropdownMenuItem(text = { MenuText("Add photos") }, onClick = { menuFor = null; onAdd(album) })
                        }
                        DropdownMenuItem(
                            text = { MenuText(if (isLocked) "Unlock album" else "Lock album") },
                            onClick = { menuFor = null; onToggleLock(album) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuText(s: String) = Text(s, style = TextStyle(fontFamily = Sans, fontSize = 15.sp, color = Ink))
