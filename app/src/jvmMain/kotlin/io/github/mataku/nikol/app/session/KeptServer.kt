package io.github.mataku.nikol.app.session

import io.github.mataku.nikol.app.state.KeptTerminals
import io.github.mataku.nikol.terminal.runtime.GridSize
import io.github.mataku.nikol.terminal.runtime.process.TerminalProcess
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.app.state.PastEvent

/** Where the terminals that keep running while nikol is closed live. */
interface KeptServer {
  fun kept(): KeptTerminals

  fun attach(live: String, size: GridSize, theme: Theme): Reattached?

  fun keepOnQuit()

  fun discard(lives: Set<String>)

  sealed interface Reattached {
    /** [leave] lets go of the terminal without ending its program, for a tab that cannot be built from it. */
    class Running(val process: TerminalProcess, val snapshot: ByteArray, val events: List<PastEvent>, val leave: () -> Unit = {}) : Reattached

    class Ended(val code: Int) : Reattached
  }

  object None : KeptServer {
    override fun kept() = KeptTerminals.NONE

    override fun attach(live: String, size: GridSize, theme: Theme): Reattached? = null

    override fun keepOnQuit() = Unit

    override fun discard(lives: Set<String>) = Unit
  }
}
