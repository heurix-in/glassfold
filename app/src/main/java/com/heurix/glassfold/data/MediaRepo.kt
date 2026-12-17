package com.heurix.glassfold.data

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.compose.runtime.Immutable
import androidx.exifinterface.media.ExifInterface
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
    val width: Int = 0,
    val height: Int = 0,
    val relativePath: String? = null,
    val bucketId: Long = 0,
    /** For items in the recycle bin: when Android removes them for good. */
    val expiresMs: Long = 0,
)

enum class AlbumKind { Folder, Favourites, Bin, Search }

/**
 * One album. Compared by identity, never field by field: a reload that changes nothing hands back the very
 * same objects, so the albums screen skips redrawing them. [count], [bytes] and [newestMs] are stored
 * because a cached album (shown at launch) only carries its first few items.
 */
@Immutable
class Album(
    val id: Long,
    val name: String,
    val relativePath: String?,
    val items: List<MediaItem>,
    val kind: AlbumKind = AlbumKind.Folder,
    val count: Int = items.size,
    val bytes: Long = items.sumOf { it.size },
    val newestMs: Long = items.maxOfOrNull { it.dateMs } ?: 0L,
    /** Where the folder is, shown only when another album has the same name, like "Android/media". */
    val hint: String? = null,
    /** True for an album read from the launch cache, which holds only its first few items. */
    val partial: Boolean = false,
) {
    val isCamera: Boolean =
        kind == AlbumKind.Folder && (
            relativePath?.startsWith("DCIM/Camera", ignoreCase = true) == true ||
                name.equals("Camera", ignoreCase = true)
            )

    /** Same folder, same contents as far as the albums screen can tell. */
    fun looksLike(o: Album): Boolean =
        id == o.id && name == o.name && relativePath == o.relativePath && kind == o.kind && count == o.count &&
            bytes == o.bytes && newestMs == o.newestMs && hint == o.hint &&
            items.take(4).map { it.id } == o.items.take(4).map { it.id }

    companion object {
        const val FAVOURITES = -1L
        const val BIN = -2L
        const val SEARCH = -3L
    }
}

object MediaRepo {

    private val projection = arrayOf(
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
        MediaStore.MediaColumns.WIDTH,
        MediaStore.MediaColumns.HEIGHT,
        MediaStore.Files.FileColumns.MEDIA_TYPE,
        MediaStore.MediaColumns.VOLUME_NAME,
    )
    private val selection = "${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (?, ?)"
    private val selectionArgs = arrayOf(
        MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
        MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString(),
    )

    private class Row(val item: MediaItem, val bucketName: String, val volume: String?)

    private fun read(c: Cursor, withExpiry: Boolean): List<Row> {
        val out = ArrayList<Row>(c.count)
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
        val iW = c.getColumnIndexOrThrow(MediaStore.MediaColumns.WIDTH)
        val iH = c.getColumnIndexOrThrow(MediaStore.MediaColumns.HEIGHT)
        val iType = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
        val iVol = c.getColumnIndex(MediaStore.MediaColumns.VOLUME_NAME)
        val iExp = if (withExpiry && Build.VERSION.SDK_INT >= 30) c.getColumnIndex(MediaStore.MediaColumns.DATE_EXPIRES) else -1
        while (c.moveToNext()) {
            val id = c.getLong(iId)
            val video = c.getInt(iType) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
            val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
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
                width = if (c.isNull(iW)) 0 else c.getInt(iW),
                height = if (c.isNull(iH)) 0 else c.getInt(iH),
                relativePath = c.getString(iPath),
                bucketId = c.getLong(iBucket),
                expiresMs = if (iExp >= 0 && !c.isNull(iExp)) c.getLong(iExp) * 1000L else 0L,
            )
            out.add(Row(item, c.getString(iBucketName) ?: "Unnamed", if (iVol >= 0) c.getString(iVol) else null))
        }
        return out
    }

    /** Every folder of photos and videos on the phone, Camera first. */
    suspend fun load(ctx: Context): List<Album> = withContext(Dispatchers.IO) {
        val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val sort = "${MediaStore.MediaColumns.DATE_ADDED} DESC"
        val rows = ctx.contentResolver.query(collection, projection, selection, selectionArgs, sort)?.use { read(it, false) }
            ?: emptyList()
        val buckets = LinkedHashMap<Long, MutableList<MediaItem>>()
        val names = HashMap<Long, String>()
        val paths = HashMap<Long, String?>()
        val volumes = HashMap<Long, String?>()
        for (r in rows) {
            val b = r.item.bucketId
            buckets.getOrPut(b) { mutableListOf() }.add(r.item)
            if (b !in names) { names[b] = r.bucketName; paths[b] = r.item.relativePath; volumes[b] = r.volume }
        }
        val plain = buckets.map { (id, items) -> Album(id, names[id] ?: "Unnamed", paths[id], items) }
        // Two folders with the same name (say, two "WhatsApp Images") get a short note on where each one is.
        val hints = HashMap<Long, String>()
        plain.groupBy { it.name.trim().lowercase() }.values.filter { it.size > 1 }.forEach { hints.putAll(placeHints(it, volumes)) }
        val albums = if (hints.isEmpty()) plain else plain.map { a ->
            hints[a.id]?.let { Album(a.id, a.name, a.relativePath, a.items, hint = it) } ?: a
        }
        // Camera first, then the rest by their newest photo (query order already newest first).
        albums.sortedByDescending { if (it.isCamera) 1 else 0 }
    }

    private fun prettySegment(s: String): String = when {
        s.equals("com.whatsapp", true) -> "WhatsApp"
        s.equals("com.whatsapp.w4b", true) -> "WhatsApp Business"
        s.count { it == '.' } >= 1 && ' ' !in s -> s.substringAfterLast('.').replaceFirstChar { it.uppercase() }
        else -> s
    }

    /** For albums sharing a name: the part of each folder path that tells them apart, kept short. */
    internal fun placeHints(group: List<Album>, volumes: Map<Long, String?>): Map<Long, String> {
        val segs = group.associate { a -> a.id to (a.relativePath ?: "").split('/').filter { it.isNotBlank() } }
        val lists = segs.values.toList()
        val minLen = lists.minOf { it.size }
        var pre = 0
        while (pre < minLen && lists.all { it[pre].equals(lists[0][pre], true) }) pre++
        var suf = 0
        while (suf < minLen - pre && lists.all { it[it.size - 1 - suf].equals(lists[0][lists[0].size - 1 - suf], true) }) suf++
        val samePath = lists.all { it.size == lists[0].size } && pre == minLen
        val out = LinkedHashMap<Long, String>()
        for (a in group) {
            val s = segs.getValue(a.id)
            val mid = s.subList(pre, s.size - suf)
            out[a.id] = when {
                samePath -> if (volumes[a.id] == null || volumes[a.id] == MediaStore.VOLUME_EXTERNAL_PRIMARY) "Phone" else "SD card"
                mid.isNotEmpty() -> mid.take(2).joinToString("/") { prettySegment(it) }
                else -> s.dropLast(1).take(2).joinToString("/") { prettySegment(it) }.ifEmpty { "Main storage" }
            }
        }
        // Still the same? Number them so they never read alike.
        out.values.groupBy { it }.filter { it.value.size > 1 }.keys.forEach { dup ->
            var n = 1
            out.keys.filter { out[it] == dup }.forEach { id -> out[id] = "$dup ${n++}" }
        }
        return out
    }

    /** Items in Android's own recycle bin (Android 11 and newer). */
    suspend fun loadTrash(ctx: Context): List<MediaItem> = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < 30) return@withContext emptyList()
        val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val args = Bundle().apply {
            putString(ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
            putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, selectionArgs)
            putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, "${MediaStore.MediaColumns.DATE_EXPIRES} DESC")
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
        }
        val proj = projection + MediaStore.MediaColumns.DATE_EXPIRES
        runCatching {
            ctx.contentResolver.query(collection, proj, args, null)?.use { read(it, true) }?.map { it.item }
        }.getOrNull() ?: emptyList()
    }

    /** Moves items into another folder. Needs write access granted first (Android 11+). */
    suspend fun moveInto(ctx: Context, items: List<MediaItem>, relativePath: String): Int = withContext(Dispatchers.IO) {
        var n = 0
        for (m in items) {
            val v = ContentValues().apply { put(MediaStore.MediaColumns.RELATIVE_PATH, allowedPath(relativePath, m.isVideo)) }
            if (runCatching { ctx.contentResolver.update(m.uri, v, null, null) }.getOrDefault(0) > 0) n++
        }
        n
    }

    /** Turns a photo a quarter turn clockwise by changing its orientation tag. */
    suspend fun rotate(ctx: Context, item: MediaItem): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            ctx.contentResolver.openFileDescriptor(item.uri, "rw")?.use { pfd ->
                val exif = ExifInterface(pfd.fileDescriptor)
                val next = (exif.rotationDegrees + 90) % 360
                val tag = when (next) {
                    90 -> ExifInterface.ORIENTATION_ROTATE_90
                    180 -> ExifInterface.ORIENTATION_ROTATE_180
                    270 -> ExifInterface.ORIENTATION_ROTATE_270
                    else -> ExifInterface.ORIENTATION_NORMAL
                }
                exif.setAttribute(ExifInterface.TAG_ORIENTATION, tag.toString())
                exif.saveAttributes()
                true
            } ?: false
        }.getOrDefault(false)
    }

    fun canRotate(item: MediaItem): Boolean =
        !item.isVideo && item.mime.lowercase() in setOf("image/jpeg", "image/jpg", "image/png", "image/webp")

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
        val clean = path.trim('/').ifEmpty { "Pictures/Gallery X" }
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
