package io.github.mataku.nikol.ui

import androidx.compose.runtime.Composable
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.state.TabId
import io.github.mataku.nikol.ui.mac.Alert
import io.github.mataku.nikol.ui.mac.AlertQuestion

/** [pane] is true when one pane of a split tab closes; [otherPanes] are the panes of the tab that close with [tabName]'s. */
fun closeQuestion(tabName: String, workers: Int, pane: Boolean = false, otherPanes: Int = 0): AlertQuestion {
  val what = if (pane) "pane" else "tab"
  val others = when (otherPanes) {
    0 -> ""
    1 -> " The other pane of the tab closes with it."
    else -> " The other $otherPanes panes of the tab close with it."
  }
  return AlertQuestion(
    "Close this $what?",
    when (workers) {
      0 -> "An agent is running in \"$tabName\". Closing the $what ends it."
      1 -> "Closing \"$tabName\" also ends the worker it started."
      else -> "Closing \"$tabName\" also ends the $workers workers it started."
    } + others,
    "Close",
    returnConfirms = false,
    destructive = true,
  )
}

@Composable
fun CloseConfirmation(tab: TabId, question: AlertQuestion, onCommand: (Command) -> Unit) {
  Alert(tab, question, onConfirm = { onCommand(Command.ConfirmCloseTab) }, onCancel = { onCommand(Command.CancelCloseTab) })
}
