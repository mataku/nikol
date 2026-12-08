package io.github.mataku.nikol.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.awt.ComposeWindow
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.ui.core.opaque

// A Compose window is a JFrame, and its appearance is set only through the root pane's client property.
// In SideEffect rather than LaunchedEffect: the window shows right after its first composition, before Skia draws a frame, and until then the window's own background and appearance are what is seen.
@Suppress("ForbiddenApi")
@Composable
fun WindowAppearance(window: ComposeWindow, theme: Theme) {
  val background = remember(theme.background) { java.awt.Color(opaque(theme.background), true) }
  SideEffect {
    if (window.background != background) {
      window.background = background
      window.contentPane.background = background
    }
    val appearance = if (theme.isDark) "NSAppearanceNameDarkAqua" else "NSAppearanceNameAqua"
    if (window.rootPane.getClientProperty("apple.awt.windowAppearance") != appearance) {
      window.rootPane.putClientProperty("apple.awt.windowAppearance", appearance)
    }
  }
}
