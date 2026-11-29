package io.github.mataku.nikol.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.awt.ComposeWindow

// A Compose window is a JFrame, and its appearance is set only through the root pane's client property.
@Suppress("ForbiddenApi")
@Composable
fun WindowAppearance(window: ComposeWindow, dark: Boolean) {
  LaunchedEffect(window, dark) {
    window.rootPane.putClientProperty("apple.awt.windowAppearance", if (dark) "NSAppearanceNameDarkAqua" else "NSAppearanceNameAqua")
  }
}
