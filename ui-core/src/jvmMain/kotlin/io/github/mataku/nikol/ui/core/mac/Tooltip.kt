package io.github.mataku.nikol.ui.core.mac

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.ui.core.Corners
import io.github.mataku.nikol.ui.core.Spacing

private const val TOOLTIP_DELAY_MS = 500

/** Shows [text] over [content] while the pointer rests on it, in [style] on [background] with a [border]; [content] alone when [text] is null. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
actual fun MacTooltip(text: String?, style: TextStyle, background: Color, border: Color, content: @Composable () -> Unit) {
  if (text == null) {
    content()
    return
  }
  TooltipArea(
    tooltip = {
      BasicText(
        text,
        style = style,
        modifier = Modifier.background(background, Corners.surfaceShape).border(1.dp, border, Corners.surfaceShape).padding(horizontal = Spacing.s, vertical = Spacing.xs),
      )
    },
    delayMillis = TOOLTIP_DELAY_MS,
  ) { content() }
}
