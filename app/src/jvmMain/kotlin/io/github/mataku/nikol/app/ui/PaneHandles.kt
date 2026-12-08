package io.github.mataku.nikol.app.ui

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.app.chrome.PANEL_LENS_WIDTHS
import io.github.mataku.nikol.app.chrome.PaneSizes
import io.github.mataku.nikol.app.chrome.PaneWants
import io.github.mataku.nikol.app.chrome.SIDEBAR_WIDTHS
import io.github.mataku.nikol.app.chrome.SIDE_LENS_WIDTHS
import io.github.mataku.nikol.app.chrome.draggedWidth
import io.github.mataku.nikol.app.chrome.sizes

/** The widths of the sidebar, the side lens and the panel lens as drawn, while one of them may be dragged. */
// Read only in layout and in the drag's callbacks, never in composition: a read in composition would recompose the whole window on each frame of a drag or a window resize.
@Stable
class PaneDrag internal constructor(private val wants: State<PaneWants>) {
  val windowWidth: MutableState<Int?> = mutableStateOf(null)
  internal val sidebar = mutableStateOf<Int?>(null)
  internal val side = mutableStateOf<Int?>(null)
  internal val panel = mutableStateOf<Int?>(null)

  // Made once: a new function on each recomposition would make the panes' modifiers unequal and stop Compose from skipping them.
  val sizes: () -> PaneSizes = {
    val wants = wants.value
    PaneWants(wants.sidebar?.let { sidebar.value ?: it }, wants.side?.let { side.value ?: it }, wants.panel?.let { panel.value ?: it }).sizes(windowWidth.value)
  }
  val sidebarWidth: () -> Int = { sizes().sidebar }
  val sideWidth: () -> Int = { sizes().side }
  val panelWidth: () -> Int = { sizes().panel }
}

/** [sideId] is the side lens on screen and [panelShown] whether the panel lens is. */
@Composable
fun rememberPaneDrag(wants: PaneWants, sideId: String?, panelShown: Boolean): PaneDrag {
  val current = rememberUpdatedState(wants)
  val drag = remember { PaneDrag(current) }
  // A pane that closes or changes in the middle of a drag gets no end of the drag, and its dragged width would go to the next pane opened there.
  LaunchedEffect(sideId) { drag.side.value = null }
  LaunchedEffect(panelShown) { drag.panel.value = null }
  return drag
}

/** The handles that resize the sidebar, the side lens and the panel lens; each calls its `on…Width` with the width when the drag ends. */
@Composable
fun BoxScope.PaneHandles(
  drag: PaneDrag,
  titleBar: Dp,
  sidebarShown: Boolean,
  sideShown: Boolean,
  panelShown: Boolean,
  onSidebarWidth: (Int) -> Unit,
  onSideWidth: (Int) -> Unit,
  onPanelWidth: (Int) -> Unit,
) {
  // Below the title bar: the strip above moves the window when dragged.
  val handle = Modifier.padding(top = if (titleBar > 0.dp) titleBar else TITLE_BAR_HEIGHT).width(PANE_HANDLE_WIDTH).fillMaxHeight()
  if (sidebarShown) {
    PaneHandle(
      drag.sidebarWidth,
      growsLeft = false,
      onResize = { drag.sidebar.value = draggedWidth(it, SIDEBAR_WIDTHS, drag.windowWidth.value, drag.sizes().let { s -> s.side + s.panel }) },
      onRelease = {
        drag.sidebar.value?.let(onSidebarWidth)
        drag.sidebar.value = null
      },
      handle.offset { IntOffset((drag.sidebarWidth().dp - PANE_HANDLE_WIDTH / 2).roundToPx(), 0) },
    )
  }
  if (sideShown) {
    PaneHandle(
      drag.sideWidth,
      growsLeft = true,
      onResize = { drag.side.value = draggedWidth(it, SIDE_LENS_WIDTHS, drag.windowWidth.value, drag.sizes().let { s -> s.sidebar + s.panel }) },
      onRelease = {
        drag.side.value?.let(onSideWidth)
        drag.side.value = null
      },
      Modifier.align(Alignment.TopEnd).then(handle).offset { IntOffset(-(drag.sizes().let { it.side + it.panel }.dp - PANE_HANDLE_WIDTH / 2).roundToPx(), 0) },
    )
  }
  if (panelShown) {
    PaneHandle(
      drag.panelWidth,
      growsLeft = true,
      onResize = { drag.panel.value = draggedWidth(it, PANEL_LENS_WIDTHS, drag.windowWidth.value, drag.sizes().let { s -> s.sidebar + s.side }) },
      onRelease = {
        drag.panel.value?.let(onPanelWidth)
        drag.panel.value = null
      },
      Modifier.align(Alignment.TopEnd).then(handle).offset { IntOffset(-(drag.panelWidth().dp - PANE_HANDLE_WIDTH / 2).roundToPx(), 0) },
    )
  }
}
