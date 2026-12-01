package io.github.mataku.nikol.ui

import androidx.compose.runtime.Composable
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.state.TabId
import io.github.mataku.nikol.ui.mac.Alert
import io.github.mataku.nikol.ui.mac.AlertQuestion

fun closeQuestion(tabName: String, workers: Int): AlertQuestion = AlertQuestion(
  "Close this tab?",
  when (workers) {
    0 -> "An agent is running in \"$tabName\". Closing the tab ends it."
    1 -> "Closing \"$tabName\" also ends the worker it started."
    else -> "Closing \"$tabName\" also ends the $workers workers it started."
  },
  "Close",
  returnConfirms = false,
  destructive = true,
)

@Composable
fun CloseConfirmation(tab: TabId, tabName: String, workers: Int, onCommand: (Command) -> Unit) {
  Alert(tab, closeQuestion(tabName, workers), onConfirm = { onCommand(Command.ConfirmCloseTab) }, onCancel = { onCommand(Command.CancelCloseTab) })
}
