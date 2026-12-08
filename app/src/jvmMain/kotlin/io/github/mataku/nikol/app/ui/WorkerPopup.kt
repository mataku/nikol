package io.github.mataku.nikol.app.ui

import io.github.mataku.nikol.ui.core.Corners
import io.github.mataku.nikol.ui.core.LocalInterfaceText
import io.github.mataku.nikol.ui.core.Spacing
import io.github.mataku.nikol.ui.core.mac.blocksTaps
import io.github.mataku.nikol.ui.core.mac.macTap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.ui.core.opaque

/**
 * A worker's terminal over its caller's. Escape stays with the terminal, since agents use it, so the popup closes from its button or a click
 * around it.
 */
@Composable
fun WorkerPopup(title: String, theme: Theme, onCommand: (Command) -> Unit, terminal: @Composable (Modifier) -> Unit) {
  val foreground = Color(opaque(theme.foreground))
  val type = LocalInterfaceText.current
  val text = type.style(type.type.small, foreground)
  val hide = Modifier.macTap { onCommand(Command.HideWorker) }
  Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.3f)).then(hide)) {
    Column(
      Modifier
        .fillMaxSize()
        .padding(Spacing.xl)
        .clip(Corners.surfaceShape)
        .border(1.dp, foreground.copy(alpha = 0.16f), Corners.surfaceShape)
        .background(Color(opaque(theme.background)))
        // Taken here so that a click inside the popup does not reach the backdrop and close it.
        .blocksTaps(),
    ) {
      Row(
        Modifier.fillMaxWidth().background(Color(opaque(theme.chrome))).padding(start = Spacing.m, end = Spacing.xs, top = Spacing.xs, bottom = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        BasicText(title, style = text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Box(
          Modifier.padding(start = Spacing.s).clip(Corners.controlShape).then(hide).padding(horizontal = Spacing.s, vertical = Spacing.xs),
        ) {
          BasicText("Hide", style = text.copy(color = foreground.copy(alpha = 0.8f)))
        }
      }
      terminal(Modifier.weight(1f).fillMaxWidth())
    }
  }
}
