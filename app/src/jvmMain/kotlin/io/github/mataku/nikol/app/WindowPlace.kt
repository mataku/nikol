package io.github.mataku.nikol.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import io.github.mataku.nikol.app.persist.SavedWindow
import io.github.mataku.nikol.app.persist.ScreenArea
import io.github.mataku.nikol.app.persist.WindowSizeDp
import io.github.mataku.nikol.app.persist.restoredBounds
import java.awt.GraphicsEnvironment
import java.awt.HeadlessException
import java.awt.Toolkit
import kotlin.math.roundToInt
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull

@Composable
fun rememberRestoredWindowState(saved: SavedWindow?, default: DpSize): WindowState = remember {
  val bounds = restoredBounds(saved, screenAreas(), WindowSizeDp(default.width.value.roundToInt(), default.height.value.roundToInt()))
  val position = if (bounds.x != null && bounds.y != null) WindowPosition(bounds.x.dp, bounds.y.dp) else WindowPosition.PlatformDefault
  WindowState(position = position, size = DpSize(bounds.size.width.dp, bounds.size.height.dp))
}

// Long enough to cover the bounds AWT reports on the way into full screen before the placement turns, which must not be saved as the floating place.
private const val SETTLE_MILLIS = 500L

/** Reports the window's place once it settles after a move or resize, while it is neither full screen, maximized nor minimized. */
@OptIn(FlowPreview::class)
@Composable
fun ReportWindowPlace(state: WindowState, onMoved: (SavedWindow) -> Unit) {
  val report by rememberUpdatedState(onMoved)
  LaunchedEffect(state) {
    snapshotFlow { state.floatingPlace() }.debounce(SETTLE_MILLIS).filterNotNull().distinctUntilChanged().collect { report(it) }
  }
}

private fun WindowState.floatingPlace(): SavedWindow? {
  if (placement != WindowPlacement.Floating || isMinimized) return null
  val place = position
  if (!place.isSpecified || !size.isSpecified) return null
  return SavedWindow(place.x.value.roundToInt(), place.y.value.roundToInt(), size.width.value.roundToInt(), size.height.value.roundToInt())
}

// AWT's screen bounds and Compose's window position share one unit on macOS (points), which is what restoredBounds compares.
// Less the insets, so that a title bar under the menu bar or the Dock does not count as reachable.
private fun screenAreas(): List<ScreenArea> = try {
  GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.map { device ->
    val configuration = device.defaultConfiguration
    val bounds = configuration.bounds
    val insets = Toolkit.getDefaultToolkit().getScreenInsets(configuration)
    ScreenArea(bounds.x + insets.left, bounds.y + insets.top, bounds.width - insets.left - insets.right, bounds.height - insets.top - insets.bottom)
  }
} catch (_: HeadlessException) {
  emptyList()
}
