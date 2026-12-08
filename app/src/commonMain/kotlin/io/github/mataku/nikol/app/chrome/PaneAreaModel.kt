package io.github.mataku.nikol.app.chrome

import io.github.mataku.nikol.app.state.AppState
import io.github.mataku.nikol.app.state.LensNotice
import io.github.mataku.nikol.app.state.Notice
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.state.workerTitle

/** A worker shown over its caller's tab: its terminal and the title of the popup around it. */
data class ShownWorkerModel(val terminal: TerminalId, val title: String)

/** What the panes of the tab on screen show, with what is drawn over them; [takesFocus] is whether a terminal there may take the keyboard. */
data class PaneAreaModel(
  val split: SplitModel?,
  val worker: ShownWorkerModel?,
  val takesFocus: Boolean,
  val findBar: FindBarModel?,
  val findTerminal: TerminalId?,
  val notices: List<Notice>,
  val lensNotices: List<LensNotice>,
  val windowFocused: Boolean,
)

fun AppState.paneAreaModel(): PaneAreaModel {
  val worker = shownWorkerTab?.let { tab -> currentWorkspace?.let { ShownWorkerModel(tab.terminal, workerTitle(it, tab)) } }
  return PaneAreaModel(
    split = splitModel(),
    worker = worker,
    takesFocus = terminalTakesFocus(this),
    findBar = findBarModel(this),
    findTerminal = overlays.find?.terminal,
    notices = notices,
    lensNotices = lensNotices,
    windowFocused = windowFocused,
  )
}
