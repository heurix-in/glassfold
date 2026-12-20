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
import androidx.compose.ui.graphics.CompositingStrategy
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
    val folderLook = LocalFolderLook.current
    val cached = folderLook != com.heurix.glassfold.data.FolderLook.Full   // drawn once into a layer, no drop shadows
    val flat = folderLook == com.heurix.glassfold.data.FolderLook.Smooth   // tinted glass, no blurred photo

    // Cards that were there when the folder first appeared sit still; only photos added later drop in from above.
    val firstCards = remember { album.items.take(4).mapTo(HashSet()) { it.id } }

    val tilt by animateFloatAsState(if (fanned) 12f else 0f, spring(0.6f, 260f), label = "tilt")
    // One fan and one lock animation per folder drive all four cards (read while drawing, so no recomposing).
    val fanS = animateFloatAsState(if (fanned) 1f else 0f, CardSpring, label = "fan")
    val lockS = animateFloatAsState(if (locked) 1f else 0f, tween(450), label = "lock")
    val lockT by lockS
    val topTarget = if (dark) tint.mix(Color.White, 0.25f).copy(alpha = 0.55f) else Color.White.copy(alpha = 0.6f)
    val bottomTarget = if (dark) Color(0xFF140A10).copy(alpha = 0.88f) else tint.copy(alpha = 0.3f)
    val blobTarget = if (dark) tint.mix(Color.White, 0.3f).copy(alpha = 0.32f) else tint.copy(alpha = 0.5f)
    // The lighter looks use the colours as they are; the full look eases them in.
    val glassTop = if (cached) topTarget else animateColorAsState(topTarget, tween(500), label = "gt").value
    val glassBottom = if (cached) bottomTarget else animateColorAsState(bottomTarget, tween(500), label = "gb").value
    val blob = if (cached) blobTarget else animateColorAsState(blobTarget, tween(500), label = "blob").value

    val press = remember { MutableInteractionSource() }

    Box(
        modifier.width(width).height(width * (272f / 340f))
            // Smooth and Frosted: a closed folder is drawn once into its own picture, and scrolling just moves that
            // picture, instead of redrawing every layer, curve, shadow and clip of the folder on each frame.
            .then(if (cached && !fanned) Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen } else Modifier)
    ) {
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
                .then(
                    if (cached) Modifier.border(1.dp, Color(0x1A281E1E), BackShape)
                    else Modifier.shadow(u * 16, BackShape, clip = false, ambientColor = Color(0x33281E1E), spotColor = Color(0x66281E1E))
                )
                .clip(BackShape)
                .background(if (flat) tint.mix(Color.White, 0.35f) else Color(0xFFE6E3E8))
                .combinedClickable(interactionSource = press, indication = null, onClick = onTap, onLongClick = onLongPress),
        ) {
            if (!flat) BlurredImage(cover?.uri, Modifier.fillMaxSize())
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
                    fan = { fanS.value },
                    lock = { lockS.value },
                    cached = cached,
                    flat = flat,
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
                .then(
                    if (cached) Modifier
                    else Modifier.shadow(u * 14, FrontShape, clip = false, ambientColor = Color(0x22281E1E), spotColor = Color(0x55281E1E))
                )
                .clip(FrontShape)
                .combinedClickable(
                    interactionSource = press,
                    indication = null,
                    onClick = { if (fanned) onOpenAlbum() else onTap() },
                    onLongClick = onLongPress,
                ),
        ) {
            // The "glass": the same photo, blurred and washed, seen through the panel.
            if (flat) Box(Modifier.fillMaxSize().background(tint))
            else BlurredImage(cover?.uri, Modifier.fillMaxSize(), scale = 1.6f, saturation = 1.7f)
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
            val shadow = if (flat) null else Shadow(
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
                size = btn, style = style, onClick = onButton, flat = cached,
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
    fan: () -> Float,
    lock: () -> Float,
    cached: Boolean,
    flat: Boolean,
    dropIn: Boolean,
    u: Dp,
    uPx: Float,
    sp: (Float) -> androidx.compose.ui.unit.TextUnit,
    compact: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Only a photo that was just added has an animation of its own (dropping in from above).
    val drop = remember { Animatable(if (dropIn) 0f else 1f) }
    if (dropIn) LaunchedEffect(Unit) { delay((3 - k).coerceAtLeast(0) * 20L); drop.animateTo(1f, CardSpring) }

    val ctx = LocalContext.current
    val shape = RoundedCornerShape(u * 15)
    val front = k == 0
    Box(
        modifier
            .offset {
                val p = fan(); val l = lock(); val d = drop.value
                val x = (FAN[k][0] * p) * (1f - l)
                var y = -k * 8f + (FAN[k][1] + k * 8f) * p
                y += (70f - y) * l
                y = -170f + (y + 170f) * d
                IntOffset(((30f + x) * uPx).roundToInt(), ((36f + y) * uPx).roundToInt())
            }
            .size(u * 280, u * 192)
            .graphicsLayer {
                val d = drop.value
                rotationZ = (FAN[k][2] * fan() * (1f - lock())) * d - 8f * (1f - d)
                alpha = 1f - lock()
            }
            .then(
                if (fanned || (front && !cached)) Modifier.shadow(u * 10, shape, ambientColor = Color(0x44000000), spotColor = Color(0x88000000))
                else Modifier
            )
            .clip(shape)
            .background(Color(0xFF222124))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
    ) {
        // Cards tucked behind the front one only show a thin strip, so they load a small picture until fanned out.
        val big = front || fanned
        AsyncImage(
            model = remember(item.uri, big) {
                val b = ImageRequest.Builder(ctx).data(item.uri)
                if (big) b.size(420).memoryCacheKey("card-big-${item.uri}").placeholderMemoryCacheKey("card-small-${item.uri}")
                else b.size(200).memoryCacheKey("card-small-${item.uri}")
                b.build()
            },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        if (big) {
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.62f), 0.42f to Color.Black.copy(alpha = 0.12f), 0.6f to Color.Transparent)
            )
        )
        val capShadow = if (flat) null else Shadow(Color.Black.copy(alpha = 0.6f), Offset(0f, 1f), 4f)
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
