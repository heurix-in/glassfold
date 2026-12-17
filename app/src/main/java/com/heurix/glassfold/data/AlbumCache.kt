package com.heurix.glassfold.data

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * A small file with the album list as it was last seen: names, counts, the first few photos of each and the
 * glass tint. The albums screen draws from it the moment the app opens, while the full scan of the phone's
 * photos runs in the background and replaces it a second or two later. Kept inside the app's own storage only.
 */
object AlbumCache {
    private const val FILE = "albums-v1.json"
    private const val PER_ALBUM = 4

    class Snapshot(val albums: List<Album>, val tints: Map<Long, Int>)

    @Volatile private var early: Snapshot? = null
    private var ready: java.util.concurrent.CountDownLatch? = null

    /** Starts reading the file on a background thread as the app process starts, before any screen exists. */
    fun prefetch(ctx: Context) {
        val latch = java.util.concurrent.CountDownLatch(1)
        ready = latch
        Thread({ early = readNow(ctx); latch.countDown() }, "album-cache").start()
    }

    suspend fun read(ctx: Context): Snapshot? = withContext(Dispatchers.IO) {
        val latch = ready
        if (latch != null) {
            ready = null
            latch.await(2, java.util.concurrent.TimeUnit.SECONDS)
            early.also { early = null } ?: readNow(ctx)
        } else readNow(ctx)
    }

    private fun readNow(ctx: Context): Snapshot? =
        runCatching {
            val f = File(ctx.filesDir, FILE)
            if (!f.exists()) return@runCatching null
            val root = JSONObject(f.readText())
            val arr = root.getJSONArray("albums")
            val albums = ArrayList<Album>(arr.length())
            val tints = HashMap<Long, Int>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val id = o.getLong("id")
                val path = if (o.isNull("path")) null else o.getString("path")
                val its = o.getJSONArray("items")
                val items = ArrayList<MediaItem>(its.length())
                for (j in 0 until its.length()) {
                    val m = its.getJSONObject(j)
                    val mid = m.getLong("id")
                    val video = m.getBoolean("v")
                    val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    items.add(
                        MediaItem(
                            id = mid,
                            uri = ContentUris.withAppendedId(base, mid),
                            name = m.optString("n"),
                            mime = m.optString("m"),
                            size = m.optLong("s"),
                            dateMs = m.optLong("d"),
                            durationMs = m.optLong("du"),
                            isVideo = video,
                            width = m.optInt("w"),
                            height = m.optInt("h"),
                            relativePath = path,
                            bucketId = id,
                        )
                    )
                }
                if (o.has("tint")) tints[id] = o.getInt("tint")
                albums.add(
                    Album(
                        id = id,
                        name = o.getString("name"),
                        relativePath = path,
                        items = items,
                        count = o.getInt("count"),
                        bytes = o.getLong("bytes"),
                        newestMs = o.getLong("newest"),
                        hint = if (o.isNull("hint")) null else o.getString("hint"),
                        partial = true,
                    )
                )
            }
            Snapshot(albums, tints)
        }.getOrNull()

    /** Saves the folder albums (not Favourites or the bin). [tintOf] gives each album's glass colour if known. */
    suspend fun write(ctx: Context, albums: List<Album>, tintOf: (Album) -> Int?) = withContext(Dispatchers.IO) {
        runCatching {
            val arr = JSONArray()
            for (a in albums) {
                if (a.kind != AlbumKind.Folder) continue
                val o = JSONObject()
                o.put("id", a.id)
                o.put("name", a.name)
                o.put("path", a.relativePath ?: JSONObject.NULL)
                o.put("count", a.count)
                o.put("bytes", a.bytes)
                o.put("newest", a.newestMs)
                o.put("hint", a.hint ?: JSONObject.NULL)
                tintOf(a)?.let { o.put("tint", it) }
                val its = JSONArray()
                for (m in a.items.take(PER_ALBUM)) {
                    its.put(
                        JSONObject()
                            .put("id", m.id).put("v", m.isVideo).put("n", m.name).put("m", m.mime)
                            .put("s", m.size).put("d", m.dateMs).put("du", m.durationMs)
                            .put("w", m.width).put("h", m.height)
                    )
                }
                o.put("items", its)
                arr.put(o)
            }
            val tmp = File(ctx.filesDir, "$FILE.tmp")
            tmp.writeText(JSONObject().put("albums", arr).toString())
            tmp.renameTo(File(ctx.filesDir, FILE))
        }
    }
}
