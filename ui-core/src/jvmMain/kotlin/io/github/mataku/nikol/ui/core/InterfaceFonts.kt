package io.github.mataku.nikol.ui.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.text.platform.SystemFont
import io.github.mataku.nikol.settings.core.InterfaceType
import io.github.mataku.nikol.settings.core.Settings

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
fun interfaceFontFamily(name: String?): FontFamily = when (name) {
  null -> BUNDLED_FAMILY
  SYSTEM_INTERFACE_FONT -> FontFamily.Default
  else -> FontFamily(WEIGHTS.map { (weight, _) -> SystemFont(name, weight) })
}

private val BUNDLED_FAMILY: FontFamily by lazy {
  FontFamily(WEIGHTS.map { (weight, file) -> Font("fonts/$BUNDLED_INTERFACE_FONT-$file.ttf", weight) })
}
