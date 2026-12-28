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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layoutId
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
import io.github.mataku.nikol.ui.core.mac.LocalTextFinds
import io.github.mataku.nikol.ui.core.mac.TextFinds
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
  val finds = remember { TextFinds() }
  // The same menus as every window, but what acts on the tab on screen must not reach it from here: Close closes this window, as its key does,
  // and Find searches the long field that has the keyboard.
  val menus = remember(menuBar) {
    menuBar.copy(
      onAction = { command ->
        when {
          closesTab(command) -> closeRequests++
          finds.take(command) -> Unit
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
      val command = event.chord()?.let(keys::command)
      when {
        command == null -> false
        closesTab(command) -> true.also { closeRequests++ }
        else -> finds.take(command)
      }
    },
  ) {
    CompositionLocalProvider(LocalMenuBar provides menus) { AppMenuBar() }
    val inset = remember { installTitleBar(window).height }
    WindowAppearance(window, theme)
    LaunchedEffect(frontRequests) { window.toFront() }
    Column(Modifier.fillMaxSize().hiddenUntilOpened(window).background(Color(opaque(theme.background))).padding(top = inset)) {
      CompositionLocalProvider(LocalTextFinds provides finds) { content(closeRequests, Modifier.fillMaxWidth().weight(1f)) }
    }
  }
}

private fun closesTab(command: Command): Boolean = command is Command.CloseTab || command is Command.CloseTabGroup

/**
 * Whether [command] is one of the terminal's Find commands, which a form's window hands to its long field instead: Find opens the field's bar,
 * and Find Next and Find Previous go down and up its matches. True also while no such field has the keyboard, so that the command never reaches the terminal from here.
 */
internal fun TextFinds.take(command: Command): Boolean {
  when (command) {
    Command.OpenFind -> open()
    Command.FindNext -> step(forward = true)
    Command.FindPrevious -> step(forward = false)
    else -> return false
  }
  return true
}

private val LABEL_WIDTH = 88.dp

/** A row of a form's group: its label, then its controls. */
@Composable
fun FormLine(label: String, content: @Composable RowScope.() -> Unit) {
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
    BasicText(label, Modifier.width(LABEL_WIDTH), style = TextStyle(color = LocalMacColors.current.text, fontSize = 13.sp))
    content()
  }
}

private const val FILLS = "fills"

// A few lines of a field with its label, so that a window too low for the form scrolls it rather than squeezing the field away.
private val MIN_FILLING = 160.dp

/**
 * A form's fields in a column that scrolls when the window is too low for them. The one marked with [fillsForm] takes the height the others leave,
 * so that a long text gets more room as the window grows, and scrolls in its own field rather than pushing what is under it out of sight.
 */
@Composable
fun FormFields(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
  // The height on screen, which the scrolling column under it cannot see. Read where the column is measured rather than through BoxWithConstraints,
  // which composes its content only at layout, after a form's effect has asked for the keyboard in a field that is not there yet.
  val viewport = remember { mutableIntStateOf(0) }
  // Remembered: made anew, it would be another modifier on every recomposition and measure the form again.
  val seen = remember {
    Modifier.layout { measurable, constraints ->
      // Without a height to fill, as when something asks how high the form would be, the field keeps its least.
      viewport.intValue = if (constraints.hasBoundedHeight) constraints.maxHeight else 0
      val placeable = measurable.measure(constraints)
      layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
  }
  Layout(content, modifier.then(seen).fillMaxWidth().verticalScroll(rememberScrollState())) { measurables, constraints ->
    val gap = Spacing.m.roundToPx()
    val loose = constraints.copy(minHeight = 0)
    val filling = measurables.indexOfFirst { it.layoutId == FILLS }
    val placed = arrayOfNulls<Placeable>(measurables.size)
    var used = gap * (measurables.size - 1).coerceAtLeast(0)
    measurables.forEachIndexed { index, measurable -> if (index != filling) placed[index] = measurable.measure(loose).also { used += it.height } }
    if (filling >= 0) {
      val height = (viewport.intValue - used).coerceAtLeast(MIN_FILLING.roundToPx())
      placed[filling] = measurables[filling].measure(loose.copy(minHeight = height, maxHeight = height))
      used += height
    }
    layout(constraints.maxWidth, used) {
      var y = 0
      placed.forEach { placeable ->
        placeable?.placeRelative(0, y)
        y += (placeable?.height ?: 0) + gap
      }
    }
  }
}

/** A field of several lines under its label, and under [note] when it has one. With [fills] it is the one of its [FormFields] that takes the height the others leave, which its field then has to fill. */
@Composable
fun FormArea(label: String, note: String?, fills: Boolean = false, field: @Composable () -> Unit) {
  val colors = LocalMacColors.current
  val focus = LocalFocusManager.current
  Column(Modifier.fillMaxWidth().then(if (fills) Modifier.layoutId(FILLS) else Modifier), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
    BasicText(label, style = TextStyle(color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold))
    note?.let { BasicText(it, style = TextStyle(color = colors.mutedText, fontSize = 12.sp)) }
    // Tab goes on to the next field, as in any form; a field of several lines would take it as text.
    val moves = Modifier.onPreviewKeyEvent { event ->
      if (event.key != Key.Tab) return@onPreviewKeyEvent false
      if (event.type == KeyEventType.KeyDown) focus.moveFocus(if (event.isShiftPressed) FocusDirection.Previous else FocusDirection.Next)
      true
    }
    SettingsGroup(Modifier.padding(top = Spacing.xs).then(if (fills) Modifier.weight(1f) else Modifier).then(moves), outlined = false) { field() }
  }
}
