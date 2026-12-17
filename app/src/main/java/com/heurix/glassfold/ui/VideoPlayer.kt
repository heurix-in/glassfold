package com.heurix.glassfold.ui

import android.graphics.Color as AColor
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.heurix.glassfold.data.MediaItem
import kotlinx.coroutines.delay
import androidx.media3.common.MediaItem as PlayItem

private val speeds = listOf(1f, 1.5f, 2f, 0.5f)

/** A Media3 player that the Compose screen drives, with no built-in controls. */
@Composable
fun rememberPlayer(item: MediaItem, autoPlay: Boolean = true): ExoPlayer {
    val ctx = LocalContext.current
    val player = remember(item.id) {
        ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(PlayItem.fromUri(item.uri))
            prepare()
            playWhenReady = autoPlay
        }
    }
    // Pause when the app goes to the background, and free the decoder when the screen closes.
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, player) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_PAUSE) player.pause() }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs); player.release() }
    }
    return player
}

/** The video picture, fitted inside its box. */
@OptIn(UnstableApi::class)
@Composable
fun PlayerSurface(player: ExoPlayer, modifier: Modifier = Modifier) {
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = false
                setShutterBackgroundColor(AColor.BLACK)
                setKeepContentOnPlayerReset(true)
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                this.player = player
            }
        },
        update = { it.player = player },
        onRelease = { it.player = null },
        modifier = modifier,
    )
}

/** Plays a video inside the app, with play/pause, a seek bar, speed, mute and a trim button. Tap the picture to show or hide the controls. */
@Composable
fun VideoPlayer(item: MediaItem, onClose: () -> Unit, onTrim: (() -> Unit)? = null) {
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val player = rememberPlayer(item)
    var playingNow by remember { mutableStateOf(true) }
    var controls by remember { mutableStateOf(true) }
    var muted by remember { mutableStateOf(false) }
    var speed by remember { mutableFloatStateOf(1f) }
    var position by remember { mutableLongStateOf(0L) }
    var length by remember { mutableLongStateOf(item.durationMs) }
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    var failed by remember { mutableStateOf(false) }

    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playingNow = isPlaying }
            override fun onPlaybackStateChanged(playbackState: Int) { if (playbackState == Player.STATE_ENDED) controls = true }
            override fun onPlayerError(error: PlaybackException) { failed = true }
        }
        player.addListener(l)
        onDispose { player.removeListener(l) }
    }
    // Keep the time and seek bar moving while playing.
    LaunchedEffect(player) {
        while (true) {
            if (!dragging) position = player.currentPosition
            if (player.duration > 0) length = player.duration
            delay(if (playingNow) 200 else 500)
        }
    }
    // Hide the controls a few seconds after they appear while playing.
    LaunchedEffect(controls, playingNow) {
        if (controls && playingNow) { delay(3500); controls = false }
    }

    val label = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = Color.White)

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .clickable(remember { MutableInteractionSource() }, null) { controls = !controls },
        contentAlignment = Alignment.Center,
    ) {
        PlayerSurface(player, Modifier.fillMaxSize())

        if (failed) Text(
            "This video can't be played here.",
            style = TextStyle(fontFamily = Sans, fontSize = 16.sp, color = Color.White),
        )

        AnimatedVisibility(controls, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize()) {
                Row(
                    Modifier.align(Alignment.TopCenter).fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent)))
                        .padding(top = top + 8.dp, start = 14.dp, end = 14.dp, bottom = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlossButton(46.dp, ButtonStyle.Dark, onClick = onClose) {
                        Icon(Icons.Rounded.Close, "Close video", tint = Color.White, modifier = Modifier.size(24.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        cardTitle(item), modifier = Modifier.weight(1f),
                        style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = Color.White),
                    )
                }

                GlossButton(72.dp, ButtonStyle.Light, onClick = {
                    if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
                    if (player.isPlaying) player.pause() else player.play()
                }, modifier = Modifier.align(Alignment.Center)) {
                    Icon(
                        if (playingNow) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        if (playingNow) "Pause" else "Play", tint = Ink, modifier = Modifier.size(38.dp),
                    )
                }

                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000))))
                        .padding(start = 18.dp, end = 18.dp, top = 24.dp, bottom = bottom + 14.dp),
                ) {
                    Slider(
                        value = if (dragging) dragValue else if (length > 0) (position.toFloat() / length).coerceIn(0f, 1f) else 0f,
                        onValueChange = { dragging = true; dragValue = it; position = (it * length).toLong() },
                        onValueChangeFinished = {
                            player.seekTo((dragValue * length).toLong())
                            dragging = false
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color(0x55FFFFFF),
                        ),
                    )
                    Row(Modifier.fillMaxWidth()) {
                        Text(duration(position), style = label)
                        Spacer(Modifier.weight(1f))
                        Text(duration(length), style = label.copy(color = Color.White.copy(alpha = 0.8f)))
                    }
                    Spacer(Modifier.size(10.dp))
                    Row(Modifier.fillMaxWidth()) {
                        BarButton(if (speed == 1f) "Speed" else speedLabel(speed), Icons.Rounded.Speed, Color.White, Modifier.weight(1f)) {
                            speed = speeds[(speeds.indexOf(speed) + 1) % speeds.size]
                            player.playbackParameters = PlaybackParameters(speed)
                        }
                        BarButton(
                            if (muted) "Sound off" else "Sound on",
                            if (muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                            Color.White, Modifier.weight(1f),
                        ) {
                            muted = !muted
                            player.volume = if (muted) 0f else 1f
                        }
                        if (onTrim != null) BarButton("Trim", Icons.Rounded.ContentCut, Color.White, Modifier.weight(1f)) {
                            player.pause(); onTrim()
                        }
                    }
                }
            }
        }
    }
}

private fun speedLabel(s: Float): String = if (s % 1f == 0f) "${s.toInt()}x" else "${s}x"
