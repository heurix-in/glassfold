package com.heurix.glassfold.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Bottom sheet with a dimmed backdrop, styled like the folders. */
@Composable
fun BoxScope.Sheet(visible: Boolean, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.matchParentSize()) {
        Box(
            Modifier.fillMaxSize().background(Color(0x40141216))
                .clickable(remember { MutableInteractionSource() }, null, onClick = onDismiss)
        )
    }
    AnimatedVisibility(
        visible,
        enter = slideInVertically(tween(420)) { it },
        exit = slideOutVertically(tween(300)) { it },
        modifier = Modifier.align(Alignment.BottomCenter),
    ) {
        Column(
            Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .shadow(30.dp, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(Color(0xF7FAF9F7))
                .clickable(remember { MutableInteractionSource() }, null) {}
                .navigationBarsPadding()
                .imePadding()
                .padding(start = 22.dp, end = 22.dp, top = 12.dp, bottom = 26.dp),
        ) {
            Box(
                Modifier.align(Alignment.CenterHorizontally).size(40.dp, 5.dp).clip(CircleShape).background(Color(0x22000000))
            )
            Spacer(Modifier.height(16.dp))
            content()
        }
    }
}

@Composable
fun SheetTitle(title: String, sub: String) {
    Text(title, style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 21.sp, color = Ink))
    Spacer(Modifier.height(4.dp))
    Text(sub, style = TextStyle(fontFamily = Sans, fontSize = 14.sp, color = Ink.copy(alpha = 0.65f)))
    Spacer(Modifier.height(18.dp))
}

@Composable
fun WideButton(text: String, dark: Boolean = true, onClick: () -> Unit) {
    GlossButton(
        size = 52.dp, style = if (dark) ButtonStyle.Dark else ButtonStyle.Light, onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(52.dp),
    ) {
        Text(text, style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 16.sp, color = if (dark) Color.White else Ink))
    }
}

enum class PinMode { Create, Enter }

/**
 * PIN pad. In Create mode it asks twice. In Enter mode it checks the PIN, and offers the
 * fingerprint or face unlock when the phone has one.
 */
@Composable
fun ColumnScope.PinPad(
    title: String,
    mode: PinMode,
    check: (String) -> Boolean,
    onCreated: (String) -> Unit,
    onSuccess: () -> Unit,
    biometric: (() -> Unit)?,
) {
    var entry by remember { mutableStateOf("") }
    var first by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf(false) }
    val shake = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) { biometric?.invoke() }

    val sub = when {
        error && mode == PinMode.Enter -> "Wrong PIN, try again"
        error -> "PINs didn't match, start again"
        mode == PinMode.Create && first == null -> "Choose a 4-digit PIN for locked albums"
        mode == PinMode.Create -> "Enter the same PIN again"
        else -> "Enter your PIN"
    }
    SheetTitle(title, sub)

    fun fail() {
        error = true
        entry = ""
        scope.launch {
            for (v in listOf(14f, -12f, 8f, -4f, 0f)) shake.animateTo(v, tween(55))
        }
    }

    fun complete(pin: String) {
        when (mode) {
            PinMode.Enter -> if (check(pin)) onSuccess() else fail()
            PinMode.Create -> {
                val f = first
                if (f == null) { first = pin; entry = "" }
                else if (f == pin) onCreated(pin)
                else { first = null; fail() }
            }
        }
    }

    Row(
        Modifier.align(Alignment.CenterHorizontally).graphicsLayer { translationX = shake.value * density },
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        repeat(4) { i ->
            Box(
                Modifier.size(14.dp).clip(CircleShape)
                    .background(if (i < entry.length) Ink else Color.Transparent)
                    .border(1.5.dp, Ink, CircleShape)
            )
        }
    }
    Spacer(Modifier.height(22.dp))
    val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "bio", "0", "del")
    keys.chunked(3).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            row.forEach { k ->
                Box(Modifier.weight(1f)) {
                    if (k == "bio" && biometric == null) return@Box
                    GlossButton(
                        size = 58.dp, style = ButtonStyle.Light,
                        onClick = {
                            when (k) {
                                "del" -> entry = entry.dropLast(1)
                                "bio" -> biometric?.invoke()
                                else -> if (entry.length < 4) {
                                    error = false
                                    entry += k
                                    if (entry.length == 4) {
                                        val pin = entry
                                        scope.launch { delay(120); complete(pin) }
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(58.dp),
                    ) {
                        when (k) {
                            "del" -> Icon(Icons.AutoMirrored.Rounded.Backspace, "Delete", tint = Ink, modifier = Modifier.size(22.dp))
                            "bio" -> Icon(Icons.Rounded.Fingerprint, "Use fingerprint", tint = Ink, modifier = Modifier.size(26.dp))
                            else -> Text(k, style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 23.sp, color = Ink))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
fun ColumnScope.NewAlbumForm(onCreate: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var bad by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(350); runCatching { focus.requestFocus() } }
    SheetTitle("New album", if (bad) "Give the album a name first" else "Name it, then pick the photos to put in it")
    fun go() { if (name.isBlank()) bad = true else onCreate(name.trim()) }
    BasicTextField(
        value = name,
        onValueChange = { if (it.length <= 40) { name = it; bad = false } },
        singleLine = true,
        textStyle = TextStyle(fontFamily = Sans, fontSize = 17.sp, color = Ink),
        cursorBrush = SolidColor(Ink),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { go() }),
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
        decorationBox = { inner ->
            Box(
                Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(17.dp)).background(Color.White)
                    .border(1.dp, if (bad) Color(0xFFE0605A) else Color(0x1A000000), RoundedCornerShape(17.dp))
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (name.isEmpty()) Text("Album name", style = TextStyle(fontFamily = Sans, fontSize = 17.sp, color = Muted))
                inner()
            }
        },
    )
    Spacer(Modifier.height(14.dp))
    WideButton("Choose photos") { go() }
    Spacer(Modifier.height(10.dp))
    Text(
        "Photos are copied into the new album. The originals stay where they are.",
        style = TextStyle(fontFamily = Sans, fontSize = 13.sp, color = Muted, textAlign = TextAlign.Center),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Small dark pill message at the bottom of the screen. */
@Composable
fun BoxScope.Toast(text: String?) {
    AnimatedVisibility(
        text != null,
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
        modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 28.dp),
    ) {
        Box(
            Modifier.shadow(12.dp, RoundedCornerShape(15.dp)).clip(RoundedCornerShape(15.dp))
                .background(Color(0xFF18171A)).padding(horizontal = 18.dp, vertical = 11.dp)
        ) {
            Text(text ?: "", style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = Color.White))
        }
    }
}
