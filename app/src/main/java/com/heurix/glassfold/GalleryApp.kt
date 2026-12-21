package com.heurix.glassfold

import android.app.Application
import android.content.Context
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.provider.MediaStore
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.DataSource
import coil.decode.VideoFrameDecoder
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.request.Options
import coil.size.Dimension

class GalleryApp : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        com.heurix.glassfold.data.CrashLog.install(this)
        com.heurix.glassfold.data.AlbumCache.prefetch(this)
    }

    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .components {
                add(MediaThumbFetcher.Factory(this@GalleryApp))
                add(VideoFrameDecoder.Factory())
            }
            .crossfade(false)
            .respectCacheHeaders(false)
            .build()
}

/**
 * Small pictures (folder cards, grid tiles, the blurred glass) come from Android's own thumbnail store instead of
 * decoding the full 12-megapixel photo each time. Android keeps these thumbnails ready, so a folder scrolling
 * into view costs a few milliseconds, not a full photo decode, and videos skip opening the video file.
 * Big pictures (the full-screen viewer) and the trimmer's frame strip still use the normal path.
 */
class MediaThumbFetcher(
    private val ctx: Context, private val uri: Uri, private val w: Int, private val h: Int, private val hardware: Boolean,
) : Fetcher {

    override suspend fun fetch(): FetchResult {
        val soft = ctx.contentResolver.loadThumbnail(uri, android.util.Size(w, h), null)
        // Hand it to the graphics chip here, on a background thread, instead of during the first frame that draws it.
        // If the phone refuses (some phones limit these), the normal picture is used instead.
        val bmp = if (hardware) runCatching { soft.copy(android.graphics.Bitmap.Config.HARDWARE, false) }.getOrNull() ?: soft else soft
        return DrawableResult(BitmapDrawable(ctx.resources, bmp), isSampled = true, dataSource = DataSource.DISK)
    }

    class Factory(private val ctx: Context) : Fetcher.Factory<Uri> {
        override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? {
            if (data.scheme != "content" || data.authority != MediaStore.AUTHORITY) return null
            val w = (options.size.width as? Dimension.Pixels)?.px ?: return null
            val h = (options.size.height as? Dimension.Pixels)?.px ?: return null
            if (maxOf(w, h) > MAX) return null
            // A specific video frame was asked for (the trimmer's strip): leave that to the video decoder.
            for (k in FRAME_KEYS) if (options.parameters.value<Any>(k) != null) return null
            // A request that sets a transformation (the blur) or asks for a plain bitmap (the tint) keeps a normal one.
            val hardware = options.config == android.graphics.Bitmap.Config.HARDWARE
            return MediaThumbFetcher(ctx, data, w.coerceAtLeast(16), h.coerceAtLeast(16), hardware)
        }
    }

    companion object {
        private const val MAX = 640
        private val FRAME_KEYS = listOf("coil#video_frame_millis", "coil#video_frame_micros", "coil#video_frame_percent")
    }
}
