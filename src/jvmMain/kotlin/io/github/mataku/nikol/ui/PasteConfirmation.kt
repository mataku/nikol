package io.github.mataku.nikol.ui

import androidx.compose.runtime.Composable
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.state.PendingPaste
import io.github.mataku.nikol.terminal.visibleText
import io.github.mataku.nikol.ui.mac.Alert
import io.github.mataku.nikol.ui.mac.AlertQuestion

private const val PREVIEW_LINES = 8
private const val PREVIEW_LINE_CHARS = 120

// The preview is cut and cleaned of invisible characters, so that what the alert shows is what would be pasted, as far as it shows it.
fun pasteQuestion(text: String): AlertQuestion {
  val lines = text.lines()
  val preview = lines.take(PREVIEW_LINES).joinToString("\n") { visibleText(it).take(PREVIEW_LINE_CHARS) } +
    if (lines.size > PREVIEW_LINES) "\n…" else ""
  return AlertQuestion("Paste this text?", "It may run a command as soon as it is pasted.\n\n$preview", "Paste", returnConfirms = false)
}

@Composable
fun PasteConfirmation(pending: PendingPaste, onCommand: (Command) -> Unit) {
  Alert(pasteQuestion(pending.text), onConfirm = { onCommand(Command.ConfirmPaste) }, onCancel = { onCommand(Command.CancelPaste) })
}
