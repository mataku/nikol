package io.github.mataku.nikol.state

import io.github.mataku.nikol.terminal.GridSize
import io.github.mataku.nikol.terminal.PasteResult
import io.github.mataku.nikol.terminal.ProgramStatus
import io.github.mataku.nikol.persist.SavedLayout
import io.github.mataku.nikol.terminal.Foreground
import io.github.mataku.nikol.terminal.Theme
import io.github.mataku.nikol.vt.FindCount

interface TerminalHost {
  /** [events] may be called from any thread. */
  fun create(id: TerminalId, size: GridSize?, directory: String?, input: String?, events: (TerminalEvent) -> Unit)

  fun close(id: TerminalId)

  fun release(id: TerminalId)

  fun selectedText(id: TerminalId): String?

  fun paste(id: TerminalId, text: String, allowUnsafe: Boolean): PasteResult

  fun submit(id: TerminalId, text: String)

  /** A null or empty [query] ends the terminal's search. */
  fun find(id: TerminalId, query: String?)

  fun findStep(id: TerminalId, older: Boolean)

  /** May be called from any thread. */
  fun probe(id: TerminalId): TerminalProbe?

  fun setTheme(theme: Theme)
}

data class TerminalProbe(val directory: String?, val foreground: Foreground?, val processId: Int? = null)

interface LayoutSaver {
  fun changed()

  fun saveNow(layout: SavedLayout)

  fun discard()

  companion object {
    val NONE = object : LayoutSaver {
      override fun changed() = Unit

      override fun saveNow(layout: SavedLayout) = Unit

      override fun discard() = Unit
    }
  }
}

fun interface ThemeFiles {
  fun read(name: String): String?

  companion object {
    val NONE = ThemeFiles { null }
  }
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

  data class ForegroundChanged(val process: String, val isShell: Boolean) : TerminalEvent

  data class FindCounted(val count: FindCount) : TerminalEvent
}
