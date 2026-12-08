package io.github.mataku.nikol.ui.core.mac

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle

// Not TooltipArea, which only the desktop toolkit has; the browser shows the content without its tooltip.
@Composable
actual fun MacTooltip(text: String?, style: TextStyle, background: Color, border: Color, content: @Composable () -> Unit) {
  content()
}
