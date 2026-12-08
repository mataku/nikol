package io.github.mataku.nikol.ui.core.view

data class Region(val left: Float, val top: Float, val right: Float, val bottom: Float) {
  fun contains(x: Float, y: Float): Boolean = x >= left && x < right && y >= top && y < bottom
}

// Not synchronized: Compose Desktop lays out on the AWT event thread, which is also where the mouse listener reads it.
class TitleBarRegions {
  private val regions = HashMap<String, Region>()

  fun update(key: String, region: Region) {
    regions[key] = region
  }

  fun remove(key: String) {
    regions.remove(key)
  }

  fun isClientArea(x: Float, y: Float): Boolean = regions.values.any { it.contains(x, y) }
}
