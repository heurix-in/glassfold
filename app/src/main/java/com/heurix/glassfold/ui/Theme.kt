package com.heurix.glassfold.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.heurix.glassfold.R

val Sans = FontFamily(
    Font(R.font.onest_regular, FontWeight.Normal),
    Font(R.font.onest_medium, FontWeight.Medium),
    Font(R.font.onest_semibold, FontWeight.SemiBold),
)
val Mono = FontFamily(Font(R.font.jetbrainsmono_regular, FontWeight.Normal))

val Paper = Color(0xFFF3F2EF)
val PaperHi = Color(0xFFFBFAF8)
val PaperLo = Color(0xFFEBE9E4)
val Ink = Color(0xFF17161A)
val Muted = Color(0xFF8B8990)
