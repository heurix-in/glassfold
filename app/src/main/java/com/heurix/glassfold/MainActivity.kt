package com.heurix.glassfold

import android.Manifest
import android.app.Activity
import android.app.RecoverableSecurityException
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.heurix.glassfold.data.Album
import com.heurix.glassfold.data.MediaItem
import com.heurix.glassfold.data.MediaRepo
import com.heurix.glassfold.ui.AlbumScreen
import com.heurix.glassfold.ui.AlbumsScreen
import com.heurix.glassfold.ui.ButtonStyle
import com.heurix.glassfold.ui.GlossButton
import com.heurix.glassfold.ui.Ink
import com.heurix.glassfold.ui.Muted
import com.heurix.glassfold.ui.NewAlbumForm
import com.heurix.glassfold.ui.Paper
import com.heurix.glassfold.ui.PinMode
import com.heurix.glassfold.ui.PinPad
import com.heurix.glassfold.ui.Sans
import com.heurix.glassfold.ui.Sheet
import com.heurix.glassfold.ui.Toast
import com.heurix.glassfold.ui.Viewer
import com.heurix.glassfold.ui.WideButton
import kotlinx.coroutines.delay
import android.app.PendingIntent
import android.content.ClipData
import coil.imageLoader
import com.heurix.glassfold.data.AlbumKind
import com.heurix.glassfold.ui.MoveSheet
import com.heurix.glassfold.ui.SelectionActions
import com.heurix.glassfold.ui.SettingsSheet
import com.heurix.glassfold.ui.VideoTrimmer
import com.heurix.glassfold.ui.ViewerActions
import com.heurix.glassfold.ui.arrangeAlbums
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private sealed interface Screen {
    data object Albums : Screen
    data class AlbumView(val id: Long) : Screen
    data class Photo(val id: Long, val index: Int) : Screen
}

private enum class Access { Unknown, None, Partial, Full }

private data class PinAsk(val title: String, val mode: PinMode, val onOk: () -> Unit)

class MainActivity : FragmentActivity() {

    private var observer: ContentObserver? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val gate = androidx.lifecycle.ViewModelProvider(this)[GalleryViewModel::class.java]
        setContent {
            val look by gate.look.collectAsState()
            androidx.compose.runtime.CompositionLocalProvider(com.heurix.glassfold.ui.LocalFolderLook provides look) { App() }
        }
        holdFirstFrame()
    }

    /**
     * Keeps the opening screen up until last time's albums are ready (at most 0.7 s), so the first thing
     * drawn is the folders rather than an empty page.
     */
    private fun holdFirstFrame() {
        val vm = androidx.lifecycle.ViewModelProvider(this)[GalleryViewModel::class.java]
        val start = android.os.SystemClock.uptimeMillis()
        val content = findViewById<android.view.View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                val go = vm.albums.value != null || android.os.SystemClock.uptimeMillis() - start > 700
                if (go) content.viewTreeObserver.removeOnPreDrawListener(this)
                // A held frame is not retried by itself on every Android version, so ask for the next one.
                else content.postOnAnimation { content.requestLayout() }
                return go
            }
        })
    }

    override fun onDestroy() {
        observer?.let { contentResolver.unregisterContentObserver(it) }
        super.onDestroy()
    }

    private fun neededPermissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
        )
        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    private fun granted(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    private fun currentAccess(): Access = when {
        Build.VERSION.SDK_INT >= 33 && granted(Manifest.permission.READ_MEDIA_IMAGES) -> Access.Full
        Build.VERSION.SDK_INT >= 34 && granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> Access.Partial
        Build.VERSION.SDK_INT < 33 && granted(Manifest.permission.READ_EXTERNAL_STORAGE) -> Access.Full
        else -> Access.None
    }

    private fun watchMedia(vm: GalleryViewModel) {
        if (observer != null) return
        val o = object : ContentObserver(Handler(Looper.getMainLooper())) {
            // Other apps (WhatsApp saving photos, the camera) can fire this many times a second: wait for a quiet moment.
            override fun onChange(selfChange: Boolean) { vm.reload(1500) }
        }
        contentResolver.registerContentObserver(MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL), true, o)
        observer = o
    }

    private fun canUseBiometric(): Boolean =
        BiometricManager.from(this).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
            BiometricManager.BIOMETRIC_SUCCESS

    private fun askBiometric(title: String, onOk: () -> Unit) {
        val prompt = BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { onOk() }
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle("Or cancel and type your PIN")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
            .setNegativeButtonText("Use PIN")
            .build()
        runCatching { prompt.authenticate(info) }
    }

    @Composable
    private fun App() {
        val vm: GalleryViewModel = viewModel()
        val albums by vm.albums.collectAsState()
        val locked by vm.locked.collectAsState()
        val favourites by vm.favourites.collectAsState()
        val hidden by vm.hidden.collectAsState()
        val pinned by vm.pinned.collectAsState()
        val sort by vm.sort.collectAsState()

        var access by remember { mutableStateOf(Access.Unknown) }
        var screen by remember { mutableStateOf<Screen>(Screen.Albums) }
        var toast by remember { mutableStateOf<String?>(null) }
        var pin by remember { mutableStateOf<PinAsk?>(null) }
        var newAlbum by remember { mutableStateOf(false) }
        var settings by remember { mutableStateOf(false) }
        var moving by remember { mutableStateOf<List<MediaItem>?>(null) }
        var trimming by remember { mutableStateOf<MediaItem?>(null) }
        var pickTarget by remember { mutableStateOf<Pair<String, String>?>(null) } // folder path to album name
        var query by remember { mutableStateOf("") }
        var crashReport by remember { mutableStateOf(com.heurix.glassfold.data.CrashLog.pending(this@MainActivity)) }
        var results by remember { mutableStateOf<Album?>(null) }
        // What to do once Android's own confirm prompt (bin, delete, edit access) says yes.
        var afterGrant by remember { mutableStateOf<(() -> Unit)?>(null) }

        // Tell Android when the albums are first on screen (used for start-up timing).
        LaunchedEffect(albums != null) {
            if (albums != null) {
                Timing.log("albums on screen: ${albums?.size}")
                runCatching { reportFullyDrawn() }
            }
        }

        fun say(s: String) { toast = s }
        LaunchedEffect(toast) { if (toast != null) { delay(2400); toast = null } }

        fun refreshAccess() {
            val before = access
            access = currentAccess()
            // Read the photos when access is first granted or changes. Coming back to the app with the same access
            // needs no fresh scan: the media watcher already picks up new photos.
            if (access != Access.None && access != before) { watchMedia(vm); vm.reload() }
        }

        val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refreshAccess() }
        LaunchedEffect(Unit) {
            refreshAccess()
            if (access == Access.None) permLauncher.launch(neededPermissions())
        }
        // Coming back from Settings or the system photo chooser may change what we can see.
        val owner = LocalLifecycleOwner.current
        androidx.compose.runtime.DisposableEffect(owner) {
            val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) refreshAccess() }
            owner.lifecycle.addObserver(obs)
            onDispose { owner.lifecycle.removeObserver(obs) }
        }

        // ---- search: by file name or by date words like "17 Dec", "December 2026" or "Sunday" ----
        LaunchedEffect(query, albums, hidden, locked) {
            val q = query.trim().lowercase()
            val list = albums
            if (q.isEmpty() || list == null) { results = null; return@LaunchedEffect }
            delay(220)
            results = withContext(Dispatchers.Default) {
                val fmt = SimpleDateFormat("d MMM yyyy d MMMM yyyy EEEE MMMM", Locale.getDefault())
                val hits = list.asSequence()
                    .filter { it.kind == AlbumKind.Folder && it.id !in hidden && it.id !in locked }
                    .flatMap { it.items }
                    .filter { m -> m.name.lowercase().contains(q) || fmt.format(Date(m.dateMs)).lowercase().contains(q) }
                    .sortedByDescending { it.dateMs }
                    .toList()
                Album(Album.SEARCH, "Search", null, hits, AlbumKind.Search)
            }
        }

        val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(100)) { uris ->
            val target = pickTarget
            pickTarget = null
            if (target == null) return@rememberLauncherForActivityResult
            if (uris.isEmpty()) { say("Nothing picked"); return@rememberLauncherForActivityResult }
            say("Adding ${uris.size}…")
            vm.copy(uris, target.first) { n ->
                say(if (n == uris.size) "Added $n to ${target.second}" else "Added $n of ${uris.size} to ${target.second}")
            }
        }
        fun addTo(path: String, name: String) {
            pickTarget = path to name
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
        }

        val system = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
            val next = afterGrant
            afterGrant = null
            if (r.resultCode == Activity.RESULT_OK) next?.invoke()
        }
        fun ask(pi: PendingIntent, then: () -> Unit) {
            afterGrant = then
            system.launch(IntentSenderRequest.Builder(pi.intentSender).build())
        }
        fun plural(n: Int, one: String) = if (n == 1) "1 $one" else "$n ${one}s"

        // ---- delete, recycle bin ----
        fun delete(items: List<MediaItem>) {
            if (items.isEmpty()) return
            try {
                if (Build.VERSION.SDK_INT >= 30) {
                    ask(MediaStore.createTrashRequest(contentResolver, items.map { it.uri }, true)) {
                        say("Moved ${plural(items.size, "item")} to the recycle bin"); vm.reload(300)
                    }
                } else {
                    var n = 0
                    for (m in items) n += contentResolver.delete(m.uri, null, null)
                    say("Deleted ${plural(n, "item")}"); vm.reload(300)
                }
            } catch (e: RecoverableSecurityException) {
                afterGrant = { say("Allowed. Tap Delete again"); vm.reload(300) }
                system.launch(IntentSenderRequest.Builder(e.userAction.actionIntent.intentSender).build())
            } catch (e: Exception) {
                say("Couldn't delete that")
            }
        }
        fun restore(items: List<MediaItem>) {
            if (items.isEmpty() || Build.VERSION.SDK_INT < 30) return
            runCatching {
                ask(MediaStore.createTrashRequest(contentResolver, items.map { it.uri }, false)) {
                    say("Restored ${plural(items.size, "item")}"); vm.reload(300)
                }
            }.onFailure { say("Couldn't restore that") }
        }
        fun deleteForever(items: List<MediaItem>) {
            if (items.isEmpty() || Build.VERSION.SDK_INT < 30) return
            runCatching {
                ask(MediaStore.createDeleteRequest(contentResolver, items.map { it.uri })) {
                    say("Deleted ${plural(items.size, "item")} for good"); vm.reload(300)
                }
            }.onFailure { say("Couldn't delete that") }
        }

        // ---- share, edit, set as, move, rotate ----
        fun share(items: List<MediaItem>) {
            if (items.isEmpty()) return
            val send = if (items.size == 1) Intent(Intent.ACTION_SEND).apply {
                type = items[0].mime
                putExtra(Intent.EXTRA_STREAM, items[0].uri)
            } else Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = if (items.all { !it.isVideo }) "image/*" else if (items.all { it.isVideo }) "video/*" else "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(items.map { it.uri }))
                clipData = ClipData.newRawUri(null, items[0].uri).apply { items.drop(1).forEach { addItem(ClipData.Item(it.uri)) } }
            }
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            try { startActivity(Intent.createChooser(send, null)) } catch (e: Exception) { say("Couldn't share that") }
        }
        fun edit(item: MediaItem) {
            if (item.isVideo) { trimming = item; return }
            // Handing an editor permission to change the photo only works when Gallery X itself may change it
            // (photos from the camera or WhatsApp belong to those apps). Otherwise the editor gets read access and
            // saves its result as a new copy, which is what most editors do anyway. Asking for more crashed 2.3.
            val canWrite = checkUriPermission(item.uri, android.os.Process.myPid(), android.os.Process.myUid(),
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION) == android.content.pm.PackageManager.PERMISSION_GRANTED
            fun launch(write: Boolean) {
                val i = Intent(Intent.ACTION_EDIT).apply {
                    setDataAndType(item.uri, item.mime)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or (if (write) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0))
                }
                try { startActivity(Intent.createChooser(i, "Edit with")) }
                catch (e: ActivityNotFoundException) { say("No photo editor found") }
                catch (e: Exception) { if (write) launch(false) else say("Couldn't open an editor for this one") }
            }
            launch(canWrite)
        }
        fun setAs(item: MediaItem) {
            val i = Intent(Intent.ACTION_ATTACH_DATA).apply {
                setDataAndType(item.uri, item.mime)
                putExtra("mimeType", item.mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            try { startActivity(Intent.createChooser(i, "Set as")) }
            catch (e: ActivityNotFoundException) { say("Nothing on this phone can use it") }
            catch (e: Exception) { say("Couldn't open that for this photo") }
        }
        fun moveTo(items: List<MediaItem>, path: String, name: String) {
            moving = null
            if (Build.VERSION.SDK_INT >= 30) {
                runCatching {
                    ask(MediaStore.createWriteRequest(contentResolver, items.map { it.uri })) {
                        vm.move(items, path) { n -> say(if (n == items.size) "Moved ${plural(n, "item")} to $name" else "Moved $n of ${items.size} to $name") }
                    }
                }.onFailure { say("Couldn't move those") }
            } else {
                // Android 10 can't move other apps' files, so copy them instead.
                vm.copy(items.map { it.uri }, path) { n -> say("Copied ${plural(n, "item")} to $name") }
            }
        }
        fun rotate(item: MediaItem) {
            val run = {
                vm.rotate(item) { ok ->
                    if (ok) { imageLoader.memoryCache?.clear(); say("Rotated") } else say("Couldn't rotate this one")
                }
            }
            if (Build.VERSION.SDK_INT >= 30) {
                runCatching { ask(MediaStore.createWriteRequest(contentResolver, listOf(item.uri)), run) }
                    .onFailure { say("Couldn't rotate this one") }
            } else run()
        }

        // ---- locking ----
        fun authenticate(title: String, onOk: () -> Unit) {
            if (!vm.vault.hasPin()) {
                pin = PinAsk("Set a PIN", PinMode.Create, onOk)
                return
            }
            pin = PinAsk(title, PinMode.Enter, onOk)
        }
        fun toggleLock(album: Album) {
            if (album.id in locked) {
                authenticate("Unlock ${album.name}") { vm.setLocked(album.id, false); say("${album.name} unlocked") }
            } else if (!vm.vault.hasPin()) {
                pin = PinAsk("Set a PIN", PinMode.Create) { vm.setLocked(album.id, true); say("${album.name} locked") }
            } else {
                vm.setLocked(album.id, true); say("${album.name} locked")
            }
        }
        fun openAlbum(album: Album) {
            if (album.id in locked) authenticate("Open ${album.name}") { screen = Screen.AlbumView(album.id) }
            else screen = Screen.AlbumView(album.id)
        }

        fun find(id: Long): Album? = if (id == Album.SEARCH) results else albums?.firstOrNull { it.id == id }

        val selectionActions = SelectionActions(
            share = { share(it) },
            move = { moving = it },
            favourite = { list, on ->
                vm.setFavourite(list.map { it.id }, on)
                say(if (on) "Added ${plural(list.size, "item")} to Favourites" else "Removed from Favourites")
            },
            delete = { delete(it) },
            restore = { restore(it) },
            deleteForever = { deleteForever(it) },
        )
        val viewerActions = ViewerActions(
            share = { share(listOf(it)) },
            delete = { delete(listOf(it)) },
            favourite = { m, on -> vm.setFavourite(listOf(m.id), on) },
            edit = { edit(it) },
            rotate = { rotate(it) },
            setAs = { setAs(it) },
            restore = { restore(listOf(it)) },
            deleteForever = { deleteForever(listOf(it)) },
            canRotate = { MediaRepo.canRotate(it) },
        )

        BackHandler(enabled = pin != null || newAlbum || settings || moving != null || trimming != null || screen != Screen.Albums) {
            when {
                pin != null -> pin = null
                trimming != null -> trimming = null
                newAlbum -> newAlbum = false
                settings -> settings = false
                moving != null -> moving = null
                else -> when (val s = screen) {
                    is Screen.Photo -> screen = if (s.id == Album.SEARCH) Screen.Albums else Screen.AlbumView(s.id)
                    else -> screen = Screen.Albums
                }
            }
        }

        // The album or photo on screen may disappear (deleted, moved): fall back gracefully.
        LaunchedEffect(albums, results, screen) {
            val s = screen
            val list = albums ?: return@LaunchedEffect
            when (s) {
                is Screen.AlbumView -> if (list.none { it.id == s.id }) screen = Screen.Albums
                is Screen.Photo -> {
                    val a = find(s.id)
                    if (a == null) screen = Screen.Albums
                    else if (s.index >= a.items.size) {
                        screen = when {
                            a.items.isNotEmpty() -> Screen.Photo(s.id, a.items.size - 1)
                            s.id == Album.SEARCH -> Screen.Albums
                            else -> Screen.AlbumView(s.id)
                        }
                    }
                }
                else -> {}
            }
        }

        Box(Modifier.fillMaxSize().background(Paper)) {
            when (access) {
                Access.Unknown -> {}
                Access.None -> NoAccess(
                    onAllow = { permLauncher.launch(neededPermissions()) },
                    onSettings = {
                        runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))) }
                    },
                )
                else -> AnimatedContent(
                    targetState = screen,
                    contentKey = { s -> when (s) { is Screen.Albums -> "a"; is Screen.AlbumView -> "v${s.id}"; is Screen.Photo -> "p${s.id}" } },
                    transitionSpec = { (fadeIn(tween(240)) + scaleIn(tween(280), initialScale = 0.97f)) togetherWith fadeOut(tween(160)) },
                    label = "screen",
                ) { s ->
                    when (s) {
                        is Screen.Albums -> {
                            val list = albums
                            if (list != null) {
                                val shown = remember(list, hidden, pinned, sort) { arrangeAlbums(list, hidden, pinned, sort) }
                                val total = remember(list) { list.filter { it.kind == AlbumKind.Folder }.sumOf { it.count } }
                                AlbumsScreen(
                                    albums = shown,
                                    total = total,
                                    locked = locked,
                                    pinned = pinned,
                                    banner = when {
                                        crashReport != null -> ({
                                            CrashBanner(
                                                onSend = {
                                                    val send = Intent(Intent.ACTION_SEND).apply {
                                                        type = "text/plain"
                                                        putExtra(Intent.EXTRA_SUBJECT, "Gallery X crash report")
                                                        putExtra(Intent.EXTRA_TEXT, crashReport)
                                                    }
                                                    runCatching { startActivity(Intent.createChooser(send, "Send crash details")) }
                                                    com.heurix.glassfold.data.CrashLog.dismiss(this@MainActivity); crashReport = null
                                                },
                                                onClose = { com.heurix.glassfold.data.CrashLog.dismiss(this@MainActivity); crashReport = null },
                                            )
                                        })
                                        access == Access.Partial -> ({
                                            PartialBanner { permLauncher.launch(neededPermissions()) }
                                        })
                                        else -> null
                                    },
                                    query = query,
                                    onQuery = { query = it },
                                    results = results,
                                    onOpenAlbum = { openAlbum(it) },
                                    onOpenItem = { a, i -> screen = Screen.Photo(a.id, i) },
                                    onAdd = { a -> addTo(a.relativePath ?: MediaRepo.folderFor(a.name), a.name) },
                                    onToggleLock = { toggleLock(it) },
                                    onTogglePin = { a ->
                                        val on = a.id !in pinned
                                        vm.setPinned(a.id, on); say(if (on) "${a.name} pinned to the top" else "${a.name} unpinned")
                                    },
                                    onHide = { a -> vm.setHidden(a.id, true); say("${a.name} hidden. Find it under the sort button.") },
                                    onNewAlbum = { newAlbum = true },
                                    onSettings = { settings = true },
                                )
                            } else {
                                // Only on the very first open: later opens draw last time's albums at once.
                                var slow by remember { mutableStateOf(false) }
                                LaunchedEffect(Unit) { delay(700); slow = true }
                                if (slow) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(
                                        "Reading your photos…",
                                        style = TextStyle(fontFamily = Sans, fontSize = 15.sp, color = Ink.copy(alpha = 0.6f)),
                                    )
                                }
                            }
                        }
                        is Screen.AlbumView -> find(s.id)?.let { a ->
                            AlbumScreen(
                                album = a,
                                favourites = favourites,
                                onBack = { screen = Screen.Albums },
                                onAdd = if (a.kind == AlbumKind.Folder) ({ addTo(a.relativePath ?: MediaRepo.folderFor(a.name), a.name) }) else null,
                                onOpen = { i -> screen = Screen.Photo(a.id, i) },
                                actions = selectionActions,
                            )
                        }
                        is Screen.Photo -> find(s.id)?.let { a ->
                            if (a.items.isNotEmpty()) Viewer(
                                album = a,
                                start = s.index,
                                favourites = favourites,
                                onBack = { screen = if (a.id == Album.SEARCH) Screen.Albums else Screen.AlbumView(a.id) },
                                actions = viewerActions,
                                onTrim = { trimming = it },
                            )
                        }
                    }
                }
            }

            trimming?.let { item ->
                VideoTrimmer(
                    item = item,
                    onClose = { trimming = null },
                    onSaved = { msg -> trimming = null; say(msg); vm.reload(300) },
                    onError = { msg -> say(msg) },
                )
            }

            Sheet(visible = newAlbum, onDismiss = { newAlbum = false }) {
                NewAlbumForm { name ->
                    newAlbum = false
                    addTo(MediaRepo.folderFor(name), name)
                }
            }

            Sheet(visible = settings, onDismiss = { settings = false }) {
                val all = albums.orEmpty()
                val look by vm.look.collectAsState()
                SettingsSheet(
                    look = look,
                    onLook = { vm.setLook(it) },
                    sort = sort,
                    onSort = { vm.setSort(it) },
                    hidden = all.filter { it.id in hidden },
                    onUnhide = { a -> vm.setHidden(a.id, false); say("${a.name} is back on the home screen") },
                    onOpen = { a -> settings = false; openAlbum(a) },
                )
            }

            val toMove = moving
            Sheet(visible = toMove != null, onDismiss = { moving = null }) {
                if (toMove != null) {
                    val from = toMove.mapTo(HashSet()) { it.bucketId }
                    val targets = albums.orEmpty().filter { it.kind == AlbumKind.Folder && !(from.size == 1 && it.id in from) }
                    MoveSheet(toMove.size, targets) { path, name -> moveTo(toMove, path, name) }
                }
            }

            val ask = pin
            Sheet(visible = ask != null, onDismiss = { pin = null }) {
                // Keyed so a new request starts with a clean pad.
                androidx.compose.runtime.key(ask) {
                    if (ask != null) PinPad(
                        title = ask.title,
                        mode = ask.mode,
                        check = { vm.vault.checkPin(it) },
                        onCreated = { p -> vm.vault.setPin(p); pin = null; ask.onOk() },
                        onSuccess = { pin = null; ask.onOk() },
                        biometric = if (ask.mode == PinMode.Enter && canUseBiometric()) ({
                            askBiometric(ask.title) { pin = null; ask.onOk() }
                        }) else null,
                    )
                }
            }

            Toast(toast)
        }
    }
}

@Composable
private fun NoAccess(onAllow: () -> Unit, onSettings: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "Your albums live here",
            style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, color = Ink, textAlign = TextAlign.Center),
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "Gallery X needs to see your photos and videos to show them as albums. Nothing leaves your phone.",
            style = TextStyle(fontFamily = Sans, fontSize = 15.sp, color = Muted, textAlign = TextAlign.Center),
        )
        Spacer(Modifier.height(26.dp))
        Column(Modifier.widthIn(max = 360.dp).fillMaxWidth()) {
            WideButton("Allow access", onClick = onAllow)
            Spacer(Modifier.height(10.dp))
            WideButton("Open settings", dark = false, onClick = onSettings)
        }
    }
}

@Composable
private fun CrashBanner(onSend: () -> Unit, onClose: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0xFFF3E2DA))
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Gallery X closed unexpectedly last time. Send the details so it can be fixed?",
            style = TextStyle(fontFamily = Sans, fontSize = 14.sp, color = Ink),
            modifier = Modifier.weight(1f),
        )
        GlossButton(36.dp, ButtonStyle.Dark, onClick = onSend, modifier = Modifier.padding(start = 8.dp)) {
            Text(
                "Send", style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = Color.White),
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }
        androidx.compose.material3.IconButton(onClick = onClose) {
            Icon(Icons.Rounded.Close, "Dismiss", tint = Ink.copy(alpha = 0.6f), modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun PartialBanner(onAllowAll: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0xFFE7E4DE))
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "You've shared only some photos.",
            style = TextStyle(fontFamily = Sans, fontSize = 14.sp, color = Ink),
            modifier = Modifier.weight(1f),
        )
        GlossButton(36.dp, ButtonStyle.Dark, onClick = onAllowAll, modifier = Modifier.padding(start = 8.dp)) {
            Text(
                "Allow all", style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = Color.White),
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }
    }
}
