package com.heurix.glassfold.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateColorAsState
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
    floatArrayOf(8f, -118f, 3f),
    floatArrayOf(-70f, -92f, -8f),
    floatArrayOf(82f, -84f, 10f),
    floatArrayOf(-118f, -58f, -15f),
)

private val CardSpring = spring<Float>(dampingRatio = 0.62f, stiffness = 240f)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AlbumFolder(
    album: Album,
    open: Boolean,
    locked: Boolean,
    onTap: () -> Unit,
    onOpenAlbum: () -> Unit,
    onCard: (Int) -> Unit,
    onButton: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val cover = album.items.firstOrNull()
    val look by produceState(Looks.cached(cover?.uri), cover?.uri) { value = Looks.of(ctx, cover?.uri) }
    val dark = look?.dark == true && !locked
    val tint = look?.color ?: Color(0xFFE4E2E8)
    val fanned = open && !locked

    // The folder notices its own first draw, so cards added later drop in from above.
    var seen by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(600); seen = true }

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

    BoxWithConstraints(modifier.fillMaxWidth().aspectRatio(340f / 272f)) {
        val u: Dp = maxWidth / 340f
        val density = LocalDensity.current
        val uPx = with(density) { u.toPx() }
        fun sp(v: Float) = with(density) { (u * v).toSp() }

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
                    dropIn = seen,
                    u = u,
                    uPx = uPx,
                    sp = ::sp,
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

            if (dark) {
                Column(
                    Modifier.align(Alignment.TopEnd).padding(end = u * 24, top = u * 40),
                    horizontalAlignment = Alignment.End,
                ) {
                    Text(
                        album.name, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = sp(20f), letterSpacing = sp(-0.3f), textAlign = TextAlign.End),
                    )
                    Spacer(Modifier.height(u * 3))
                    Text(
                        cover?.let { shortDate(it.dateMs) } ?: "", color = Color.White.copy(alpha = 0.55f),
                        style = TextStyle(fontFamily = Mono, fontSize = sp(11.5f)),
                    )
                }
            } else {
                Column(Modifier.align(Alignment.BottomStart).padding(start = u * 24, bottom = u * 20, end = u * 90)) {
                    Text(
                        album.name, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = sp(20f), letterSpacing = sp(-0.3f)),
                    )
                    Spacer(Modifier.height(u * 3))
                    Text(
                        if (locked) "Locked" else "${album.items.size} item${if (album.items.size == 1) "" else "s"}",
                        color = Muted, style = TextStyle(fontFamily = Mono, fontSize = sp(11.5f)),
                    )
                }
                val style = if (locked || album.isCamera) ButtonStyle.Dark else ButtonStyle.Light
                GlossButton(
                    size = u * 50, style = style, onClick = onButton,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(end = u * 18, bottom = u * 16).size(u * 50),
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
                        modifier = Modifier.size(u * 21),
                    )
                }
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
            .shadow(u * 10, shape, ambientColor = Color(0x44000000), spotColor = Color(0x88000000))
            .clip(shape)
            .background(Color(0xFF222124))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
    ) {
        AsyncImage(
            model = remember(item.uri) { ImageRequest.Builder(ctx).data(item.uri).size(720).build() },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.4f), 0.36f to Color.Transparent)
            )
        )
        Text(
            cardTitle(item), color = Color.White, maxLines = 1,
            style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = sp(14f), letterSpacing = sp(-0.1f)),
            modifier = Modifier.padding(start = u * 13, top = u * 10),
        )
        Text(
            cardMeta(item), color = Color.White.copy(alpha = 0.82f), maxLines = 1,
            style = TextStyle(fontFamily = Mono, fontSize = sp(10f)),
            modifier = Modifier.align(Alignment.TopEnd).padding(end = u * 13, top = u * 13),
        )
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

/** Soft rainbow sheen shown on a locked folder. */
@Composable
fun Holo(modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "holo")
    val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(6000, easing = LinearEasing), RepeatMode.Restart), label = "p")
    Box(
        modifier.drawBehind {
            val w = size.width
            val shift = p * w * 2f
            drawRect(
                Brush.linearGradient(
                    listOf(Color.White, Color(0xFFF4F1FF), Color(0xFFE7FBF6), Color(0xFFFFF2FB), Color(0xFFF7F6FF), Color.White),
                    start = Offset(-shift, 0f),
                    end = Offset(-shift + w * 2f, size.height),
                    tileMode = TileMode.Mirror,
                )
            )
        }
    )
}
