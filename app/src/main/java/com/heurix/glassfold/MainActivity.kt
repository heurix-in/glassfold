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
        setContent { App() }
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
            override fun onChange(selfChange: Boolean) { vm.reload(400) }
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

        var access by remember { mutableStateOf(Access.Unknown) }
        var screen by remember { mutableStateOf<Screen>(Screen.Albums) }
        var toast by remember { mutableStateOf<String?>(null) }
        var pin by remember { mutableStateOf<PinAsk?>(null) }
        var newAlbum by remember { mutableStateOf(false) }
        var pickTarget by remember { mutableStateOf<Pair<String, String>?>(null) } // folder path to album name

        fun say(s: String) { toast = s }
        LaunchedEffect(toast) { if (toast != null) { delay(2400); toast = null } }

        fun refreshAccess() {
            access = currentAccess()
            if (access != Access.None) { watchMedia(vm); vm.reload() }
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

        val deleter = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
            if (r.resultCode == Activity.RESULT_OK) { say("Deleted"); vm.reload(300) }
        }
        fun delete(item: MediaItem) {
            try {
                if (Build.VERSION.SDK_INT >= 30) {
                    val pi = MediaStore.createDeleteRequest(contentResolver, listOf(item.uri))
                    deleter.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                } else {
                    contentResolver.delete(item.uri, null, null)
                    say("Deleted"); vm.reload(300)
                }
            } catch (e: RecoverableSecurityException) {
                deleter.launch(IntentSenderRequest.Builder(e.userAction.actionIntent.intentSender).build())
            } catch (e: Exception) {
                say("Couldn't delete that one")
            }
        }

        fun share(item: MediaItem) {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = item.mime
                putExtra(Intent.EXTRA_STREAM, item.uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(send, null))
        }

        fun play(item: MediaItem) {
            val view = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(item.uri, item.mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            try { startActivity(view) } catch (e: ActivityNotFoundException) { say("No video player found") }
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

        fun find(id: Long) = albums?.firstOrNull { it.id == id }

        BackHandler(enabled = pin != null || newAlbum || screen != Screen.Albums) {
            when {
                pin != null -> pin = null
                newAlbum -> newAlbum = false
                else -> when (val s = screen) {
                    is Screen.Photo -> screen = Screen.AlbumView(s.id)
                    else -> screen = Screen.Albums
                }
            }
        }

        // The album or photo on screen may disappear (deleted, moved): fall back gracefully.
        LaunchedEffect(albums, screen) {
            val s = screen
            val list = albums ?: return@LaunchedEffect
            when (s) {
                is Screen.AlbumView -> if (list.none { it.id == s.id }) screen = Screen.Albums
                is Screen.Photo -> {
                    val a = list.firstOrNull { it.id == s.id }
                    if (a == null) screen = Screen.Albums
                    else if (s.index >= a.items.size) {
                        screen = if (a.items.isEmpty()) Screen.AlbumView(s.id) else Screen.Photo(s.id, a.items.size - 1)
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
                        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
                    },
                )
                else -> AnimatedContent(
                    targetState = screen,
                    contentKey = { s -> when (s) { is Screen.Albums -> "a"; is Screen.AlbumView -> "v${s.id}"; is Screen.Photo -> "p${s.id}" } },
                    transitionSpec = { (fadeIn(tween(260)) + scaleIn(tween(320), initialScale = 0.96f)) togetherWith fadeOut(tween(180)) },
                    label = "screen",
                ) { s ->
                    when (s) {
                        is Screen.Albums -> {
                            val list = albums
                            if (list != null) AlbumsScreen(
                                albums = list,
                                locked = locked,
                                banner = if (access == Access.Partial) ({
                                    PartialBanner { permLauncher.launch(neededPermissions()) }
                                }) else null,
                                onOpenAlbum = { openAlbum(it) },
                                onOpenItem = { a, i -> screen = Screen.Photo(a.id, i) },
                                onAdd = { a -> addTo(a.relativePath ?: MediaRepo.folderFor(a.name), a.name) },
                                onToggleLock = { toggleLock(it) },
                                onNewAlbum = { newAlbum = true },
                            )
                        }
                        is Screen.AlbumView -> find(s.id)?.let { a ->
                            AlbumScreen(
                                album = a,
                                onBack = { screen = Screen.Albums },
                                onAdd = { addTo(a.relativePath ?: MediaRepo.folderFor(a.name), a.name) },
                                onOpen = { i -> screen = Screen.Photo(a.id, i) },
                            )
                        }
                        is Screen.Photo -> find(s.id)?.let { a ->
                            if (a.items.isNotEmpty()) Viewer(
                                album = a,
                                start = s.index,
                                onBack = { screen = Screen.AlbumView(a.id) },
                                onPlay = { play(it) },
                                onShare = { share(it) },
                                onDelete = { delete(it) },
                            )
                        }
                    }
                }
            }

            Sheet(visible = newAlbum, onDismiss = { newAlbum = false }) {
                NewAlbumForm { name ->
                    newAlbum = false
                    addTo(MediaRepo.folderFor(name), name)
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
            "Glassfold needs to see your photos and videos to show them as albums. Nothing leaves your phone.",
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
