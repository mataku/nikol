package io.github.mataku.nikol.app.ui

import androidx.compose.runtime.Composable
import io.github.mataku.nikol.app.state.CloseAsk
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.app.state.TabId
import io.github.mataku.nikol.ui.core.mac.Alert
import io.github.mataku.nikol.ui.core.mac.AlertQuestion

/**
 * [pane] is true when one pane of a split tab closes; [otherPanes] are the panes of the tab that close with [tabName]'s, [agentPanes] how many of the
 * closing panes run an agent, and [workers] the workers of all of them.
 */
fun closeQuestion(tabName: String, workers: Int, pane: Boolean = false, otherPanes: Int = 0, agentPanes: Int = 1): AlertQuestion {
  val what = if (pane) "pane" else "tab"
  val text = if (agentPanes > 1) {
    "Agents are running in $agentPanes panes of this tab. " + when (workers) {
      0 -> "Closing the tab ends them."
      1 -> "Closing the tab ends them and the worker they started."
      else -> "Closing the tab ends them and the $workers workers they started."
    }
  } else {
    when (workers) {
      0 -> "An agent is running in \"$tabName\". Closing the $what ends it."
      1 -> "Closing \"$tabName\" also ends the worker it started."
      else -> "Closing \"$tabName\" also ends the $workers workers it started."
    } + when (otherPanes) {
      0 -> ""
      1 -> " The other pane of the tab closes with it."
      else -> " The other $otherPanes panes of the tab close with it."
    }
  }
  return AlertQuestion("Close this $what?", text, "Close", returnConfirms = false, destructive = true)
}

fun closeQuestion(ask: CloseAsk): AlertQuestion = closeQuestion(ask.tabName, ask.workers, ask.pane, ask.otherPanes, ask.agentPanes)

@Composable
fun CloseConfirmation(tab: TabId, question: AlertQuestion, onCommand: (Command) -> Unit) {
  Alert(tab, question, onConfirm = { onCommand(Command.ConfirmCloseTab) }, onCancel = { onCommand(Command.CancelCloseTab) })
}
