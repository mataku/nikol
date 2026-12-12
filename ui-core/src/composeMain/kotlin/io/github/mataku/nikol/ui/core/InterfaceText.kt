package io.github.mataku.nikol.ui.core

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.settings.core.InterfaceType

@Immutable
data class InterfaceText(val family: FontFamily, val letterSpacing: Int = 0) {
  val type: InterfaceType get() = InterfaceType

  fun style(size: Float, color: Color, weight: FontWeight? = null): TextStyle =
    TextStyle(color = color, fontSize = size.sp, fontFamily = family, fontWeight = weight, letterSpacing = (letterSpacing / 100f).em)
}

val LocalInterfaceText = staticCompositionLocalOf { InterfaceText(FontFamily.Default) }
