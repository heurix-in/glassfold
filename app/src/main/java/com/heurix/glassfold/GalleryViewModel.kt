package com.heurix.glassfold

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.heurix.glassfold.data.Album
import com.heurix.glassfold.data.AlbumKind
import com.heurix.glassfold.data.Library
import com.heurix.glassfold.data.MediaItem
import com.heurix.glassfold.data.MediaRepo
import com.heurix.glassfold.data.SortBy
import com.heurix.glassfold.data.Vault
import com.heurix.glassfold.data.AlbumCache
import com.heurix.glassfold.ui.Looks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Start-up timings written to the system log under the tag GalleryX (read by the speed test; nothing leaves the phone). */
/** True while a list is being scrolled: background rescans wait for it to stop, so scrolling never competes with them. */
object ScrollGate {
    val busy = MutableStateFlow(false)
}

object Timing {
    fun sinceStart(): Long = android.os.SystemClock.elapsedRealtime() - android.os.Process.getStartElapsedRealtime()
    fun log(what: String) { android.util.Log.i("GalleryX", "$what | ${sinceStart()} ms after app start") }
}

class GalleryViewModel(app: Application) : AndroidViewModel(app) {
    val vault = Vault(app)
    private val lib = Library(app)

    private val folders = MutableStateFlow<List<Album>?>(null)
    private val trash = MutableStateFlow<List<MediaItem>>(emptyList())

    private val _locked = MutableStateFlow(vault.locked)
    val locked: StateFlow<Set<Long>> = _locked.asStateFlow()

    private val _favs = MutableStateFlow(lib.favourites)
    val favourites: StateFlow<Set<Long>> = _favs.asStateFlow()

    private val _hidden = MutableStateFlow(lib.hidden)
    val hidden: StateFlow<Set<Long>> = _hidden.asStateFlow()

    private val _pinned = MutableStateFlow(lib.pinned)
    val pinned: StateFlow<Set<Long>> = _pinned.asStateFlow()

    private val _sort = MutableStateFlow(lib.sort)
    val sort: StateFlow<SortBy> = _sort.asStateFlow()

    /**
     * Every album the app knows: the phone's folders plus a Favourites folder and the recycle bin
     * when they have something in them. Hidden albums are still here, so they can be opened from settings.
     */
    val albums: StateFlow<List<Album>?> = combine(folders, trash, _favs, _locked) { f, t, favs, locked ->
        if (f == null) return@combine null
        val out = f.toMutableList()
        // Starred items, leaving out anything inside a locked album.
        val starred = f.asSequence().filter { it.id !in locked }.flatMap { it.items }
            .filter { it.id in favs }.sortedByDescending { it.dateMs }.toList()
        if (starred.isNotEmpty()) out.add(Album(Album.FAVOURITES, "Favourites", null, starred, AlbumKind.Favourites))
        if (t.isNotEmpty()) out.add(Album(Album.BIN, "Recycle bin", null, t, AlbumKind.Bin))
        out
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** True once the phone's photos have been read at least once (not just the launch cache). */
    private val _scanned = MutableStateFlow(false)
    val scanned: StateFlow<Boolean> = _scanned.asStateFlow()

    init {
        // Draw last time's albums straight away; the full scan replaces them when it finishes.
        viewModelScope.launch {
            val snap = AlbumCache.read(app)
            Timing.log("launch cache: ${snap?.albums?.size ?: "none"} albums")
            snap ?: return@launch
            snap.albums.forEach { a -> snap.tints[a.id]?.let { t -> a.items.firstOrNull()?.let { Looks.restore(it.uri, t) } } }
            if (folders.value == null) folders.value = snap.albums
        }
    }

    private var pending: Job? = null
    private var tinting: Job? = null

    fun reload(debounceMs: Long = 0) {
        pending?.cancel()
        pending = viewModelScope.launch {
            if (debounceMs > 0) {
                delay(debounceMs)
                ScrollGate.busy.first { !it }
            }
            val started = android.os.SystemClock.elapsedRealtime()
            val fresh = try {
                MediaRepo.load(getApplication()).also {
                    Timing.log("full scan: ${it.size} albums, ${it.sumOf { a -> a.count }} items, took ${android.os.SystemClock.elapsedRealtime() - started} ms")
                }
            } catch (e: CancellationException) {
                throw e // a newer reload took over: leave what is on screen alone
            } catch (e: Exception) {
                null
            }
            if (fresh != null) {
                val kept = keepUnchanged(folders.value, fresh)
                folders.value = kept
                _scanned.value = true
                saveAndTint(kept)
            } else if (folders.value == null) {
                folders.value = emptyList()
            }
            val t = try {
                MediaRepo.loadTrash(getApplication())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                trash.value
            }
            if (t.map { it.id } != trash.value.map { it.id }) trash.value = t
        }
    }

    /** Hands back the old album objects wherever nothing changed, so the screen does not redraw them. */
    private fun keepUnchanged(old: List<Album>?, fresh: List<Album>): List<Album> {
        if (old == null) return fresh
        val byId = old.associateBy { it.id }
        val out = fresh.map { n -> byId[n.id]?.takeIf { o -> !o.partial && o.looksLike(n) } ?: n }
        return if (out.size == old.size && out.indices.all { out[it] === old[it] }) old else out
    }

    /** Works out each folder's glass colour ahead of time, off screen, then saves the launch cache. */
    private fun saveAndTint(list: List<Album>) {
        tinting?.cancel()
        tinting = viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            AlbumCache.write(app, list) { a -> a.items.firstOrNull()?.let { Looks.argb(it.uri) } }
            var added = 0
            for (a in list) {
                val uri = a.items.firstOrNull()?.uri ?: continue
                if (Looks.cached(uri) == null) { Looks.of(app, uri); added++ }
            }
            if (added > 0) AlbumCache.write(app, list) { a -> a.items.firstOrNull()?.let { Looks.argb(it.uri) } }
        }
    }

    fun setLocked(id: Long, on: Boolean) {
        vault.setLocked(id, on)
        _locked.value = vault.locked
    }

    fun setFavourite(ids: Collection<Long>, on: Boolean) {
        lib.setFavourite(ids, on)
        _favs.value = lib.favourites
    }

    fun setHidden(id: Long, on: Boolean) {
        lib.setHidden(id, on)
        if (on) lib.setPinned(id, false)
        _hidden.value = lib.hidden
        _pinned.value = lib.pinned
    }

    fun setPinned(id: Long, on: Boolean) {
        lib.setPinned(id, on)
        _pinned.value = lib.pinned
    }

    private val _look = MutableStateFlow(lib.look)
    val look: StateFlow<com.heurix.glassfold.data.FolderLook> = _look.asStateFlow()
    fun setLook(l: com.heurix.glassfold.data.FolderLook) {
        lib.look = l
        _look.value = l
    }

    fun setSort(s: SortBy) {
        lib.sort = s
        _sort.value = s
    }

    fun copy(uris: List<Uri>, relativePath: String, done: (Int) -> Unit) {
        viewModelScope.launch {
            val n = MediaRepo.copyInto(getApplication(), uris, relativePath)
            reload()
            done(n)
        }
    }

    fun move(items: List<MediaItem>, relativePath: String, done: (Int) -> Unit) {
        viewModelScope.launch {
            val n = MediaRepo.moveInto(getApplication(), items, relativePath)
            reload()
            done(n)
        }
    }

    fun rotate(item: MediaItem, done: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = MediaRepo.rotate(getApplication(), item)
            reload(300)
            done(ok)
        }
    }
}
