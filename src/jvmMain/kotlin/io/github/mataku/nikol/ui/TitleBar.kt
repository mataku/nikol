package io.github.mataku.nikol.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jetbrains.JBR
import com.jetbrains.WindowDecorations.CustomTitleBar
import io.github.mataku.nikol.terminal.Theme
import io.github.mataku.nikol.view.Region
import io.github.mataku.nikol.view.TitleBarRegions
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent

val TITLE_BAR_HEIGHT = 40.dp

private val FALLBACK_TRAFFIC_LIGHTS_WIDTH = 78.dp

class InstalledTitleBar(val height: Dp, val regions: TitleBarRegions, private val bar: CustomTitleBar?) {
  // JBR knows the width only once the window is on screen, so it is read on demand rather than at install time.
  fun trafficLightsWidth(): Dp = bar?.leftInset?.takeIf { it > 0f }?.dp ?: FALLBACK_TRAFFIC_LIGHTS_WIDTH
}

// Without forcing it on every event, JBR treats the whole strip as client area because Compose listens for the mouse there, and the window cannot be dragged.
class TitleBarHitTester(
  private val regions: TitleBarRegions,
  private val scale: () -> Double,
  private val forceHitTest: (Boolean) -> Unit,
) : MouseAdapter() {
  override fun mousePressed(e: MouseEvent) = update(e)

  override fun mouseReleased(e: MouseEvent) = update(e)

  override fun mouseDragged(e: MouseEvent) = update(e)

  override fun mouseMoved(e: MouseEvent) = update(e)

  private fun update(e: MouseEvent) {
    val factor = scale()
    forceHitTest(regions.isClientArea((e.x * factor).toFloat(), (e.y * factor).toFloat()))
  }
}

fun installTitleBar(window: ComposeWindow): InstalledTitleBar {
  val regions = TitleBarRegions()
  if (!JBR.isWindowDecorationsSupported()) return InstalledTitleBar(0.dp, regions, null)
  val decorations = JBR.getWindowDecorations()
  val titleBar = decorations.createCustomTitleBar()
  titleBar.height = TITLE_BAR_HEIGHT.value
  decorations.setCustomTitleBar(window, titleBar)
  val tester = TitleBarHitTester(regions, { window.graphicsConfiguration?.defaultTransform?.scaleX ?: 1.0 }, titleBar::forceHitTest)
  window.addMouseListener(tester)
  window.addMouseMotionListener(tester)
  return InstalledTitleBar(TITLE_BAR_HEIGHT, regions, titleBar)
}

val LocalTitleBarRegions = staticCompositionLocalOf<TitleBarRegions?> { null }

fun Modifier.titleBarClientRegion(key: String): Modifier = this then TitleBarClientRegionElement(key)

private data class TitleBarClientRegionElement(val key: String) : ModifierNodeElement<TitleBarClientRegionNode>() {
  override fun create() = TitleBarClientRegionNode(key)

  override fun update(node: TitleBarClientRegionNode) = node.updateKey(key)
}

private class TitleBarClientRegionNode(private var key: String) :
  Modifier.Node(),
  GlobalPositionAwareModifierNode,
  CompositionLocalConsumerModifierNode {
  private var regions: TitleBarRegions? = null
  private var region: Region? = null

  override fun onAttach() {
    regions = currentValueOf(LocalTitleBarRegions)
  }

  // boundsInWindow is clipped by the ancestors, so a tab scrolled out of the bar never takes clicks over the traffic lights.
  override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
    val bounds = coordinates.boundsInWindow()
    val current = Region(bounds.left, bounds.top, bounds.right, bounds.bottom)
    region = current
    regions?.update(key, current)
  }

  override fun onDetach() {
    regions?.remove(key)
    regions = null
  }

  fun updateKey(newKey: String) {
    if (newKey == key) return
    regions?.remove(key)
    key = newKey
    region?.let { regions?.update(key, it) }
  }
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
