package io.github.mataku.nikol.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.SystemFont
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.settings.DEFAULT_INTERFACE_FONT_SIZE
import io.github.mataku.nikol.settings.InterfaceType
import io.github.mataku.nikol.settings.Settings

@Immutable
data class InterfaceText(val family: FontFamily, val type: InterfaceType) {
  fun style(size: Float, color: Color, weight: FontWeight? = null): TextStyle =
    TextStyle(color = color, fontSize = size.sp, fontFamily = family, fontWeight = weight)
}

val LocalInterfaceText = staticCompositionLocalOf { InterfaceText(FontFamily.Default, InterfaceType(DEFAULT_INTERFACE_FONT_SIZE)) }

@Composable
fun rememberInterfaceText(settings: Settings): InterfaceText =
  remember(settings.interfaceFontFamily, settings.interfaceFontSize) {
    InterfaceText(interfaceFontFamily(resolvedInterfaceFamily(settings.interfaceFontFamily)), InterfaceType(settings.interfaceFontSize))
  }

// Each weight is its own SystemFont: a family built from one typeface would draw SemiBold headings as synthesized bold.
@OptIn(ExperimentalTextApi::class)
private fun interfaceFontFamily(name: String?): FontFamily =
  if (name == null) FontFamily.Default else FontFamily(listOf(FontWeight.Normal, FontWeight.SemiBold, FontWeight.Bold).map { SystemFont(name, it) })
