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
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.text.platform.SystemFont
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.settings.DEFAULT_INTERFACE_FONT_SIZE
import io.github.mataku.nikol.settings.InterfaceType
import io.github.mataku.nikol.settings.Settings

@Immutable
data class InterfaceText(val family: FontFamily, val type: InterfaceType, val letterSpacing: Int = 0) {
  fun style(size: Float, color: Color, weight: FontWeight? = null): TextStyle =
    TextStyle(color = color, fontSize = size.sp, fontFamily = family, fontWeight = weight, letterSpacing = (letterSpacing / 100f).em)
}

val LocalInterfaceText = staticCompositionLocalOf { InterfaceText(FontFamily.Default, InterfaceType(DEFAULT_INTERFACE_FONT_SIZE)) }

@Composable
fun rememberInterfaceText(settings: Settings): InterfaceText =
  remember(settings.interfaceFontFamily, settings.interfaceFontSize, settings.interfaceLetterSpacing) {
    InterfaceText(
      interfaceFontFamily(resolvedInterfaceFamily(settings.interfaceFontFamily)),
      InterfaceType(settings.interfaceFontSize),
      settings.interfaceLetterSpacing,
    )
  }

private val WEIGHTS = listOf(FontWeight.Normal to "Regular", FontWeight.SemiBold to "SemiBold", FontWeight.Bold to "Bold")

// Each weight is its own font: a family built from one typeface would draw SemiBold headings as synthesized bold.
@OptIn(ExperimentalTextApi::class)
internal fun interfaceFontFamily(name: String?): FontFamily = when (name) {
  null -> BUNDLED_FAMILY
  SYSTEM_INTERFACE_FONT -> FontFamily.Default
  else -> FontFamily(WEIGHTS.map { (weight, _) -> SystemFont(name, weight) })
}

private val BUNDLED_FAMILY: FontFamily by lazy {
  FontFamily(WEIGHTS.map { (weight, file) -> Font("fonts/$BUNDLED_INTERFACE_FONT-$file.ttf", weight) })
}
