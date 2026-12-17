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
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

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
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private var pending: Job? = null

    fun reload(debounceMs: Long = 0) {
        pending?.cancel()
        pending = viewModelScope.launch {
            if (debounceMs > 0) delay(debounceMs)
            folders.value = runCatching { MediaRepo.load(getApplication()) }.getOrDefault(emptyList())
            trash.value = runCatching { MediaRepo.loadTrash(getApplication()) }.getOrDefault(emptyList())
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
