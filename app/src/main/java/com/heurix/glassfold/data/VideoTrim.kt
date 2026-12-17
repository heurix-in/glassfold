package com.heurix.glassfold.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import androidx.media3.common.MediaItem as PlayItem

class TrimFailed(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Cuts a video to a start and end time and saves it as a new video next to the original.
 * The original is never changed. Uses Media3 Transformer, the same engine as Reelcut's export.
 */
object VideoTrim {

    @OptIn(UnstableApi::class)
    suspend fun save(
        ctx: Context,
        item: MediaItem,
        startMs: Long,
        endMs: Long,
        removeSound: Boolean,
        onProgress: (Int) -> Unit,
    ): Uri {
        val out = File(ctx.cacheDir, "trim/cut.mp4").apply { parentFile?.mkdirs(); delete() }
        try {
            render(ctx, item, startMs, endMs, removeSound, out, onProgress)
            return withContext(Dispatchers.IO) { saveToGallery(ctx, item, out) }
        } finally {
            withContext(Dispatchers.IO + NonCancellable) { out.delete() }
        }
    }

    @OptIn(UnstableApi::class)
    private suspend fun render(
        ctx: Context,
        item: MediaItem,
        startMs: Long,
        endMs: Long,
        removeSound: Boolean,
        out: File,
        onProgress: (Int) -> Unit,
    ) = withContext(Dispatchers.Main) {
        val clip = PlayItem.Builder()
            .setUri(item.uri)
            .setClippingConfiguration(
                PlayItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(startMs)
                    .setEndPositionMs(endMs)
                    .build()
            )
            .build()
        val edited = EditedMediaItem.Builder(clip).setRemoveAudio(removeSound).build()
        val result = CompletableDeferred<ExportException?>()
        val transformer = Transformer.Builder(ctx)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    result.complete(null)
                }

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    result.complete(exportException)
                }
            })
            .build()
        transformer.start(edited, out.absolutePath)
        try {
            coroutineScope {
                val poller = launch {
                    val holder = ProgressHolder()
                    while (isActive) {
                        if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) onProgress(holder.progress)
                        delay(200)
                    }
                }
                val error = result.await()
                poller.cancel()
                if (error != null) throw TrimFailed(friendly(error), error)
                onProgress(100)
            }
        } catch (e: CancellationException) {
            transformer.cancel()
            throw e
        }
    }

    @OptIn(UnstableApi::class)
    private fun friendly(e: ExportException): String = when (e.errorCode) {
        ExportException.ERROR_CODE_IO_FILE_NOT_FOUND,
        ExportException.ERROR_CODE_IO_NO_PERMISSION -> "The video could not be opened. It may have been moved or deleted."
        ExportException.ERROR_CODE_ENCODER_INIT_FAILED,
        ExportException.ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED -> "This phone could not save a video this size."
        ExportException.ERROR_CODE_DECODER_INIT_FAILED,
        ExportException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> "This video uses a format this phone cannot decode."
        else -> "Saving the cut failed (${e.errorCodeName})."
    }

    /** Saves the cut beside the original, named after it, so it shows up in the same album. */
    private fun saveToGallery(ctx: Context, item: MediaItem, file: File): Uri {
        val base = item.name.substringBeforeLast('.').ifEmpty { "Video" }
        val name = "${base}_cut_${System.currentTimeMillis() / 1000}.mp4"
        val cr = ctx.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, MediaRepo.allowedPath(item.relativePath ?: "Movies/Glassfold", true))
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = cr.insert(collection, values) ?: throw TrimFailed("Could not create the new video.")
        try {
            cr.openOutputStream(uri)?.use { o -> file.inputStream().use { it.copyTo(o) } }
                ?: throw TrimFailed("Could not write the new video.")
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            cr.update(uri, values, null, null)
            return uri
        } catch (e: Exception) {
            cr.delete(uri, null, null)
            throw e as? TrimFailed ?: TrimFailed("Could not save the new video.", e)
        }
    }
}
