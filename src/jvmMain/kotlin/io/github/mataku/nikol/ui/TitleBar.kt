package io.github.mataku.nikol.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jetbrains.JBR
import io.github.mataku.nikol.terminal.Theme
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent

val TITLE_BAR_HEIGHT = 32.dp

fun installTitleBar(window: ComposeWindow): Dp {
  if (!JBR.isWindowDecorationsSupported()) return 0.dp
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
  return TITLE_BAR_HEIGHT
}

@Composable
fun TitleText(title: String, height: Dp, theme: Theme, modifier: Modifier = Modifier) {
  if (height == 0.dp) return
  Box(modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) {
    BasicText(
      title,
      style = TextStyle(color = Color(opaque(theme.foreground)).copy(alpha = 0.6f), fontSize = 12.sp, fontWeight = FontWeight.Medium),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.padding(horizontal = 16.dp),
    )
  }
}
