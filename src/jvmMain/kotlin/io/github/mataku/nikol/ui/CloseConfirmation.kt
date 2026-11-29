package io.github.mataku.nikol.ui

import androidx.compose.runtime.Composable
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.state.TabId
import io.github.mataku.nikol.ui.mac.Alert
import io.github.mataku.nikol.ui.mac.AlertQuestion

fun closeQuestion(tabName: String): AlertQuestion = AlertQuestion(
  "Close this tab?",
  "An agent is running in \"$tabName\". Closing the tab ends it.",
  "Close",
  returnConfirms = false,
  destructive = true,
)

@Composable
fun CloseConfirmation(tab: TabId, tabName: String, onCommand: (Command) -> Unit) {
  Alert(tab, closeQuestion(tabName), onConfirm = { onCommand(Command.ConfirmCloseTab) }, onCancel = { onCommand(Command.CancelCloseTab) })
}
