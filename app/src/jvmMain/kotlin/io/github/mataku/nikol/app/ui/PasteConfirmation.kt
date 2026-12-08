package io.github.mataku.nikol.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.app.state.PendingPaste
import io.github.mataku.nikol.lens.core.visibleText
import io.github.mataku.nikol.ui.core.mac.Alert
import io.github.mataku.nikol.ui.core.mac.AlertQuestion

private const val PREVIEW_LINES = 8
private const val PREVIEW_LINE_CHARS = 120

// The preview shows what would be pasted as far as it goes: control characters, which act in the shell but draw nothing in the alert, are shown
// as symbols, invisible formatting is removed, and a cut line or text ends in "…" so that nothing hides behind the cut.
fun pasteQuestion(text: String): AlertQuestion {
  // Only what the preview shows is read: a pasted text may be megabytes long, and one line may be most of it.
  val lines = text.lineSequence().take(PREVIEW_LINES + 1).toList()
  val preview = lines.take(PREVIEW_LINES).joinToString("\n") { line ->
    val shown = shownControls(visibleText(line.take(PREVIEW_LINE_CHARS * 2)))
    if (shown.length > PREVIEW_LINE_CHARS || line.length > PREVIEW_LINE_CHARS * 2) shown.take(PREVIEW_LINE_CHARS) + "…" else shown
  } + if (lines.size > PREVIEW_LINES) "\n…" else ""
  return AlertQuestion("Paste this text?", "It may run a command as soon as it is pasted.\n\n$preview", "Paste", returnConfirms = false)
}

/** Control characters as the symbols for them (␀, ␈, ␛ …), and C1 controls as <U+0085> and the like. */
fun shownControls(text: String): String = buildString {
  for (char in text) {
    when {
      char == '\t' -> append(char)
      char < ' ' -> append((0x2400 + char.code).toChar())
      char == '\u007F' -> append('\u2421')
      char in '\u0080'..'\u009F' -> append("<U+").append(char.code.toString(16).uppercase().padStart(4, '0')).append('>')
      else -> append(char)
    }
  }
}

@Composable
fun PasteConfirmation(pending: PendingPaste, onCommand: (Command) -> Unit) {
  val question = remember(pending) { pasteQuestion(pending.text) }
  Alert(pending, question, onConfirm = { onCommand(Command.ConfirmPaste) }, onCancel = { onCommand(Command.CancelPaste) })
}
