package io.github.mataku.nikol.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindow
import androidx.compose.ui.window.rememberDialogState
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.state.PendingPaste
import io.github.mataku.nikol.terminal.Theme

private const val PREVIEW_LINES = 8

@Composable
fun PasteConfirmation(pending: PendingPaste, theme: Theme, onCommand: (Command) -> Unit) {
  val foreground = Color(opaque(theme.foreground))
  val text = TextStyle(color = foreground, fontSize = 13.sp)
  DialogWindow(
    onCloseRequest = { onCommand(Command.CancelPaste) },
    title = "Paste",
    state = rememberDialogState(size = DpSize(520.dp, 300.dp)),
    resizable = false,
    onKeyEvent = {
      if (it.type == KeyEventType.KeyDown && it.key == Key.Escape) {
        onCommand(Command.CancelPaste)
        true
      } else {
        false
      }
    },
  ) {
    Column(Modifier.fillMaxSize().background(Color(opaque(theme.background))).padding(Spacing.l)) {
      BasicText("This text may run a command as soon as it is pasted.", style = text)
      Spacer(Modifier.height(Spacing.m))
      BasicText(
        pending.text.lines().take(PREVIEW_LINES).joinToString("\n"),
        modifier = Modifier.fillMaxWidth().weight(1f).border(1.dp, foreground.copy(alpha = 0.3f)).padding(Spacing.s),
        style = text.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
        overflow = TextOverflow.Ellipsis,
      )
      Spacer(Modifier.height(Spacing.m))
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.s, Alignment.End)) {
        DialogButton("Cancel", text) { onCommand(Command.CancelPaste) }
        DialogButton("Paste", text) { onCommand(Command.ConfirmPaste) }
      }
    }
  }
}

@Composable
internal fun DialogButton(label: String, style: TextStyle, onClick: () -> Unit) {
  Box(Modifier.border(1.dp, style.color.copy(alpha = 0.5f)).clickable(onClick = onClick).padding(horizontal = Spacing.l, vertical = Spacing.s)) {
    BasicText(label, style = style)
  }
}
