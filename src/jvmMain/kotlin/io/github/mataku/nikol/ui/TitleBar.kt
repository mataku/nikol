package io.github.mataku.nikol.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jetbrains.JBR
import com.jetbrains.WindowDecorations.CustomTitleBar
import io.github.mataku.nikol.terminal.Theme
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent

val TITLE_BAR_HEIGHT = 32.dp

private val FALLBACK_TRAFFIC_LIGHTS_WIDTH = 78.dp

class InstalledTitleBar(val height: Dp, private val bar: CustomTitleBar?) {
  // JBR knows the width only once the window is on screen, so it is read on demand rather than at install time.
  fun trafficLightsWidth(): Dp = bar?.leftInset?.takeIf { it > 0f }?.dp ?: FALLBACK_TRAFFIC_LIGHTS_WIDTH
}

fun installTitleBar(window: ComposeWindow): InstalledTitleBar {
  if (!JBR.isWindowDecorationsSupported()) return InstalledTitleBar(0.dp, null)
  val decorations = JBR.getWindowDecorations()
  val titleBar = decorations.createCustomTitleBar()
  titleBar.height = TITLE_BAR_HEIGHT.value
  decorations.setCustomTitleBar(window, titleBar)
  // Without forcing it on every event, JBR treats the strip as client area because Compose listens for the mouse there, and the window cannot be dragged.
  // Nothing in the strip takes clicks, so it is always the title bar; buttons put there later would need kDiffViewer's TitleBarRegions instead.
  val asTitleBar = object : MouseAdapter() {
    override fun mousePressed(e: MouseEvent) = titleBar.forceHitTest(false)

    override fun mouseReleased(e: MouseEvent) = titleBar.forceHitTest(false)

    override fun mouseDragged(e: MouseEvent) = titleBar.forceHitTest(false)

    override fun mouseMoved(e: MouseEvent) = titleBar.forceHitTest(false)
  }
  window.addMouseListener(asTitleBar)
  window.addMouseMotionListener(asTitleBar)
  return InstalledTitleBar(TITLE_BAR_HEIGHT, titleBar)
}

@Composable
fun AppName(height: Dp, leadingInset: Dp, theme: Theme, modifier: Modifier = Modifier) {
  if (height == 0.dp) return
  Box(modifier.height(height).padding(start = leadingInset + 4.dp), contentAlignment = Alignment.CenterStart) {
    BasicText(
      "Nikol",
      style = TextStyle(color = Color(opaque(theme.foreground)).copy(alpha = 0.85f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
    )
  }
}
