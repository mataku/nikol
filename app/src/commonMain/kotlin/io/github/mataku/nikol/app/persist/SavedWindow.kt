package io.github.mataku.nikol.app.persist

import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.serializer

const val MIN_WINDOW_WIDTH = 480
const val MIN_WINDOW_HEIGHT = 320
const val MAX_WINDOW_SIDE = 16_384

// The part of the top edge that must stay on a screen for the window to be dragged back: about the title bar's height, and wider than the traffic lights.
private const val TITLE_STRIP_HEIGHT = 28
private const val TITLE_STRIP_MIN_WIDTH = 120

/** The main window's place and size, in dp, as it was last left while not full screen. */
@Serializable
data class SavedWindow(val x: Int, val y: Int, val width: Int, val height: Int, val version: Int = VERSION) {
  companion object {
    const val VERSION = 1
  }
}

/** A screen's area in the same coordinates as [SavedWindow]. */
data class ScreenArea(val x: Int, val y: Int, val width: Int, val height: Int)

data class WindowSizeDp(val width: Int, val height: Int)

/** Where the window opens; without [x] and [y] the system places it. */
data class WindowBounds(val x: Int?, val y: Int?, val size: WindowSizeDp)

fun restoredBounds(saved: SavedWindow?, screens: List<ScreenArea>, default: WindowSizeDp): WindowBounds {
  if (saved == null) return WindowBounds(null, null, default)
  val maxWidth = screens.maxOfOrNull { it.width }?.coerceIn(MIN_WINDOW_WIDTH, MAX_WINDOW_SIDE) ?: MAX_WINDOW_SIDE
  val maxHeight = screens.maxOfOrNull { it.height }?.coerceIn(MIN_WINDOW_HEIGHT, MAX_WINDOW_SIDE) ?: MAX_WINDOW_SIDE
  val size = WindowSizeDp(saved.width.coerceIn(MIN_WINDOW_WIDTH, maxWidth), saved.height.coerceIn(MIN_WINDOW_HEIGHT, maxHeight))
  val screen = screens.firstOrNull { it.showsTitleStrip(saved.x, saved.y, size.width) } ?: return WindowBounds(null, null, size)
  // Clamped again to the screen it opens on, so that a window saved on a larger screen keeps its resize corner within reach.
  val fitted = WindowSizeDp(size.width.coerceIn(MIN_WINDOW_WIDTH, maxOf(MIN_WINDOW_WIDTH, screen.width)), size.height.coerceIn(MIN_WINDOW_HEIGHT, maxOf(MIN_WINDOW_HEIGHT, screen.height)))
  return WindowBounds(saved.x, saved.y, fitted)
}

// Long arithmetic: the saved place comes from a file and may sit near Int's limits.
private fun ScreenArea.showsTitleStrip(left: Int, top: Int, width: Int): Boolean {
  val overlapWidth = minOf(left.toLong() + width, x.toLong() + this.width) - maxOf(left.toLong(), x.toLong())
  val overlapHeight = minOf(top.toLong() + TITLE_STRIP_HEIGHT, y.toLong() + height) - maxOf(top.toLong(), y.toLong())
  return overlapWidth >= TITLE_STRIP_MIN_WIDTH && overlapHeight >= TITLE_STRIP_HEIGHT
}

object WindowCodec {
  private val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    prettyPrint = true
  }

  fun encode(window: SavedWindow): String = json.encodeToString(serializer<SavedWindow>(), window)

  fun decode(text: String?): SavedWindow? {
    if (text == null) return null
    return try {
      val root = json.parseToJsonElement(text) as? JsonObject ?: return null
      val version = root["version"]?.jsonPrimitive?.intOrNull ?: return null
      if (version > SavedWindow.VERSION) return null
      json.decodeFromJsonElement(serializer<SavedWindow>(), root)
    } catch (_: SerializationException) {
      null
    } catch (_: IllegalArgumentException) {
      null
    }
  }
}
