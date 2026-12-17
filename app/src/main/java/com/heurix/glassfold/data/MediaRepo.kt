package com.heurix.glassfold.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class MediaItem(
    val id: Long,
    val uri: Uri,
    val name: String,
    val mime: String,
    val size: Long,
    val dateMs: Long,
    val durationMs: Long,
    val isVideo: Boolean,
)

data class Album(
    val id: Long,
    val name: String,
    val relativePath: String?,
    val items: List<MediaItem>,
) {
    val isCamera: Boolean
        get() = relativePath?.startsWith("DCIM/Camera", ignoreCase = true) == true ||
            name.equals("Camera", ignoreCase = true)
}

object MediaRepo {

    suspend fun load(ctx: Context): List<Album> = withContext(Dispatchers.IO) {
        val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.MediaColumns.BUCKET_ID,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_TAKEN,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.DURATION,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.Files.FileColumns.MEDIA_TYPE,
        )
        val selection = "${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (?, ?)"
        val args = arrayOf(
            MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
            MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString(),
        )
        val sort = "${MediaStore.MediaColumns.DATE_ADDED} DESC"

        val buckets = LinkedHashMap<Long, MutableList<MediaItem>>()
        val names = HashMap<Long, String>()
        val paths = HashMap<Long, String?>()

        ctx.contentResolver.query(collection, projection, selection, args, sort)?.use { c ->
            val iId = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
            val iBucket = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_ID)
            val iBucketName = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
            val iName = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val iMime = c.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
            val iSize = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            val iTaken = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
            val iAdded = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
            val iDur = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DURATION)
            val iPath = c.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
            val iType = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
            while (c.moveToNext()) {
                val id = c.getLong(iId)
                val video = c.getInt(iType) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                val bucket = c.getLong(iBucket)
                val taken = if (c.isNull(iTaken)) 0L else c.getLong(iTaken)
                val added = c.getLong(iAdded) * 1000L
                val item = MediaItem(
                    id = id,
                    uri = ContentUris.withAppendedId(base, id),
                    name = c.getString(iName) ?: "",
                    mime = c.getString(iMime) ?: if (video) "video/mp4" else "image/jpeg",
                    size = c.getLong(iSize),
                    dateMs = if (taken > 0) taken else added,
                    durationMs = if (c.isNull(iDur)) 0L else c.getLong(iDur),
                    isVideo = video,
                )
                buckets.getOrPut(bucket) { mutableListOf() }.add(item)
                if (bucket !in names) {
                    names[bucket] = c.getString(iBucketName) ?: "Unnamed"
                    paths[bucket] = c.getString(iPath)
                }
            }
        }
        val albums = buckets.map { (id, items) -> Album(id, names[id] ?: "Unnamed", paths[id], items) }
        // Camera first, then the rest by their newest photo (query order already newest first).
        albums.sortedByDescending { if (it.isCamera) 1 else 0 }
    }

    /** Copies picked photos/videos into an album folder. Originals stay where they are. */
    suspend fun copyInto(ctx: Context, sources: List<Uri>, relativePath: String): Int =
        withContext(Dispatchers.IO) {
            val cr = ctx.contentResolver
            var done = 0
            for (src in sources) {
                val mime = cr.getType(src) ?: "image/jpeg"
                val video = mime.startsWith("video")
                val name = displayName(ctx, src) ?: defaultName(mime)
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                    put(MediaStore.MediaColumns.MIME_TYPE, mime)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, allowedPath(relativePath, video))
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val target = if (video) MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                else MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                val dest = try { cr.insert(target, values) } catch (e: Exception) { null } ?: continue
                try {
                    cr.openInputStream(src).use { input ->
                        cr.openOutputStream(dest).use { out ->
                            if (input == null || out == null) error("stream")
                            input.copyTo(out)
                        }
                    }
                    val done0 = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                    cr.update(dest, done0, null, null)
                    done++
                } catch (e: Exception) {
                    runCatching { cr.delete(dest, null, null) }
                }
            }
            done
        }

    /** Android only lets apps add pictures under DCIM/ or Pictures/ (and videos also under Movies/). */
    fun allowedPath(path: String, video: Boolean): String {
        val clean = path.trim('/').ifEmpty { "Pictures/Glassfold" }
        val top = clean.substringBefore('/')
        val ok = top.equals("DCIM", true) || top.equals("Pictures", true) ||
            (video && top.equals("Movies", true))
        return (if (ok) clean else "Pictures/" + clean.substringAfterLast('/')) + "/"
    }

    fun folderFor(name: String): String {
        val safe = name.replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().ifEmpty { "Album" }
        return "Pictures/$safe/"
    }

    private fun displayName(ctx: Context, uri: Uri): String? = runCatching {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }.getOrNull()

    private fun defaultName(mime: String): String {
        val ext = mime.substringAfter('/').let { if (it == "jpeg") "jpg" else it }
        return "IMG_${System.currentTimeMillis()}.$ext"
    }
}
