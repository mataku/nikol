package io.github.mataku.nikol.ui

import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.state.AppState
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.terminal.Theme

val SIDEBAR_WIDTH = 200.dp
private val HEADER_BUTTON_SIZE = 22.dp

// Taps go through pointerInput rather than clickable: clickable is focusable and could keep the focus away from the terminal.
@Composable
fun Sidebar(state: AppState, theme: Theme, onCommand: (Command) -> Unit, modifier: Modifier = Modifier) {
  val foreground = Color(opaque(theme.foreground))
  val text = TextStyle(color = foreground, fontSize = 13.sp)
  Column(modifier.background(Color(opaque(theme.background))).background(foreground.copy(alpha = 0.05f))) {
    Row(
      Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      BasicText(
        "Workspaces",
        style = text.copy(color = foreground.copy(alpha = 0.7f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
        modifier = Modifier.weight(1f),
      )
      Box(
        Modifier.size(HEADER_BUTTON_SIZE).pointerInput(Unit) { detectTapGestures { onCommand(Command.CreateWorkspace()) } },
        contentAlignment = Alignment.Center,
      ) {
        BasicText("+", style = text.copy(color = foreground.copy(alpha = 0.8f), fontSize = 16.sp))
      }
    }
    LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(vertical = 6.dp)) {
      itemsIndexed(state.workspaces, key = { _, workspace -> workspace.id.value }) { index, workspace ->
        val title = state.terminals[workspace.terminal]?.title?.ifEmpty { null } ?: "Workspace ${index + 1}"
        ContextMenuArea(items = { listOf(ContextMenuItem("Close Workspace") { onCommand(Command.CloseWorkspace(workspace.id)) }) }) {
          Box(
            Modifier
              .fillMaxWidth()
              .padding(horizontal = 6.dp)
              .background(if (workspace.id == state.activeWorkspace) foreground.copy(alpha = 0.14f) else Color.Transparent)
              .pointerInput(workspace.id) { detectTapGestures { onCommand(Command.SelectWorkspace(workspace.id)) } }
              .padding(horizontal = 10.dp, vertical = 7.dp),
          ) {
            BasicText(title, style = text, maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
        }
      }
    }
  }
}
