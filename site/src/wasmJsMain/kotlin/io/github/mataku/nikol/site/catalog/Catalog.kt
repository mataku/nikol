package io.github.mataku.nikol.site.catalog

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import io.github.mataku.nikol.settings.core.DEFAULT_INTERFACE_FONT_SIZE
import io.github.mataku.nikol.settings.core.InterfaceType
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.ui.core.InterfaceText
import io.github.mataku.nikol.ui.core.LocalInterfaceText
import io.github.mataku.nikol.lens.runtime.ui.LocalLensInput
import io.github.mataku.nikol.lens.runtime.ui.LocalLensShowsDocuments
import io.github.mataku.nikol.lens.runtime.ui.LocalLensTextField
import io.github.mataku.nikol.lens.runtime.ui.LensTextFieldHost
import io.github.mataku.nikol.lens.runtime.ui.LensInput
import io.github.mataku.nikol.lens.runtime.ui.LensPanelView
import io.github.mataku.nikol.ui.core.Spacing
import io.github.mataku.nikol.ui.core.crossfadeOnChange
import io.github.mataku.nikol.ui.core.mac.LocalMacColors
import io.github.mataku.nikol.ui.core.mac.MacColors
import io.github.mataku.nikol.ui.core.mac.MacSegmentedControl

private val THEMES = listOf("Dark" to Theme.DEFAULT, "Light" to Theme.LIGHT)

private val THEME_NAMES = THEMES.map { it.first }

/** The preview: the lens's panel as nikol draws it, in the theme chosen above it. */
@Composable
fun Catalog(session: CatalogSession, font: FontFamily, light: Boolean) {
  var themeIndex by remember { mutableIntStateOf(if (light) 1 else 0) }
  val theme = THEMES[themeIndex].second
  val colors = remember(theme) { MacColors.from(theme) }
  val text = remember(font) { InterfaceText(font, InterfaceType(DEFAULT_INTERFACE_FONT_SIZE)) }
  val input = remember(session) { LensInput(session::select, session::change, session::reorder) }
  // A field as a popup's search box: it sends its text as it changes and never ends by itself, which needs no keys of the popup around it.
  val field = remember(session) { LensTextFieldHost(submit = { _, _, _ -> }, cancel = {}, focused = { _, _ -> }, change = session::changeText) }
  CompositionLocalProvider(
    LocalInterfaceText provides text,
    LocalMacColors provides colors,
    LocalLensInput provides input,
    LocalLensShowsDocuments provides true,
    LocalLensTextField provides field,
  ) {
    Column(Modifier.fillMaxSize().crossfadeOnChange(theme).background(Color(0xFF000000.toInt() or theme.background))) {
      MacSegmentedControl(THEME_NAMES, themeIndex, { themeIndex = it }, text.style(text.type.body, colors.text), Modifier.padding(Spacing.s))
      LensPanelView(session.panel, theme, session::click, Modifier.fillMaxWidth().weight(1f))
    }
  }
}
