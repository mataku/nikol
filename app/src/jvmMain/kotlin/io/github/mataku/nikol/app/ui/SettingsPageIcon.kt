package io.github.mataku.nikol.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalDensity
import io.github.mataku.nikol.ui.core.Spacing
import org.jetbrains.compose.resources.decodeToSvgPainter
import androidx.compose.ui.unit.Density
import io.github.mataku.nikol.app.state.SettingsPage

// Drawn by nikol rather than taken from SF Symbols, whose license allows them only in Apple's own toolkits.
@Composable
fun SettingsPageIcon(page: SettingsPage, color: Color, modifier: Modifier = Modifier) {
  val density = LocalDensity.current
  val painter = remember(page, density) { settingsPageIcon(page, density) }
  if (painter == null) {
    Spacer(modifier.size(PAGE_ICON_SIZE))
    return
  }
  Image(painter, contentDescription = null, modifier.size(PAGE_ICON_SIZE), colorFilter = ColorFilter.tint(color))
}

internal fun settingsPageIcon(page: SettingsPage, density: Density): Painter? =
  SettingsPage::class.java.classLoader.getResourceAsStream("settings-icons/${page.name.lowercase()}.svg")?.use { it.readBytes() }?.decodeToSvgPainter(density)

val PAGE_ICON_SIZE = Spacing.grid(5)
