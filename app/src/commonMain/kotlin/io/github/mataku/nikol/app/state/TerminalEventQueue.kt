package io.github.mataku.nikol.app.state

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate

/**
 * The events of one terminal that wait for the thread that runs commands.
 * Output can report faster than that thread takes the reports, a file full of titles printed at once for one, and a call posted for each
 * would queue without bound and hold the window until the last has run; here they wait as [waitingWith] keeps them, behind one posted call.
 */
class TerminalEventQueue(private val limit: Int = WAITING_LIMIT) {
  private val waiting = MutableStateFlow<List<TerminalEvent>>(emptyList())

  /** True when nothing waited, which is when the caller posts the call that runs what [take] gives. May be called from any thread. */
  fun add(event: TerminalEvent): Boolean = waiting.getAndUpdate { waitingWith(it, event, limit) }.isEmpty()

  fun take(): List<TerminalEvent> = waiting.getAndUpdate { emptyList() }
}

/**
 * [waiting] with [event] at its end, without the events that [event] makes pointless: an older directory or count, whose command only
 * stores the newest, a title between the first and the newest, and a status or prompt start that the event just before it repeats.
 * The first title stays with the newest, since a tab restored with its agent keeps the title it had until the agent has named a second one (RestoredTitle).
 * The order of what stays is kept, since a status counts by the foreground and the prompt around it.
 */
fun waitingWith(waiting: List<TerminalEvent>, event: TerminalEvent, limit: Int = WAITING_LIMIT): List<TerminalEvent> {
  val kept = when (event) {
    is TerminalEvent.TitleChanged -> waiting.indexOfFirst { it is TerminalEvent.TitleChanged }.let { first -> waiting.filterIndexed { index, waited -> index == first || waited !is TerminalEvent.TitleChanged } }
    is TerminalEvent.DirectoryChanged -> waiting.filterNot { it is TerminalEvent.DirectoryChanged }
    is TerminalEvent.FindCounted -> waiting.filterNot { it is TerminalEvent.FindCounted }
    is TerminalEvent.StatusReported -> if (waiting.lastOrNull()?.let { repeats(it, event) } == true) waiting.dropLast(1) else waiting
    TerminalEvent.PromptStarted -> if (waiting.lastOrNull() == TerminalEvent.PromptStarted) return waiting else waiting
    is TerminalEvent.Exited, is TerminalEvent.ForegroundChanged, is TerminalEvent.Replayed -> waiting
  }
  // Only a flood reaches the limit, and then the oldest report goes: a program may send any status, so one lost says no more than one it never sent.
  val bounded = if (kept.size < limit) kept else kept.indexOfFirst { it is TerminalEvent.StatusReported || it == TerminalEvent.PromptStarted }.let { oldest -> if (oldest < 0) kept else kept.filterIndexed { index, _ -> index != oldest } }
  return bounded + event
}

// The same record in the same state: the newer one only brings a newer message or progress, as an agent sends while it works.
private fun repeats(waiting: TerminalEvent, event: TerminalEvent.StatusReported): Boolean =
  waiting is TerminalEvent.StatusReported && waiting.shellInFront == event.shellInFront &&
    waiting.status.id == event.status.id && waiting.status.state == event.status.state && waiting.status.kind == event.status.kind

private const val WAITING_LIMIT = 512
