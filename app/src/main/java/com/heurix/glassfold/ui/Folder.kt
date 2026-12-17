package com.heurix.glassfold.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.heurix.glassfold.data.Album
import com.heurix.glassfold.data.MediaItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Where each card sits when the folder is fanned open: x, y (design units) and rotation. */
private val FAN = arrayOf(
    floatArrayOf(4f, -56f, 2f),
    floatArrayOf(-24f, -38f, -6f),
    floatArrayOf(26f, -32f, 7f),
    floatArrayOf(-14f, -16f, -3f),
)

private val CardSpring = spring<Float>(dampingRatio = 0.62f, stiffness = 240f)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AlbumFolder(
    album: Album,
    open: Boolean,
    locked: Boolean,
    pinned: Boolean = false,
    showButton: Boolean = true,
    onTap: () -> Unit,
    onOpenAlbum: () -> Unit,
    onCard: (Int) -> Unit,
    onButton: () -> Unit,
    onLongPress: () -> Unit,
    /** The folder's width, worked out once by the grid so each folder does not have to measure itself. */
    width: Dp,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val cover = album.items.firstOrNull()
    // The tint is normally ready (saved from last time, or worked out in the background); only work it out here if not.
    var look by remember(cover?.uri) { mutableStateOf(Looks.cached(cover?.uri)) }
    if (look == null) LaunchedEffect(cover?.uri) { look = Looks.of(ctx, cover?.uri) }
    // Darker and mid-tone covers get dark glass with white text; light covers get pale glass with dark text.
    val dark = !locked && (look?.let { lum(it.color) < 0.45f } ?: false)
    val textLight = dark
    val tint = look?.color ?: Color(0xFFE4E2E8)
    val fanned = open && !locked

    // Cards that were there when the folder first appeared sit still; only photos added later drop in from above.
    val firstCards = remember { album.items.take(4).mapTo(HashSet()) { it.id } }

    val tilt by animateFloatAsState(if (fanned) 12f else 0f, spring(0.6f, 260f), label = "tilt")
    val lockT by animateFloatAsState(if (locked) 1f else 0f, tween(450), label = "lock")
    val glassTop by animateColorAsState(
        if (dark) tint.mix(Color.White, 0.25f).copy(alpha = 0.55f) else Color.White.copy(alpha = 0.6f), tween(500), label = "gt",
    )
    val glassBottom by animateColorAsState(
        if (dark) Color(0xFF140A10).copy(alpha = 0.88f) else tint.copy(alpha = 0.3f), tween(500), label = "gb",
    )
    val blob by animateColorAsState(
        if (dark) tint.mix(Color.White, 0.3f).copy(alpha = 0.32f) else tint.copy(alpha = 0.5f), tween(500), label = "blob",
    )

    val press = remember { MutableInteractionSource() }

    Box(modifier.width(width).height(width * (272f / 340f))) {
        val maxWidth = width
        val u: Dp = maxWidth / 340f
        val density = LocalDensity.current
        val uPx = with(density) { u.toPx() }
        fun sp(v: Float) = with(density) { (u * v).toSp() }
        // Text and button keep a readable size even when the folder is small.
        val nameSize = with(density) { (u * 21f).coerceIn(15.dp, 21.dp).toSp() }
        val countSize = with(density) { (u * 14f).coerceIn(12.dp, 14.dp).toSp() }
        val btn = (u * 48f).coerceIn(34.dp, 48.dp)
        val pad = (u * 22f).coerceIn(12.dp, 22.dp)
        val compact = maxWidth < 260.dp

        // ---------- back plate ----------
        Box(
            Modifier
                .fillMaxSize()
                .shadow(u * 16, BackShape, clip = false, ambientColor = Color(0x33281E1E), spotColor = Color(0x66281E1E))
                .clip(BackShape)
                .background(Color(0xFFE6E3E8))
                .combinedClickable(interactionSource = press, indication = null, onClick = onTap, onLongClick = onLongPress),
        ) {
            BlurredImage(cover?.uri, Modifier.fillMaxSize())
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.05f), Color.White.copy(alpha = if (dark) 0.08f else 0.35f)))
                )
            )
            if (lockT > 0f) Holo(Modifier.fillMaxSize().graphicsLayer { alpha = lockT })
        }

        // ---------- photo cards ----------
        val shown = album.items.take(4)
        val n = shown.size
        shown.asReversed().forEachIndexed { revIndex, item ->
            val k = n - 1 - revIndex // 0 = front card
            key(item.id) {
                FanCard(
                    item = item,
                    k = k,
                    fanned = fanned,
                    locked = locked,
                    dropIn = item.id !in firstCards,
                    u = u,
                    uPx = uPx,
                    sp = ::sp,
                    compact = compact,
                    onClick = { if (fanned) onCard(k) else onTap() },
                    modifier = Modifier.zIndex((10 - k).toFloat()),
                )
            }
        }

        // ---------- frosted front ----------
        Box(
            Modifier
                .zIndex(30f)
                .offset(y = u * 68)
                .size(u * 340, u * 204)
                .graphicsLayer {
                    rotationX = tilt
                    translationY = tilt / 12f * 4f * uPx
                    transformOrigin = TransformOrigin(0.5f, 1f)
                    cameraDistance = 14f * density.density
                }
                .shadow(u * 14, FrontShape, clip = false, ambientColor = Color(0x22281E1E), spotColor = Color(0x55281E1E))
                .clip(FrontShape)
                .combinedClickable(
                    interactionSource = press,
                    indication = null,
                    onClick = { if (fanned) onOpenAlbum() else onTap() },
                    onLongClick = onLongPress,
                ),
        ) {
            // The "glass": the same photo, blurred and washed, seen through the panel.
            BlurredImage(cover?.uri, Modifier.fillMaxSize(), scale = 1.6f, saturation = 1.7f)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(glassTop, glassBottom))))
            Box(
                Modifier.fillMaxSize().drawBehind {
                    drawRect(
                        Brush.radialGradient(
                            listOf(blob, Color.Transparent),
                            center = Offset(size.width * 0.35f, size.height * 0.42f),
                            radius = size.width * 0.6f,
                        )
                    )
                }
            )
            if (lockT > 0f) Box(
                Modifier.fillMaxSize().graphicsLayer { alpha = lockT }
                    .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.93f), Color(0xFFFAFAFC))))
            )
            Box(
                Modifier.fillMaxSize().border(
                    1.dp,
                    Brush.verticalGradient(
                        0f to Color.White.copy(alpha = if (dark) 0.35f else 0.95f),
                        0.5f to Color.White.copy(alpha = 0.12f),
                        1f to Color.White.copy(alpha = if (dark) 0.15f else 0.5f),
                    ),
                    FrontShape,
                )
            )

            // Bottom scrim so the name and count always read, whatever the photo behind.
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(u * 110).background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Transparent,
                            if (textLight) Color.Black.copy(alpha = 0.42f) else Color.White.copy(alpha = 0.62f),
                        )
                    )
                )
            )
            val textColor = if (textLight) Color.White else Ink
            val shadow = Shadow(
                color = if (textLight) Color.Black.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.8f),
                offset = Offset(0f, 1f), blurRadius = 6f,
            )
            Column(
                Modifier.align(Alignment.BottomStart).fillMaxWidth()
                    .padding(start = pad, end = pad, bottom = pad * 0.8f),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (pinned) {
                        Icon(Icons.Rounded.PushPin, "Pinned", tint = textColor, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        album.name, color = textColor, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = nameSize, letterSpacing = (-0.2).sp, shadow = shadow),
                    )
                }
                Spacer(Modifier.height(1.dp))
                Text(
                    if (locked) "Locked"
                    else "${countText(album.count)}${album.hint?.let { " · $it" } ?: ""}",
                    color = textColor.copy(alpha = 0.85f), maxLines = 1,
                    style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = countSize, shadow = shadow),
                )
            }
            val style = if (locked || album.isCamera) ButtonStyle.Dark else ButtonStyle.Light
            if (showButton) GlossButton(
                size = btn, style = style, onClick = onButton,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = u * 14, end = u * 14).size(btn),
            ) {
                Icon(
                    imageVector = when {
                        locked -> Icons.Rounded.Lock
                        album.isCamera -> Icons.Rounded.Add
                        else -> Icons.Rounded.LockOpen
                    },
                    contentDescription = when {
                        locked -> "Unlock album"
                        album.isCamera -> "Add photos"
                        else -> "Lock album"
                    },
                    tint = if (style == ButtonStyle.Dark) Color.White else Ink,
                    modifier = Modifier.size(btn * 0.46f),
                )
            }
        }
    }
}

@Composable
private fun FanCard(
    item: MediaItem,
    k: Int,
    fanned: Boolean,
    locked: Boolean,
    dropIn: Boolean,
    u: Dp,
    uPx: Float,
    sp: (Float) -> androidx.compose.ui.unit.TextUnit,
    compact: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tx = when { locked -> 0f; fanned -> FAN[k][0]; else -> 0f }
    val ty = when { locked -> 70f; fanned -> FAN[k][1]; else -> -k * 8f }
    val tr = when { locked -> 0f; fanned -> FAN[k][2]; else -> 0f }

    val x = remember { Animatable(tx) }
    val y = remember { Animatable(if (dropIn) -170f else ty) }
    val r = remember { Animatable(if (dropIn) -8f else tr) }
    val alpha by animateFloatAsState(if (locked) 0f else 1f, tween(350), label = "a")

    LaunchedEffect(tx, ty, tr) {
        // Already in place (the usual case while scrolling): nothing to start.
        if (x.value == tx && y.value == ty && r.value == tr) return@LaunchedEffect
        delay(if (fanned) k * 35L else (3 - k).coerceAtLeast(0) * 20L)
        launch { x.animateTo(tx, CardSpring) }
        launch { y.animateTo(ty, CardSpring) }
        launch { r.animateTo(tr, CardSpring) }
    }

    val ctx = LocalContext.current
    val shape = RoundedCornerShape(u * 15)
    Box(
        modifier
            .offset { IntOffset(((30f + x.value) * uPx).roundToInt(), ((36f + y.value) * uPx).roundToInt()) }
            .size(u * 280, u * 192)
            .graphicsLayer { rotationZ = r.value; this.alpha = alpha }
            .then(
                if (fanned || k == 0) Modifier.shadow(u * 10, shape, ambientColor = Color(0x44000000), spotColor = Color(0x88000000))
                else Modifier
            )
            .clip(shape)
            .background(Color(0xFF222124))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
    ) {
        AsyncImage(
            model = remember(item.uri) { ImageRequest.Builder(ctx).data(item.uri).size(420).build() },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.62f), 0.42f to Color.Black.copy(alpha = 0.12f), 0.6f to Color.Transparent)
            )
        )
        val capShadow = Shadow(Color.Black.copy(alpha = 0.6f), Offset(0f, 1f), 4f)
        val titleSize = with(LocalDensity.current) { (u * 14f).coerceIn(11.dp, 14.dp).toSp() }
        if (compact) {
            Text(
                shortDay(item), color = Color.White, maxLines = 1,
                style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = titleSize, shadow = capShadow),
                modifier = Modifier.padding(start = 9.dp, top = 6.dp),
            )
        } else {
            Text(
                cardTitle(item), color = Color.White, maxLines = 1,
                style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = titleSize, letterSpacing = sp(-0.1f), shadow = capShadow),
                modifier = Modifier.padding(start = u * 13, top = u * 10),
            )
            Text(
                cardMeta(item), color = Color.White.copy(alpha = 0.9f), maxLines = 1,
                style = TextStyle(fontFamily = Mono, fontSize = with(LocalDensity.current) { (u * 10.5f).coerceIn(10.dp, 11.dp).toSp() }, shadow = capShadow),
                modifier = Modifier.align(Alignment.TopEnd).padding(end = u * 13, top = u * 13),
            )
        }
        if (item.isVideo) {
            Box(
                Modifier.align(Alignment.Center).size(u * 38).clip(CircleShape).background(Color.White.copy(alpha = 0.3f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(u * 24))
            }
        }
    }
}

fun countText(n: Int): String = "%,d item%s".format(n, if (n == 1) "" else "s")

/** Soft rainbow sheen shown on a locked folder. Drawn once, not animated, so it costs nothing while scrolling. */
@Composable
fun Holo(modifier: Modifier) {
    Box(
        modifier.drawWithCache {
            val brush = Brush.linearGradient(
                listOf(Color.White, Color(0xFFF4F1FF), Color(0xFFE7FBF6), Color(0xFFFFF2FB), Color(0xFFF7F6FF), Color.White),
                start = Offset(0f, 0f),
                end = Offset(size.width, size.height),
            )
            onDrawBehind { drawRect(brush) }
        }
    )
}
