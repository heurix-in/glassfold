package com.heurix.glassfold.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.heurix.glassfold.data.Album
import com.heurix.glassfold.data.AlbumKind
import com.heurix.glassfold.data.SortBy
import kotlinx.coroutines.launch

/** Puts albums in the order the person chose: pinned first, then by the sort, recycle bin last. */
fun arrangeAlbums(all: List<Album>, hidden: Set<Long>, pinned: Set<Long>, sort: SortBy): List<Album> {
    val shown = all.filter { it.id !in hidden && it.kind != AlbumKind.Search }
    val bin = shown.filter { it.kind == AlbumKind.Bin }
    val rest = shown.filter { it.kind != AlbumKind.Bin }
    val sorted = when (sort) {
        SortBy.Default -> rest.sortedWith(
            compareByDescending<Album> { it.isCamera }
                .thenByDescending { it.kind == AlbumKind.Favourites }
                .thenByDescending { it.newestMs }
        )
        SortBy.Name -> rest.sortedBy { it.name.lowercase() }
        SortBy.Date -> rest.sortedByDescending { it.newestMs }
        SortBy.Size -> rest.sortedByDescending { it.bytes }
    }
    val (top, other) = sorted.partition { it.id in pinned }
    return top + other + bin
}

/** The home screen: albums as glass folders, two to a row on a phone, one fanned open at a time. */
@Composable
fun AlbumsScreen(
    albums: List<Album>,
    total: Int,
    locked: Set<Long>,
    pinned: Set<Long>,
    banner: (@Composable () -> Unit)?,
    query: String,
    onQuery: (String) -> Unit,
    results: Album?,
    onOpenAlbum: (Album) -> Unit,
    onOpenItem: (Album, Int) -> Unit,
    onAdd: (Album) -> Unit,
    onToggleLock: (Album) -> Unit,
    onTogglePin: (Album) -> Unit,
    onHide: (Album) -> Unit,
    onNewAlbum: () -> Unit,
    onSettings: () -> Unit,
) {
    var openId by remember { mutableStateOf<Long?>(null) }
    var menuFor by remember { mutableStateOf<Long?>(null) }
    var searching by remember { mutableStateOf(query.isNotEmpty()) }
    val list = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    LaunchedEffect(list) {
        androidx.compose.runtime.snapshotFlow { list.isScrollInProgress }.collect { com.heurix.glassfold.ScrollGate.busy.value = it }
    }

    // A folder that was locked while fanned closes itself.
    LaunchedEffect(locked) { if (openId in locked) openId = null }

    Column(Modifier.fillMaxSize()) {
        // ---------- header ----------
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = top + 14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Albums", style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 30.sp, color = Ink, letterSpacing = (-0.6).sp))
                    Text(
                        "${albums.size} ${if (albums.size == 1) "album" else "albums"} · ${"%,d".format(total)} items",
                        style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = Ink.copy(alpha = 0.6f)),
                    )
                }
                GlossButton(44.dp, ButtonStyle.Light, onClick = {
                    if (searching) { searching = false; onQuery("") } else searching = true
                }) {
                    Icon(if (searching) Icons.Rounded.Close else Icons.Rounded.Search, if (searching) "Close search" else "Search", tint = Ink, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(10.dp))
                GlossButton(44.dp, ButtonStyle.Light, onClick = onSettings) {
                    Icon(Icons.Rounded.Tune, "Sort and hidden albums", tint = Ink, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(10.dp))
                GlossButton(44.dp, ButtonStyle.Dark, onClick = onNewAlbum) {
                    Icon(Icons.Rounded.Add, "New album", tint = Color.White, modifier = Modifier.size(24.dp))
                }
            }
            if (searching) {
                Spacer(Modifier.height(12.dp))
                SearchField(query, onQuery)
            }
            banner?.let { Spacer(Modifier.height(12.dp)); it() }
        }

        if (searching && query.isNotBlank()) {
            SearchResults(results, bottom, onOpenItem)
            return@Column
        }

        BoxWithConstraints(
            Modifier.fillMaxWidth().weight(1f)
                .clickable(remember { MutableInteractionSource() }, null) { openId = null }
        ) {
            // Same sum the grid does for Adaptive(156.dp): measured once here, not inside every folder.
            val avail = maxWidth - 32.dp
            val cols = ((avail + 14.dp) / (156.dp + 14.dp)).toInt().coerceAtLeast(1)
            val cell = (avail - 14.dp * (cols - 1)) / cols
            LazyVerticalGrid(
                columns = GridCells.Adaptive(156.dp),
                state = list,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 30.dp, bottom = bottom + 40.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (albums.isEmpty()) {
                    item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            "No photos yet. Tap + to make an album.",
                            style = TextStyle(fontFamily = Sans, fontSize = 15.sp, color = Ink.copy(alpha = 0.6f)),
                            modifier = Modifier.padding(top = 40.dp),
                        )
                    }
                }
                itemsIndexed(albums, key = { _, a -> a.id }, contentType = { _, _ -> "folder" }) { index, album ->
                    val isLocked = album.id in locked
                    val isBin = album.kind == AlbumKind.Bin
                    Box(Modifier.fillMaxWidth().zIndex(if (openId == album.id) 1f else 0f)) {
                        AlbumFolder(
                            album = album,
                            open = openId == album.id,
                            locked = isLocked,
                            pinned = album.id in pinned,
                            showButton = !isBin,
                            onTap = {
                                if (isLocked) onOpenAlbum(album)
                                else if (openId == album.id) onOpenAlbum(album)
                                else {
                                    openId = album.id
                                    scope.launch {
                                        val info = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == album.id }
                                        if (info == null || info.offset.y < 40) list.animateScrollToItem(index, -60)
                                    }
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
                            width = cell,
                        )
                        DropdownMenu(
                            expanded = menuFor == album.id,
                            onDismissRequest = { menuFor = null },
                            modifier = Modifier.align(Alignment.BottomEnd),
                        ) {
                            DropdownMenuItem(text = { MenuText("Open") }, onClick = { menuFor = null; onOpenAlbum(album) })
                            if (!isLocked && album.kind == AlbumKind.Folder) {
                                DropdownMenuItem(text = { MenuText("Add photos") }, onClick = { menuFor = null; onAdd(album) })
                            }
                            if (!isBin) {
                                DropdownMenuItem(
                                    text = { MenuText(if (album.id in pinned) "Unpin" else "Pin to top") },
                                    onClick = { menuFor = null; onTogglePin(album) },
                                )
                                DropdownMenuItem(text = { MenuText("Hide album") }, onClick = { menuFor = null; onHide(album) })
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
    }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, null, tint = Ink.copy(alpha = 0.55f), modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) Text(
                "File name or date, like 17 Dec or 2026",
                style = TextStyle(fontFamily = Sans, fontSize = 16.sp, color = Ink.copy(alpha = 0.45f)),
            )
            BasicTextField(
                value = query,
                onValueChange = onQuery,
                singleLine = true,
                textStyle = TextStyle(fontFamily = Sans, fontSize = 16.sp, color = Ink),
                cursorBrush = SolidColor(Ink),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        }
    }
}

@Composable
private fun SearchResults(results: Album?, bottom: androidx.compose.ui.unit.Dp, onOpenItem: (Album, Int) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Text(
            when {
                results == null -> "Searching…"
                results.items.isEmpty() -> "Nothing matches"
                else -> "${results.items.size} found"
            },
            style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = Ink.copy(alpha = 0.65f)),
            modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 8.dp),
        )
        if (results != null) PhotoGrid(
            album = results,
            selected = emptySet(),
            bottom = bottom,
            onTap = { i -> onOpenItem(results, i) },
            onLongPress = { i -> onOpenItem(results, i) },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun MenuText(s: String) = Text(s, style = TextStyle(fontFamily = Sans, fontSize = 16.sp, color = Ink))
