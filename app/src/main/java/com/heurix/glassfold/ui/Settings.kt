package com.heurix.glassfold.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.heurix.glassfold.data.Album
import com.heurix.glassfold.data.SortBy

private val rowText = TextStyle(fontFamily = Sans, fontSize = 16.sp, color = Ink)
private val groupText = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Ink.copy(alpha = 0.6f), letterSpacing = 0.4.sp)

/** Sort order and the list of hidden albums. */
@Composable
fun ColumnScope.SettingsSheet(
    look: com.heurix.glassfold.data.FolderLook,
    onLook: (com.heurix.glassfold.data.FolderLook) -> Unit,
    sort: SortBy,
    onSort: (SortBy) -> Unit,
    hidden: List<Album>,
    onUnhide: (Album) -> Unit,
    onOpen: (Album) -> Unit,
) {
    SheetTitle("Albums", "Look, sort order and hidden albums")
    Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
        Text("LOOK", style = groupText)
        Spacer(Modifier.height(6.dp))
        com.heurix.glassfold.data.FolderLook.entries.forEach { l ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { onLook(l) }
                    .padding(horizontal = 6.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(l.label, style = rowText.copy(fontWeight = FontWeight.Medium))
                    Text(l.note, style = TextStyle(fontFamily = Sans, fontSize = 13.sp, color = Ink.copy(alpha = 0.6f)))
                }
                Spacer(Modifier.width(12.dp))
                if (l == look) Icon(Icons.Rounded.Check, "Chosen", tint = Ink, modifier = Modifier.size(22.dp))
                else Spacer(Modifier.size(22.dp))
            }
        }
        Spacer(Modifier.height(18.dp))
        Text("SORT ALBUMS BY", style = groupText)
        Spacer(Modifier.height(6.dp))
        SortBy.entries.forEach { s ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { onSort(s) }
                    .padding(horizontal = 6.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(s.label, style = rowText, modifier = Modifier.weight(1f))
                if (s == sort) Icon(Icons.Rounded.Check, "Chosen", tint = Ink, modifier = Modifier.size(22.dp))
            }
        }
        Text(
            "Pinned albums always stay at the top, and the recycle bin at the end.",
            style = TextStyle(fontFamily = Sans, fontSize = 13.sp, color = Ink.copy(alpha = 0.6f)),
            modifier = Modifier.padding(horizontal = 6.dp),
        )

        Spacer(Modifier.height(22.dp))
        Text("HIDDEN ALBUMS", style = groupText)
        Spacer(Modifier.height(6.dp))
        if (hidden.isEmpty()) {
            Text(
                "None. Long-press an album and choose Hide album to keep it off the home screen.",
                style = TextStyle(fontFamily = Sans, fontSize = 14.sp, color = Ink.copy(alpha = 0.6f)),
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
            )
        }
        hidden.forEach { a ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { onOpen(a) }
                    .padding(start = 6.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(a.name, style = rowText.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(countText(a.count), style = TextStyle(fontFamily = Sans, fontSize = 13.sp, color = Ink.copy(alpha = 0.6f)))
                }
                GlossButton(38.dp, ButtonStyle.Light, onClick = { onUnhide(a) }) {
                    Text("Show", style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = Ink), modifier = Modifier.padding(horizontal = 14.dp))
                }
            }
        }
    }
}

/** Pick the album to move the chosen photos into, or name a new one. */
@Composable
fun ColumnScope.MoveSheet(count: Int, targets: List<Album>, onPick: (path: String, name: String) -> Unit) {
    var newName by remember { mutableStateOf("") }
    SheetTitle("Move $count ${if (count == 1) "item" else "items"}", "Choose an album, or type a new name")
    Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
        targets.forEach { a ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .clickable { onPick(a.relativePath ?: com.heurix.glassfold.data.MediaRepo.folderFor(a.name), a.name) }
                    .padding(horizontal = 6.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFFE9E7E3)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Folder, null, tint = Ink.copy(alpha = 0.7f), modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(12.dp))
                Text(a.name, style = rowText, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("%,d".format(a.count), style = TextStyle(fontFamily = Sans, fontSize = 14.sp, color = Ink.copy(alpha = 0.55f)))
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(
            value = newName,
            onValueChange = { newName = it.take(40) },
            singleLine = true,
            textStyle = rowText,
            cursorBrush = SolidColor(Ink),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = {
                if (newName.isNotBlank()) onPick(com.heurix.glassfold.data.MediaRepo.folderFor(newName), newName.trim())
            }),
            modifier = Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(14.dp)).background(Color.White)
                .border(1.dp, Color(0x1A000000), RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 13.dp),
            decorationBox = { inner ->
                if (newName.isEmpty()) Text("New album name", style = rowText.copy(color = Ink.copy(alpha = 0.4f)))
                inner()
            },
        )
        Spacer(Modifier.width(10.dp))
        GlossButton(48.dp, ButtonStyle.Dark, onClick = {
            if (newName.isNotBlank()) onPick(com.heurix.glassfold.data.MediaRepo.folderFor(newName), newName.trim())
        }) {
            Text("Move", style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = Color.White), modifier = Modifier.padding(horizontal = 16.dp))
        }
    }
}
