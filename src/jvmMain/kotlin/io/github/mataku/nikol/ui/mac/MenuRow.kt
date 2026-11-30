package io.github.mataku.nikol.ui.mac

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import io.github.mataku.nikol.ui.Spacing

val MENU_ROW_MIN_HEIGHT = Spacing.grid(7)

fun MacColors.menuText(lit: Boolean): Color = if (lit) Color.White else text

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun MacMenuRow(
  lit: Boolean,
  colors: MacColors,
  onHover: (Boolean) -> Unit,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  content: @Composable RowScope.() -> Unit,
) {
  Row(
    modifier
      .fillMaxWidth()
      .padding(horizontal = Spacing.xs)
      .heightIn(min = MENU_ROW_MIN_HEIGHT)
      .clip(ControlShape)
      .background(if (lit) colors.accent else Color.Transparent)
      .onPointerEvent(PointerEventType.Enter) { onHover(true) }
      .onPointerEvent(PointerEventType.Exit) { onHover(false) }
      .clickable(onClick = onClick)
      .padding(horizontal = Spacing.s, vertical = Spacing.xs),
    horizontalArrangement = Arrangement.spacedBy(Spacing.s),
    verticalAlignment = Alignment.CenterVertically,
    content = content,
  )
}
