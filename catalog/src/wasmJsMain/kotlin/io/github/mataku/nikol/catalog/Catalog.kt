package io.github.mataku.nikol.catalog

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.settings.DEFAULT_INTERFACE_FONT_SIZE
import io.github.mataku.nikol.settings.InterfaceType
import io.github.mataku.nikol.terminal.Theme
import io.github.mataku.nikol.ui.InterfaceText
import io.github.mataku.nikol.ui.LocalInterfaceText
import io.github.mataku.nikol.ui.LocalModInput
import io.github.mataku.nikol.ui.ModInput
import io.github.mataku.nikol.ui.ModPanelView
import io.github.mataku.nikol.ui.Spacing
import io.github.mataku.nikol.ui.mac.LocalMacColors
import io.github.mataku.nikol.ui.mac.MacColors
import io.github.mataku.nikol.ui.mac.MacSegmentedControl

private val THEMES = listOf("Dark" to Theme.DEFAULT, "Light" to Theme.LIGHT)

private val PANEL_WIDTH = 320.dp

@Composable
fun Catalog(session: CatalogSession, font: FontFamily) {
  var themeIndex by remember { mutableStateOf(0) }
  val theme = THEMES[themeIndex].second
  val colors = remember(theme) { MacColors.from(theme) }
  val text = remember(font) { InterfaceText(font, InterfaceType(DEFAULT_INTERFACE_FONT_SIZE)) }
  val input = remember(session) { ModInput(session::select, session::change) }
  CompositionLocalProvider(LocalInterfaceText provides text, LocalMacColors provides colors, LocalModInput provides input) {
    Column(
      Modifier.fillMaxSize().background(Color(0xFF000000.toInt() or theme.background)).padding(Spacing.l),
      verticalArrangement = Arrangement.spacedBy(Spacing.l),
    ) {
      MacSegmentedControl(THEMES.map { it.first }, themeIndex, { themeIndex = it }, text.style(text.type.body, colors.text))
      ModPanelView(session.panel, theme, session::click, Modifier.width(PANEL_WIDTH).fillMaxHeight())
    }
  }
}
