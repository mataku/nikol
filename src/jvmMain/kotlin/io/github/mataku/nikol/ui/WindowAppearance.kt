package io.github.mataku.nikol.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.awt.ComposeWindow

@Composable
fun WindowAppearance(window: ComposeWindow, dark: Boolean) {
  LaunchedEffect(window, dark) {
    window.rootPane.putClientProperty("apple.awt.windowAppearance", if (dark) "NSAppearanceNameDarkAqua" else "NSAppearanceNameAqua")
  }
}
