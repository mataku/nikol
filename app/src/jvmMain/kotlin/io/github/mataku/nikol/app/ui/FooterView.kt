package io.github.mataku.nikol.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.lens.runtime.LensPanel
import io.github.mataku.nikol.lens.runtime.ui.LensColors
import io.github.mataku.nikol.lens.runtime.ui.NodeView
import io.github.mataku.nikol.lens.runtime.ui.SharedSpinSteps
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.ui.core.LocalInterfaceText
import io.github.mataku.nikol.ui.core.Spacing
import io.github.mataku.nikol.ui.core.opaque

val FOOTER_HEIGHT = Spacing.grid(8)

// The bar stays while the lens draws nothing, since each time it came and went the terminal would lose or gain rows and its program would redraw.
// A lens's errors go to the log only: under a bar one line high they would cover what the lens drew.
@Composable
fun FooterView(panel: LensPanel?, theme: Theme, onClick: (String) -> Unit, modifier: Modifier = Modifier) {
  val colors = remember(theme) { LensColors(theme) }
  val type = LocalInterfaceText.current
  val body = type.style(type.type.small, colors.of("fg"))
  Box(modifier.fillMaxWidth().height(FOOTER_HEIGHT).background(Color(opaque(theme.chrome))).testTag("footer")) {
    Box(Modifier.fillMaxWidth().height(1.dp).background(colors.of("fg").copy(alpha = 0.12f)))
    Row(
      Modifier.fillMaxWidth().height(FOOTER_HEIGHT).padding(horizontal = Spacing.m).clipToBounds(),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      panel?.tree?.let { tree -> SharedSpinSteps(tree) { NodeView(tree, colors, body, onClick, Modifier.weight(1f)) } }
    }
  }
}
