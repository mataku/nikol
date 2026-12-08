package io.github.mataku.nikol.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.graphics.graphicsLayer
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent

/** Draws nothing of the content until [window] is on screen, so that only the window's background shows before it. */
// A frame drawn before the window shows can come on screen displaced when it opens, so that the content seems to move into place; the window's background is already the theme's.
@Composable
fun Modifier.hiddenUntilOpened(window: ComposeWindow): Modifier {
  val opened = remember(window) { mutableStateOf(window.isShowing) }
  DisposableEffect(window) {
    val listener = object : WindowAdapter() {
      override fun windowOpened(e: WindowEvent) {
        opened.value = true
      }
    }
    window.addWindowListener(listener)
    if (window.isShowing) opened.value = true
    onDispose { window.removeWindowListener(listener) }
  }
  return graphicsLayer { alpha = if (opened.value) 1f else 0f }
}
