package io.github.mataku.nikol.ui.core

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import io.github.mataku.nikol.ui.core.view.Region
import io.github.mataku.nikol.ui.core.view.TitleBarRegions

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
