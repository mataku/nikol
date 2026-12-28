package io.github.mataku.nikol.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.rememberWindowState
import io.github.mataku.nikol.app.chrome.actsOnTerminalText
import io.github.mataku.nikol.app.input.KeyMap
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.ui.core.Spacing
import io.github.mataku.nikol.ui.core.mac.AlertQuestion
import io.github.mataku.nikol.ui.core.mac.AppMenuBar
import io.github.mataku.nikol.ui.core.mac.LocalMacColors
import io.github.mataku.nikol.ui.core.mac.LocalMenuBar
import io.github.mataku.nikol.ui.core.mac.MenuBarContent
import io.github.mataku.nikol.ui.core.mac.SettingsGroup
import io.github.mataku.nikol.ui.core.opaque
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

val DISCARD_FORM = AlertQuestion("Discard what you typed?", "It has not been saved.", "Discard", returnConfirms = false, destructive = true)

/**
 * A form in a window of its own, so that the terminals stay in use while the user writes it. [content] gets the number of times the user asked to close the window,
 * by its button, Cmd+W or the menu, and closes it by a command of its own, so that it can ask first when something typed would be lost.
 */
@Composable
fun FormWindow(title: String, size: DpSize, frontRequests: Int, keys: KeyMap, menuBar: MenuBarContent<Command>, theme: Theme, content: @Composable (closeRequests: Int, Modifier) -> Unit) {
  var closeRequests by remember { mutableIntStateOf(0) }
  // The same menus as every window, but what acts on the tab on screen must not reach it from here: Close closes this window, as its key does.
  val menus = remember(menuBar) {
    menuBar.copy(
      onAction = { command ->
        when {
          closesTab(command) -> closeRequests++
          !actsOnTerminalText(command) -> menuBar.onAction(command)
        }
      },
    )
  }
  Window(
    onCloseRequest = { closeRequests++ },
    title = title,
    state = rememberWindowState(size = size),
    // Cmd+W is a menu item that closes a tab of the main window; in this window it closes the window, as in any app.
    onPreviewKeyEvent = { event ->
      (event.chord()?.let(keys::command)?.let(::closesTab) == true).also { if (it) closeRequests++ }
    },
  ) {
    CompositionLocalProvider(LocalMenuBar provides menus) { AppMenuBar() }
    val inset = remember { installTitleBar(window).height }
    WindowAppearance(window, theme)
    LaunchedEffect(frontRequests) { window.toFront() }
    Column(Modifier.fillMaxSize().hiddenUntilOpened(window).background(Color(opaque(theme.background))).padding(top = inset)) {
      content(closeRequests, Modifier.fillMaxWidth().weight(1f))
    }
  }
}

private fun closesTab(command: Command): Boolean = command is Command.CloseTab || command is Command.CloseTabGroup

private val LABEL_WIDTH = 88.dp

/** A row of a form's group: its label, then its controls. */
@Composable
fun FormLine(label: String, content: @Composable RowScope.() -> Unit) {
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
    BasicText(label, Modifier.width(LABEL_WIDTH), style = TextStyle(color = LocalMacColors.current.text, fontSize = 13.sp))
    content()
  }
}

/** A field of several lines under its label, and under [note] when it has one. */
@Composable
fun FormArea(label: String, note: String?, field: @Composable () -> Unit) {
  val colors = LocalMacColors.current
  val focus = LocalFocusManager.current
  Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
    BasicText(label, style = TextStyle(color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold))
    note?.let { BasicText(it, style = TextStyle(color = colors.mutedText, fontSize = 12.sp)) }
    // Tab goes on to the next field, as in any form; a field of several lines would take it as text.
    val moves = Modifier.onPreviewKeyEvent { event ->
      if (event.key != Key.Tab) return@onPreviewKeyEvent false
      if (event.type == KeyEventType.KeyDown) focus.moveFocus(if (event.isShiftPressed) FocusDirection.Previous else FocusDirection.Next)
      true
    }
    SettingsGroup(Modifier.padding(top = Spacing.xs).then(moves), outlined = false) { field() }
  }
}
