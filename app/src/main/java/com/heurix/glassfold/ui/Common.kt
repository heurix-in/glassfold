package com.heurix.glassfold.ui

import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.heurix.glassfold.data.MediaItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** A heavily blurred version of a photo, used for the folder plate and glass. */
@Composable
fun BlurredImage(uri: Uri?, modifier: Modifier = Modifier, scale: Float = 1.35f, saturation: Float = 1.5f) {
    val ctx = LocalContext.current
    val req = remember(uri) { ImageRequest.Builder(ctx).data(uri).size(48).crossfade(300).build() }
    val filter = remember(saturation) { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(saturation) }) }
    AsyncImage(
        model = req,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        filterQuality = FilterQuality.High,
        colorFilter = filter,
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .then(if (Build.VERSION.SDK_INT >= 31) Modifier.blur(14.dp, BlurredEdgeTreatment.Unbounded) else Modifier),
    )
}

enum class ButtonStyle { Dark, Light }

/** The rounded square glossy button from the folders. */
@Composable
fun GlossButton(size: Dp, style: ButtonStyle, onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val k by animateFloatAsState(if (pressed) 0.9f else 1f, spring(0.5f, 600f), label = "press")
    val shape = RoundedCornerShape(size * 0.32f)
    val bg = if (style == ButtonStyle.Dark)
        Brush.verticalGradient(0f to Color(0xFF3A393D), 0.6f to Color(0xFF0C0C0E), 1f to Color(0xFF0C0C0E))
    else Brush.verticalGradient(listOf(Color.White, Color(0xFFF1F0F3)))
    Box(
        modifier
            .graphicsLayer { scaleX = k; scaleY = k }
            .shadow(if (style == ButtonStyle.Dark) 10.dp else 6.dp, shape, ambientColor = Color(0x55000000), spotColor = Color(0x88000000))
            .clip(shape)
            .background(bg)
            .border(
                1.dp,
                if (style == ButtonStyle.Dark) Brush.verticalGradient(listOf(Color(0x40FFFFFF), Color.Transparent))
                else Brush.verticalGradient(listOf(Color.White, Color(0x14000000))),
                shape,
            )
            .clickable(interactionSource = src, indication = null, onClick = onClick)
            .then(Modifier),
        contentAlignment = Alignment.Center,
    ) { content() }
}

private val dayTime = SimpleDateFormat("d MMM, H:mm", Locale.getDefault())
private val weekday = SimpleDateFormat("EEE d MMM", Locale.getDefault())
private val dayOnly = SimpleDateFormat("d MMM", Locale.getDefault())
private val fullDate = SimpleDateFormat("EEE d MMM yyyy, H:mm", Locale.getDefault())

fun shortDay(item: MediaItem): String = dayOnly.format(Date(item.dateMs))
fun fullStamp(item: MediaItem): String = fullDate.format(Date(item.dateMs))

/** Perceived brightness of a colour, 0 (black) to 1 (white). */
fun lum(c: Color): Float = 0.299f * c.red + 0.587f * c.green + 0.114f * c.blue

fun cardTitle(item: MediaItem): String = dayTime.format(Date(item.dateMs))
fun shortDate(ms: Long): String = weekday.format(Date(ms))

fun extOf(item: MediaItem): String {
    val fromName = item.name.substringAfterLast('.', "").uppercase()
    if (fromName.isNotEmpty() && fromName.length <= 4) return if (fromName == "JPEG") "JPG" else fromName
    return item.mime.substringAfter('/').uppercase().let { if (it == "JPEG") "JPG" else it }
}

fun duration(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

fun sizeText(bytes: Long): String = when {
    bytes >= 1_000_000_000 -> "%.1f GB".format(bytes / 1e9)
    bytes >= 1_000_000 -> "%.1f MB".format(bytes / 1e6)
    bytes >= 1_000 -> "%d KB".format(bytes / 1000)
    else -> "$bytes B"
}

fun cardMeta(item: MediaItem): String =
    if (item.isVideo) "${extOf(item)} · ${duration(item.durationMs)}" else "${extOf(item)} · ${sizeText(item.size)}"

/** Average colour of a cover photo, used to tint the glass. */
data class FolderLook(val color: Color, val dark: Boolean)

object Looks {
    private val cache = ConcurrentHashMap<Uri, FolderLook>()
    fun cached(uri: Uri?): FolderLook? = uri?.let { cache[it] }

    suspend fun of(ctx: Context, uri: Uri?): FolderLook {
        if (uri == null) return FolderLook(Color(0xFFE4E2E8), false)
        cache[uri]?.let { return it }
        val look = runCatching {
            val res = ctx.imageLoader.execute(
                ImageRequest.Builder(ctx).data(uri).size(24).allowHardware(false).build()
            )
            val bmp = (res as SuccessResult).drawable.toBitmap(12, 12)
            var r = 0L; var g = 0L; var b = 0L
            for (y in 0 until 12) for (x in 0 until 12) {
                val p = bmp.getPixel(x, y)
                r += (p shr 16) and 0xFF; g += (p shr 8) and 0xFF; b += p and 0xFF
            }
            val n = 144f
            val rr = r / n; val gg = g / n; val bb = b / n
            val lum = (0.299f * rr + 0.587f * gg + 0.114f * bb) / 255f
            FolderLook(Color(rr / 255f, gg / 255f, bb / 255f), lum < 0.3f)
        }.getOrElse { FolderLook(Color(0xFFE4E2E8), false) }
        cache[uri] = look
        return look
    }
}

fun Color.mix(other: Color, t: Float) = Color(
    red + (other.red - red) * t,
    green + (other.green - green) * t,
    blue + (other.blue - blue) * t,
    alpha + (other.alpha - alpha) * t,
)
