package io.github.mataku.nikol.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import io.github.mataku.nikol.persist.AgentApp
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.state.NewTabItem
import io.github.mataku.nikol.state.menuStep
import io.github.mataku.nikol.terminal.Theme
import io.github.mataku.nikol.ui.mac.MacColors
import io.github.mataku.nikol.ui.mac.popupFill

private val MENU_WIDTH = Spacing.grid(65)
private val ICON_SLOT = Spacing.l
private val ICON_HEIGHT = Spacing.m
private const val LINE_TO_FONT = 1.25f

private class MenuLook(val colors: MacColors, val text: TextStyle, val note: TextStyle, val onDark: Boolean)

// The colors come from the window's theme, not LocalMacColors, which only the settings window provides.
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun NewTabMenu(theme: Theme, orchestrator: String, offset: IntOffset, onCommand: (Command) -> Unit) {
  val colors = MacColors.from(theme)
  val type = LocalInterfaceText.current
  val look = MenuLook(colors, type.style(type.type.body, colors.text), type.style(type.type.note, colors.mutedText), theme.isDark)
  var highlighted by remember { mutableStateOf<Int?>(null) }
  val focusRequester = remember { FocusRequester() }
  val items = NewTabItem.entries
  Popup(offset = offset, onDismissRequest = { onCommand(Command.CloseNewTabMenu) }, properties = PopupProperties(focusable = true)) {
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    Column(
      Modifier
        .width(MENU_WIDTH)
        .shadow(12.dp, Corners.surfaceShape, clip = false)
        .clip(Corners.surfaceShape)
        .background(colors.popupFill())
        .border(0.5.dp, colors.border, Corners.surfaceShape)
        .padding(vertical = Spacing.xs)
        .testTag("new-tab-menu")
        .focusRequester(focusRequester)
        .focusable()
        .onPreviewKeyEvent { event ->
          if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
          when (event.key) {
            Key.DirectionDown -> highlighted = menuStep(highlighted, 1, items.size)
            Key.DirectionUp -> highlighted = menuStep(highlighted, -1, items.size)
            Key.Enter, Key.NumPadEnter, Key.Spacebar -> highlighted?.let { onCommand(items[it].command) }
            Key.Escape -> onCommand(Command.CloseNewTabMenu)
            else -> return@onPreviewKeyEvent false
          }
          true
        },
    ) {
      for (item in items) {
        if (item == NewTabItem.CLAUDE_CODE) {
          MenuDivider(colors)
          BasicText("Agents", style = look.note, modifier = Modifier.padding(horizontal = Spacing.m, vertical = Spacing.xs))
        }
        if (item == NewTabItem.SETTINGS) MenuDivider(colors)
        val index = item.ordinal
        MenuRow(
          item,
          orchestrator,
          lit = index == highlighted,
          look = look,
          onHover = { inside -> if (inside) highlighted = index else if (highlighted == index) highlighted = null },
          onClick = { onCommand(item.command) },
        )
      }
    }
  }
}

@Composable
private fun MenuDivider(colors: MacColors) {
  Box(Modifier.fillMaxWidth().padding(horizontal = Spacing.m, vertical = Spacing.xs).height(1.dp).background(colors.border))
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun MenuRow(item: NewTabItem, orchestrator: String, lit: Boolean, look: MenuLook, onHover: (Boolean) -> Unit, onClick: () -> Unit) {
  val textColor = if (lit) Color.White else look.colors.text
  Row(
    Modifier
      .testTag("new-tab-item-${item.name.lowercase()}")
      .fillMaxWidth()
      .padding(horizontal = Spacing.xs)
      .clip(Corners.controlShape)
      .background(if (lit) look.colors.accent else Color.Transparent)
      .onPointerEvent(PointerEventType.Enter) { onHover(true) }
      .onPointerEvent(PointerEventType.Exit) { onHover(false) }
      .clickable(onClick = onClick)
      .padding(horizontal = Spacing.s, vertical = Spacing.xs),
    horizontalArrangement = Arrangement.spacedBy(Spacing.s),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    val firstLine = with(LocalDensity.current) { (look.text.fontSize * LINE_TO_FONT).toDp() }
    Box(Modifier.size(ICON_SLOT, firstLine).testTag("new-tab-icon-${item.name.lowercase()}"), contentAlignment = Alignment.Center) {
      MenuIcon(item, textColor.copy(alpha = if (lit) 1f else 0.7f), look.onDark)
    }
    Column(Modifier.weight(1f)) {
      BasicText(label(item), style = look.text.copy(color = textColor), maxLines = 1, overflow = TextOverflow.Ellipsis)
      if (item == NewTabItem.ORCHESTRATE) {
        BasicText(
          orchestrator,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          style = look.note.copy(color = if (lit) Color.White.copy(alpha = 0.85f) else look.colors.mutedText),
          modifier = Modifier.testTag("new-tab-orchestrator"),
        )
      }
    }
  }
}

private fun label(item: NewTabItem): String = when (item) {
  NewTabItem.SHELL -> "Shell"
  NewTabItem.CLAUDE_CODE -> AgentApp.CLAUDE_CODE.label
  NewTabItem.CODEX -> AgentApp.CODEX.label
  NewTabItem.ORCHESTRATE -> "Orchestrate with Agents"
  NewTabItem.SETTINGS -> "Orchestration Settings…"
}

@Composable
private fun MenuIcon(item: NewTabItem, color: Color, onDark: Boolean) {
  when (item) {
    NewTabItem.SHELL -> Canvas(Modifier.size(ICON_SLOT, ICON_HEIGHT)) {
      val arm = 3.dp.toPx()
      val tip = Offset(size.width / 2 + arm / 2, size.height / 2)
      val stroke = 1.5.dp.toPx()
      drawLine(color, tip - Offset(arm, arm), tip, stroke, StrokeCap.Round)
      drawLine(color, tip - Offset(arm, -arm), tip, stroke, StrokeCap.Round)
    }
    NewTabItem.CLAUDE_CODE -> AgentLogo(AgentApp.CLAUDE_CODE.id, onDark)
    NewTabItem.CODEX -> AgentLogo(AgentApp.CODEX.id, onDark)
    NewTabItem.ORCHESTRATE -> Prism(color)
    NewTabItem.SETTINGS -> Unit
  }
}

// One beam goes into the prism and two come out, as the Nicol prism that nikol is named after splits one beam into two.
@Composable
private fun Prism(color: Color) {
  Canvas(Modifier.size(ICON_SLOT, ICON_HEIGHT)) {
    val unit = size.height / 12
    fun at(x: Float, y: Float) = Offset(x * unit + (size.width - 16 * unit) / 2, y * unit)
    val stroke = 1.dp.toPx()
    val prism = Path().apply {
      moveTo(at(8f, 1f).x, at(8f, 1f).y)
      lineTo(at(12.5f, 11f).x, at(12.5f, 11f).y)
      lineTo(at(3.5f, 11f).x, at(3.5f, 11f).y)
      close()
    }
    drawPath(prism, color, style = Stroke(stroke, join = StrokeJoin.Round))
    drawLine(color, at(0f, 7.5f), at(5.6f, 6.4f), stroke, StrokeCap.Round)
    drawLine(color, at(10.2f, 5.9f), at(16f, 3.5f), stroke, StrokeCap.Round)
    drawLine(color, at(10.9f, 7.5f), at(16f, 9.5f), stroke, StrokeCap.Round)
  }
}
