package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.terminal.runtime.GridSize
import io.github.mataku.nikol.terminal.runtime.PasteResult
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import io.github.mataku.nikol.app.persist.SavedLayout
import io.github.mataku.nikol.terminal.runtime.process.Foreground
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.terminal.runtime.engine.FindCount

interface TerminalHost {
  /** [events] may be called from any thread. */
  fun create(id: TerminalId, size: GridSize?, directory: String?, input: String?, events: (TerminalEvent) -> Unit) = create(id, size, directory, input, null, events)

  /** With [live], the tab connects to the terminal that kept running under that id; when it has gone, [events] gets its exit. */
  fun create(id: TerminalId, size: GridSize?, directory: String?, input: String?, live: String?, events: (TerminalEvent) -> Unit)

  /** The terminals that kept running while nikol was closed, and those that ended meanwhile. */
  fun kept(): KeptTerminals = KeptTerminals.NONE

  /** Leaves the programs running when nikol quits, for the next launch to connect to. */
  fun keepOnQuit() = Unit

  /**
   * Starts connecting to the kept terminals [lives] all at once, for the tabs to be created with them once [ready] is called.
   * [ready] is called once every connection has finished or failed, from any thread; only a [create] with a [live] prepared here connects to it.
   */
  fun prepare(lives: Set<String>, size: GridSize?, ready: () -> Unit) = ready()

  /** Ends kept terminals that no tab comes back to. */
  fun discard(lives: Set<String>) = Unit

  fun close(id: TerminalId)

  fun release(id: TerminalId)

  fun selectedText(id: TerminalId): String?

  fun paste(id: TerminalId, text: String, allowUnsafe: Boolean): PasteResult

  fun submit(id: TerminalId, text: String)

  /** Sends SIGTERM to the program in front, unless the shell is; the shell and the terminal stay. Must not block. */
  fun endForeground(id: TerminalId) = Unit

  /** A null or empty [query] ends the terminal's search. */
  fun find(id: TerminalId, query: String?)

  fun findStep(id: TerminalId, older: Boolean)

  /** The terminal's grid as its view last set it, for commands that come from outside the view, such as a menu. */
  fun size(id: TerminalId): GridSize? = null

  /** May be called from any thread. */
  fun probe(id: TerminalId): TerminalProbe?

  /** May be called from any thread; the working directory of [probe] alone, which a host can give without asking a kept tab's server for its foreground program. */
  fun directory(id: TerminalId): String? = probe(id)?.directory

  fun setTheme(theme: Theme)
}

data class TerminalProbe(val directory: String?, val foreground: Foreground?, val processId: Int? = null, val live: String? = null)

/** [reachable] is false when a server runs that nikol cannot use, one busy with another app or of another version, which may hold the saved tabs' programs. */
data class KeptTerminals(val running: Set<String>, val ended: Map<String, Int>, val reachable: Boolean = true) {
  companion object {
    val NONE = KeptTerminals(emptySet(), emptyMap())
    val UNREACHABLE = KeptTerminals(emptySet(), emptyMap(), reachable = false)
  }
}

/** What happened in a kept terminal while nikol was closed, [ageMillis] before it connected again. */
sealed interface PastEvent {
  val ageMillis: Long

  data class Status(override val ageMillis: Long, val status: ProgramStatus) : PastEvent

  data class Prompt(override val ageMillis: Long) : PastEvent

  data class Foreground(override val ageMillis: Long, val process: String, val isShell: Boolean) : PastEvent

  /** nikol stopped showing the terminal here: what came before, the user had seen. */
  data class Detached(override val ageMillis: Long) : PastEvent
}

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

  /** [shellInFront] tells whether the shell was in the foreground when the report came, asked on the thread that reads the output. */
  data class StatusReported(val status: ProgramStatus, val shellInFront: Boolean = false) : TerminalEvent

  data class TitleChanged(val title: String) : TerminalEvent

  data class DirectoryChanged(val reported: String) : TerminalEvent

  data object PromptStarted : TerminalEvent

  data class ForegroundChanged(val process: String, val isShell: Boolean) : TerminalEvent

  data class FindCounted(val count: FindCount) : TerminalEvent

  /** Comes before any other event of a terminal connected to again. */
  data class Replayed(val events: List<PastEvent>) : TerminalEvent
}
