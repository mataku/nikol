package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TerminalEventQueueTest {
  private fun status(state: ProgramStatus.State, id: String = "a", message: String = "", kind: ProgramStatus.Kind = ProgramStatus.Kind.NONE) =
    TerminalEvent.StatusReported(ProgramStatus(state, kind, null, id, "claude-code", "", message))

  private fun waiting(vararg events: TerminalEvent, limit: Int = 512) = events.fold(emptyList<TerminalEvent>()) { waiting, event -> waitingWith(waiting, event, limit) }

  // A file full of titles printed at once: one command for the last, rather than one for each.
  @Test
  fun onlyTheFirstAndTheNewestTitleAndTheNewestDirectoryAndCountWait() {
    val prompt = TerminalEvent.PromptStarted
    assertEquals(
      listOf(TerminalEvent.TitleChanged("a"), prompt, TerminalEvent.DirectoryChanged("file:///b"), TerminalEvent.TitleChanged("c")),
      waiting(TerminalEvent.TitleChanged("a"), prompt, TerminalEvent.DirectoryChanged("file:///a"), TerminalEvent.TitleChanged("b"), TerminalEvent.DirectoryChanged("file:///b"), TerminalEvent.TitleChanged("c")),
    )
  }

  @Test
  fun aReportThatOnlyBringsANewerMessageReplacesTheOneBeforeIt() {
    assertEquals(listOf(status(ProgramStatus.State.WORKING, message = "writing")), waiting(status(ProgramStatus.State.WORKING, message = "reading"), status(ProgramStatus.State.WORKING, message = "writing")))
  }

  // Each change of state makes its notice, and a report counts by the prompt and the foreground around it.
  @Test
  fun reportsThatDifferOrHaveAnEventBetweenThemAllWait() {
    val working = status(ProgramStatus.State.WORKING)
    val done = status(ProgramStatus.State.DONE)
    assertEquals(listOf(working, done, working), waiting(working, done, working))
    assertEquals(listOf(working, status(ProgramStatus.State.WORKING, id = "b")), waiting(working, status(ProgramStatus.State.WORKING, id = "b")))
    val permission = status(ProgramStatus.State.BLOCKED, kind = ProgramStatus.Kind.PERMISSION)
    val question = status(ProgramStatus.State.BLOCKED, kind = ProgramStatus.Kind.QUESTION)
    assertEquals(listOf(permission, question), waiting(permission, question))
    assertEquals(listOf(working, working.copy(shellInFront = true)), waiting(working, working.copy(shellInFront = true)))
    val foreground = TerminalEvent.ForegroundChanged("zsh", isShell = true)
    assertEquals(listOf(working, foreground, working), waiting(working, foreground, working))
    assertEquals(listOf(working, TerminalEvent.PromptStarted, working), waiting(working, TerminalEvent.PromptStarted, TerminalEvent.PromptStarted, working))
  }

  @Test
  fun aFloodLosesItsOldestReportsAndNothingElse() {
    val exited = TerminalEvent.Exited(0)
    val foreground = TerminalEvent.ForegroundChanged("cat", isShell = false)
    val flood = (0 until 100).map { status(if (it % 2 == 0) ProgramStatus.State.WORKING else ProgramStatus.State.DONE, message = "$it") }
    val kept = waiting(foreground, *flood.toTypedArray(), exited, limit = 8)
    assertEquals(listOf(foreground) + flood.takeLast(6) + exited, kept)
  }

  @Test
  fun theCallerIsToldToPostOnlyWhenNothingWaited() {
    val queue = TerminalEventQueue()
    assertTrue(queue.add(TerminalEvent.TitleChanged("a")))
    assertFalse(queue.add(TerminalEvent.TitleChanged("b")))
    assertFalse(queue.add(TerminalEvent.PromptStarted))
    assertEquals(listOf(TerminalEvent.TitleChanged("a"), TerminalEvent.TitleChanged("b"), TerminalEvent.PromptStarted), queue.take())
    assertEquals(emptyList(), queue.take())
    assertTrue(queue.add(TerminalEvent.PromptStarted))
  }
}
