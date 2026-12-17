package com.heurix.glassfold

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.heurix.glassfold.data.Album
import com.heurix.glassfold.data.MediaRepo
import com.heurix.glassfold.data.Vault
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class GalleryViewModel(app: Application) : AndroidViewModel(app) {
    val vault = Vault(app)

    private val _albums = MutableStateFlow<List<Album>?>(null)
    val albums: StateFlow<List<Album>?> = _albums.asStateFlow()

    private val _locked = MutableStateFlow(vault.locked)
    val locked: StateFlow<Set<Long>> = _locked.asStateFlow()

    private var pending: Job? = null

    fun reload(debounceMs: Long = 0) {
        pending?.cancel()
        pending = viewModelScope.launch {
            if (debounceMs > 0) delay(debounceMs)
            _albums.value = runCatching { MediaRepo.load(getApplication()) }.getOrDefault(emptyList())
        }
    }

    fun setLocked(id: Long, on: Boolean) {
        vault.setLocked(id, on)
        _locked.value = vault.locked
    }

    fun copy(uris: List<Uri>, relativePath: String, done: (Int) -> Unit) {
        viewModelScope.launch {
            val n = MediaRepo.copyInto(getApplication(), uris, relativePath)
            _albums.value = MediaRepo.load(getApplication())
            done(n)
        }
    }
}
