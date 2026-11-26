package io.github.mataku.nikol.state

import io.github.mataku.nikol.terminal.GridSize
import io.github.mataku.nikol.terminal.PasteResult
import io.github.mataku.nikol.terminal.ProgramStatus
import io.github.mataku.nikol.terminal.ReportedDirectory

interface TerminalHost {
  /** [events] may be called from any thread. */
  fun create(id: TerminalId, size: GridSize?, directory: ReportedDirectory?, events: (TerminalEvent) -> Unit)

  fun close(id: TerminalId)

  fun release(id: TerminalId)

  fun selectedText(id: TerminalId): String?

  fun paste(id: TerminalId, text: String, allowUnsafe: Boolean): PasteResult
}

interface Clipboard {
  fun read(): String?

  fun write(text: String)
}

sealed interface TerminalEvent {
  data class Exited(val code: Int) : TerminalEvent

  data class StatusReported(val status: ProgramStatus) : TerminalEvent

  data class TitleChanged(val title: String) : TerminalEvent

  data class DirectoryChanged(val reported: String) : TerminalEvent

  data object PromptStarted : TerminalEvent

  data class ForegroundChanged(val process: String) : TerminalEvent
}
