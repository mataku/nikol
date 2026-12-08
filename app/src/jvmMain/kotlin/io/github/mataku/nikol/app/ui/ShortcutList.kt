package io.github.mataku.nikol.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.app.input.KeyMap
import io.github.mataku.nikol.app.input.PaletteEntry
import io.github.mataku.nikol.app.input.PaletteKey
import io.github.mataku.nikol.app.input.movedSelection
import io.github.mataku.nikol.app.input.paletteEntries
import io.github.mataku.nikol.app.input.paletteKey
import io.github.mataku.nikol.app.input.paletteMatches
import io.github.mataku.nikol.app.input.paletteSubmitted
import io.github.mataku.nikol.app.input.shortcutListCommands
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.ui.core.Corners
import io.github.mataku.nikol.ui.core.LocalInterfaceText
import io.github.mataku.nikol.ui.core.Spacing
import io.github.mataku.nikol.ui.core.mac.blocksTaps
import io.github.mataku.nikol.ui.core.mac.macTap
import io.github.mataku.nikol.ui.core.opaque
import kotlinx.coroutines.flow.filterNotNull

private val LIST_WIDTH = 520.dp
private const val LIST_MAX_HEIGHT = 0.7f

/** Every command with its key, filtered by what is typed, over the window; Return runs the selected one. */
@Composable
fun ShortcutList(keys: KeyMap, theme: Theme, topInset: Dp, onCommand: (Command) -> Unit) {
  val foreground = Color(opaque(theme.foreground))
  val muted = foreground.copy(alpha = 0.6f)
  val type = LocalInterfaceText.current
  val text = type.style(type.type.body, foreground)
  val entries = remember(keys) { paletteEntries(keys) }
  val field = remember { TextFieldState() }
  val empty by remember { derivedStateOf { field.text.isEmpty() } }
  var query by remember { mutableStateOf("") }
  var selected by remember { mutableIntStateOf(0) }
  val matches = remember(entries, query) { paletteMatches(entries, query) }
  val listState = rememberLazyListState()
  val focusRequester = remember { FocusRequester() }
  LaunchedEffect(Unit) { focusRequester.requestFocus() }
  LaunchedEffect(field) {
    // The query waits for the IME to commit, so that half-typed readings do not filter the list.
    snapshotFlow { field.text.toString().takeIf { field.composition == null } }
      .filterNotNull()
      .collect {
        query = it
        selected = 0
      }
  }
  LaunchedEffect(selected, matches) {
    val info = listState.layoutInfo
    val shown = info.visibleItemsInfo.filter { it.offset >= info.viewportStartOffset && it.offset + it.size <= info.viewportEndOffset }
    when {
      shown.isEmpty() || selected < shown.first().index -> listState.scrollToItem(selected)
      selected > shown.last().index -> listState.scrollToItem(selected - shown.size + 1)
    }
  }
  val run = { entry: PaletteEntry -> shortcutListCommands(entry.command).forEach(onCommand) }
  BoxWithConstraints(
    Modifier
      .fillMaxSize()
      .background(Color.Black.copy(alpha = 0.4f))
      .macTap { onCommand(Command.HideShortcuts) }
      .padding(top = topInset + POPUP_TOP),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      Modifier
        .width(minOf(LIST_WIDTH, maxWidth - POPUP_MARGIN * 2))
        .heightIn(max = (maxHeight + topInset + POPUP_TOP) * LIST_MAX_HEIGHT)
        .shadow(12.dp, Corners.surfaceShape, clip = false)
        .background(Color(opaque(theme.chrome)), Corners.surfaceShape)
        .border(0.5.dp, theme.outline?.let { Color(opaque(it)) } ?: foreground.copy(alpha = 0.18f), Corners.surfaceShape)
        .blocksTaps()
        .testTag("shortcut-list"),
    ) {
      Box(Modifier.fillMaxWidth().padding(horizontal = Spacing.l, vertical = Spacing.m)) {
        if (empty) BasicText("Run a command", style = text.copy(color = muted))
        BasicTextField(
          field,
          lineLimits = TextFieldLineLimits.SingleLine,
          textStyle = text,
          cursorBrush = SolidColor(foreground),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("shortcut-filter")
            .focusRequester(focusRequester)
            .onPreviewKeyEvent { event ->
              val chord = event.chord() ?: return@onPreviewKeyEvent false
              when (val routed = paletteKey(keys, chord, composing = field.composition != null)) {
                is PaletteKey.Run -> routed.commands.forEach(onCommand)
                is PaletteKey.Move -> selected = movedSelection(selected, routed.delta, matches.size)
                PaletteKey.Submit -> paletteSubmitted(entries, query, field.text.toString(), selected)?.let(run)
                PaletteKey.Ignore -> Unit
                PaletteKey.ToField -> return@onPreviewKeyEvent false
              }
              true
            },
        )
      }
      Box(Modifier.fillMaxWidth().height(0.5.dp).background(foreground.copy(alpha = 0.18f)))
      if (matches.isEmpty()) {
        BasicText(
          "No commands",
          style = text.copy(color = muted),
          modifier = Modifier.padding(horizontal = Spacing.l, vertical = Spacing.m).testTag("shortcut-none"),
        )
      }
      LazyColumn(Modifier.fillMaxWidth().padding(vertical = Spacing.s), state = listState) {
        itemsIndexed(matches, key = { _, entry -> entry.command.toString() }) { index, entry ->
          PaletteRow(entry, index == selected, text, muted, foreground) { run(entry) }
        }
      }
    }
  }
}

@Composable
private fun PaletteRow(entry: PaletteEntry, isSelected: Boolean, text: TextStyle, muted: Color, foreground: Color, onTap: () -> Unit) {
  Row(
    Modifier
      .fillMaxWidth()
      .padding(horizontal = Spacing.s)
      .background(if (isSelected) foreground.copy(alpha = 0.12f) else Color.Transparent, Corners.controlShape)
      .macTap(onTap)
      .padding(horizontal = Spacing.s, vertical = Spacing.s)
      .testTag("shortcut-row"),
    horizontalArrangement = Arrangement.spacedBy(Spacing.m),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    BasicText(entry.description, style = text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    BasicText(entry.keyLabel, style = text.copy(color = muted), maxLines = 1)
  }
}
