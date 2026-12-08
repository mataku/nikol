package io.github.mataku.nikol.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.lens.runtime.LensPanel
import io.github.mataku.nikol.lens.runtime.ui.LensColors
import io.github.mataku.nikol.lens.runtime.ui.LensErrorLine
import io.github.mataku.nikol.lens.runtime.ui.NodeView
import io.github.mataku.nikol.lens.runtime.ui.SharedSpinSteps
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.ui.core.LocalInterfaceText
import io.github.mataku.nikol.ui.core.opaque

// The column shows, empty, until the lens first draws: appearing a moment later would change the terminal's width and make its program redraw.
/** The sidebar, which the sidebar lens draws; nikol keeps only its column, under the title bar's [topInset]. */
@Composable
fun SidebarView(panel: LensPanel?, theme: Theme, onClick: (String) -> Unit, modifier: Modifier = Modifier, topInset: Dp = 0.dp) {
  // Remembered: a new instance each time would keep every row from skipping when only one row changed.
  val colors = remember(theme) { LensColors(theme) }
  val type = LocalInterfaceText.current
  val body = type.style(type.type.body, colors.of("fg"))
  Column(modifier.background(Color(opaque(theme.chrome))).padding(top = topInset).testTag("sidebar")) {
    Box(Modifier.weight(1f).fillMaxWidth()) {
      panel?.tree?.let { tree -> SharedSpinSteps(tree) { NodeView(tree, colors, body, onClick, Modifier.fillMaxSize()) } }
    }
    panel?.error?.let { LensErrorLine(it, colors, body) }
  }
}
