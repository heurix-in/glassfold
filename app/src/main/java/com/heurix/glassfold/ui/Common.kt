package com.heurix.glassfold.ui

import android.content.Context
import android.graphics.Bitmap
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
import androidx.compose.ui.graphics.toArgb
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Size
import coil.transform.Transformation
import com.heurix.glassfold.data.MediaItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** Smooth mode (Settings): closed folders are cached as one layer each and drawn without drop shadows. */
val LocalSmooth = androidx.compose.runtime.staticCompositionLocalOf { true }

/**
 * A heavily blurred version of a photo, used for the folder plate and glass.
 * The blur is done once on a tiny 40px copy (kept in Coil's memory cache), then simply scaled up,
 * so scrolling never re-blurs anything frame by frame.
 */
@Composable
fun BlurredImage(uri: Uri?, modifier: Modifier = Modifier, scale: Float = 1.35f, saturation: Float = 1.5f) {
    val ctx = LocalContext.current
    val req = remember(uri) {
        ImageRequest.Builder(ctx).data(uri).size(40).transformations(SoftBlur).crossfade(250).build()
    }
    val filter = remember(saturation) { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(saturation) }) }
    AsyncImage(
        model = req,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        filterQuality = FilterQuality.Low,
        colorFilter = filter,
        modifier = modifier.graphicsLayer { scaleX = scale; scaleY = scale },
    )
}

/** A cheap box blur for tiny bitmaps (a few hundred pixels), run once off the main thread by Coil. */
private object SoftBlur : Transformation {
    override val cacheKey: String = "softblur-3"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val w = input.width
        val h = input.height
        if (w < 2 || h < 2) return input
        val src = IntArray(w * h)
        input.copy(Bitmap.Config.ARGB_8888, false).getPixels(src, 0, w, 0, 0, w, h)
        var a = src
        var b = IntArray(w * h)
        val r = 3
        repeat(3) {
            boxPass(a, b, w, h, r, horizontal = true)
            boxPass(b, a, w, h, r, horizontal = false)
        }
        return Bitmap.createBitmap(a, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun boxPass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val lines = if (horizontal) h else w
        val len = if (horizontal) w else h
        for (line in 0 until lines) {
            for (i in 0 until len) {
                var rs = 0; var gs = 0; var bs = 0; var n = 0
                for (d in -r..r) {
                    val j = (i + d).coerceIn(0, len - 1)
                    val p = if (horizontal) src[line * w + j] else src[j * w + line]
                    rs += (p shr 16) and 0xFF; gs += (p shr 8) and 0xFF; bs += p and 0xFF; n++
                }
                val idx = if (horizontal) line * w + i else i * w + line
                dst[idx] = (0xFF shl 24) or ((rs / n) shl 16) or ((gs / n) shl 8) or (bs / n)
            }
        }
    }
}

enum class ButtonStyle { Dark, Light }

/** The rounded square glossy button from the folders. */
@Composable
fun GlossButton(size: Dp, style: ButtonStyle, onClick: () -> Unit, modifier: Modifier = Modifier, flat: Boolean = false, content: @Composable () -> Unit) {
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
            .then(if (flat) Modifier else Modifier.shadow(if (style == ButtonStyle.Dark) 10.dp else 6.dp, shape, ambientColor = Color(0x55000000), spotColor = Color(0x88000000)))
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

    /** The tint as a plain colour number, for the launch cache. */
    fun argb(uri: Uri): Int? = cache[uri]?.color?.toArgb()

    /** Puts back a tint saved in the launch cache. */
    fun restore(uri: Uri, argb: Int) {
        val c = Color(argb)
        cache.putIfAbsent(uri, FolderLook(c, (0.299f * c.red + 0.587f * c.green + 0.114f * c.blue) < 0.3f))
    }

    suspend fun of(ctx: Context, uri: Uri?): FolderLook {
        if (uri == null) return FolderLook(Color(0xFFE4E2E8), false)
        cache[uri]?.let { return it }
        val look = runCatching {
            val res = ctx.imageLoader.execute(
                ImageRequest.Builder(ctx).data(uri).size(96).allowHardware(false).memoryCachePolicy(coil.request.CachePolicy.DISABLED).build()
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
