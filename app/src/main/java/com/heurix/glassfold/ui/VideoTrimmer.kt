package com.heurix.glassfold.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import com.heurix.glassfold.data.MediaItem
import com.heurix.glassfold.data.VideoTrim
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val FRAMES = 8

/**
 * Cut a video: drag the two handles to keep a part of it, optionally drop the sound, then save it
 * as a new video next to the original. The original stays as it is.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoTrimmer(item: MediaItem, onClose: () -> Unit, onSaved: (String) -> Unit, onError: (String) -> Unit) {
    val ctx = LocalContext.current
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val player = rememberPlayer(item, autoPlay = false)
    val scope = rememberCoroutineScope()

    var length by remember { mutableLongStateOf(item.durationMs.coerceAtLeast(1L)) }
    var range by remember { mutableStateOf(0f..1f) }
    var position by remember { mutableLongStateOf(0L) }
    var playingNow by remember { mutableStateOf(false) }
    var mute by remember { mutableStateOf(false) }
    var progress by remember { mutableIntStateOf(-1) }
    var job by remember { mutableStateOf<Job?>(null) }
    val saving = job != null

    val startMs = (range.start * length).toLong()
    val endMs = (range.endInclusive * length).toLong()

    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playingNow = isPlaying }
        }
        player.addListener(l)
        onDispose { player.removeListener(l) }
    }
    // Keep the preview inside the chosen part, looping back to its start.
    LaunchedEffect(player) {
        while (true) {
            if (player.duration > 0) length = player.duration
            position = player.currentPosition
            val s = (range.start * length).toLong()
            val e = (range.endInclusive * length).toLong()
            if (player.isPlaying && position >= e) player.seekTo(s)
            delay(if (playingNow) 60 else 300)
        }
    }

    val white = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = Color.White)

    Box(Modifier.fillMaxSize().background(Color(0xFF0D0D0F))) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(top = top + 8.dp, start = 14.dp, end = 14.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlossButton(46.dp, ButtonStyle.Dark, onClick = { job?.cancel(); onClose() }) {
                    Icon(Icons.Rounded.Close, "Close trim", tint = Color.White, modifier = Modifier.size(24.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Trim video", style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = Color.White))
                    Text("Saved as a new copy. The original stays.", style = white.copy(fontSize = 13.sp, color = Color.White.copy(alpha = 0.7f)))
                }
            }

            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                PlayerSurface(player, Modifier.fillMaxSize())
                if (!playingNow && !saving) GlossButton(64.dp, ButtonStyle.Light, onClick = {
                    if (position < startMs || position >= endMs) player.seekTo(startMs)
                    player.play()
                }) {
                    Icon(Icons.Rounded.PlayArrow, "Play the kept part", tint = Ink, modifier = Modifier.size(34.dp))
                }
            }

            Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = bottom + 16.dp)) {
                // Frames along the video, with the range handles over them.
                Box(Modifier.fillMaxWidth().height(64.dp), contentAlignment = Alignment.Center) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp).height(52.dp).clip(RoundedCornerShape(12.dp))) {
                        for (i in 0 until FRAMES) {
                            val at = length * i / FRAMES + length / (FRAMES * 2)
                            val req = remember(item.id, i, length) {
                                ImageRequest.Builder(ctx).data(item.uri).videoFrameMillis(at).size(160).build()
                            }
                            AsyncImage(
                                model = req, contentDescription = null, contentScale = ContentScale.Crop,
                                modifier = Modifier.weight(1f).height(52.dp).background(Color(0xFF26252A)),
                            )
                        }
                    }
                    RangeSlider(
                        value = range,
                        onValueChange = { r ->
                            // Keep at least half a second.
                            val minGap = (500f / length).coerceAtMost(1f)
                            if (r.endInclusive - r.start >= minGap) {
                                if (r.start != range.start) player.seekTo((r.start * length).toLong())
                                else if (r.endInclusive != range.endInclusive) player.seekTo((r.endInclusive * length).toLong())
                                range = r
                            }
                        },
                        enabled = !saving,
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = Color(0x66FFFFFF),
                            inactiveTrackColor = Color(0xAA000000),
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth()) {
                    Text("${duration(startMs)} to ${duration(endMs)}", style = white)
                    Spacer(Modifier.weight(1f))
                    Text("Keeps ${duration(endMs - startMs)}", style = white.copy(color = Color.White.copy(alpha = 0.75f)))
                }
                Spacer(Modifier.height(14.dp))

                if (saving) {
                    Text(if (progress >= 0) "Saving… $progress%" else "Saving…", style = white)
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { (progress.coerceAtLeast(0)) / 100f },
                        color = Color.White, trackColor = Color(0x33FFFFFF),
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    )
                    Spacer(Modifier.height(14.dp))
                }

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    BarButton(
                        if (playingNow) "Pause" else "Play",
                        if (playingNow) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        Color.White, Modifier.weight(1f),
                    ) {
                        if (playingNow) player.pause() else {
                            if (position < startMs || position >= endMs) player.seekTo(startMs)
                            player.play()
                        }
                    }
                    BarButton(
                        if (mute) "No sound" else "Keep sound",
                        if (mute) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                        Color.White, Modifier.weight(1f),
                    ) {
                        mute = !mute
                        player.volume = if (mute) 0f else 1f
                    }
                    GlossButton(
                        52.dp, ButtonStyle.Light,
                        onClick = {
                            if (saving) { job?.cancel(); job = null; progress = -1; return@GlossButton }
                            player.pause()
                            progress = 0
                            job = scope.launch {
                                try {
                                    VideoTrim.save(ctx, item, startMs, endMs, mute) { progress = it }
                                    job = null
                                    onSaved("Saved the cut next to the original")
                                } catch (e: kotlinx.coroutines.CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    job = null
                                    progress = -1
                                    onError(e.message ?: "Couldn't save the cut")
                                }
                            }
                        },
                        modifier = Modifier.weight(1.4f).height(52.dp),
                    ) {
                        Text(
                            if (saving) "Cancel" else "Save copy",
                            style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = Ink),
                        )
                    }
                }
            }
        }
    }
}
