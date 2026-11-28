package io.github.mataku.nikol.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindow
import androidx.compose.ui.window.rememberDialogState
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.terminal.Theme

// Enter is left unbound so that Cmd+W followed by a quick Enter cannot close the tab without the text being read.
@Composable
fun CloseConfirmation(tabName: String, theme: Theme, onCommand: (Command) -> Unit) {
  val foreground = Color(opaque(theme.foreground))
  val text = TextStyle(color = foreground, fontSize = 13.sp)
  DialogWindow(
    onCloseRequest = { onCommand(Command.CancelCloseTab) },
    title = "Close Tab",
    state = rememberDialogState(size = DpSize(420.dp, 152.dp)),
    resizable = false,
    onKeyEvent = {
      if (it.type == KeyEventType.KeyDown && it.key == Key.Escape) {
        onCommand(Command.CancelCloseTab)
        true
      } else {
        false
      }
    },
  ) {
    Column(Modifier.fillMaxSize().background(Color(opaque(theme.background))).padding(Spacing.l)) {
      BasicText("An agent is running in \"$tabName\". Closing the tab ends it.", style = text)
      Spacer(Modifier.weight(1f))
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.s, Alignment.End)) {
        DialogButton("Cancel", text) { onCommand(Command.CancelCloseTab) }
        DialogButton("Close", text) { onCommand(Command.ConfirmCloseTab) }
      }
    }
  }
}
