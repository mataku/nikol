package io.github.mataku.nikol.state

import io.github.mataku.nikol.terminal.GridSize
import io.github.mataku.nikol.terminal.ProgramStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppStoreTest {
  private class FakeHost : TerminalHost {
    val created = LinkedHashMap<TerminalId, GridSize>()
    val listeners = HashMap<TerminalId, (TerminalEvent) -> Unit>()
    val closed = ArrayList<TerminalId>()

    override fun create(id: TerminalId, size: GridSize, events: (TerminalEvent) -> Unit) {
      created[id] = size
      listeners[id] = events
    }

    override fun close(id: TerminalId) {
      closed += id
    }
  }

  private val host = FakeHost()
  private val posted = ArrayList<() -> Unit>()
  private val store = AppStore(host) { posted += it }
  private val state get() = store.state.value

  private fun send(id: TerminalId, event: TerminalEvent) {
    host.listeners.getValue(id)(event)
    posted.toList().also { posted.clear() }.forEach { it() }
  }

  private fun create(size: GridSize? = null): TerminalId {
    store.run(Command.CreateTerminal(size))
    return state.active!!
  }

  @Test
  fun createStartsATerminalAndMakesItActive() {
    val id = create(GridSize(100, 30))
    assertEquals(mapOf(id to GridSize(100, 30)), host.created.toMap())
    assertEquals(id, state.active)
    assertTrue(state.terminals.getValue(id).isRunning)
  }

  @Test
  fun createWithoutAHintUsesTheDefaultSize() {
    val id = create()
    assertEquals(GridSize.DEFAULT, host.created.getValue(id))
  }

  @Test
  fun eventsChangeStateOnlyThroughThePoster() {
    val id = create()
    host.listeners.getValue(id)(TerminalEvent.TitleChanged("vim"))
    assertEquals("", state.terminals.getValue(id).title)
    posted.single()()
    assertEquals("vim", state.terminals.getValue(id).title)
  }

  @Test
  fun statusReportsAreKept() {
    val id = create()
    val status = ProgramStatus(ProgramStatus.State.WORKING, ProgramStatus.Kind.NONE, null, "", "claude-code", "", "")
    send(id, TerminalEvent.StatusReported(status))
    assertEquals(status, state.terminals.getValue(id).lastStatus)
  }

  @Test
  fun exitRecordsTheCodeAndQuitsWhenNothingRuns() {
    val first = create()
    val second = create()
    send(first, TerminalEvent.Exited(3))
    assertEquals(3, state.terminals.getValue(first).exitCode)
    assertFalse(state.quitting)
    send(second, TerminalEvent.Exited(0))
    assertTrue(state.quitting)
  }

  @Test
  fun closeAsksTheHostAndWaitsForTheExit() {
    val id = create()
    store.run(Command.CloseTerminal(id))
    assertEquals(listOf(id), host.closed)
    assertNull(state.terminals.getValue(id).exitCode)
  }

  @Test
  fun quitClosesEveryRunningTerminal() {
    val first = create()
    val second = create()
    send(first, TerminalEvent.Exited(0))
    store.run(Command.Quit)
    assertEquals(listOf(second), host.closed)
    assertTrue(state.quitting)
  }

  @Test
  fun commandsHaveStableNames() {
    assertEquals(
      listOf("terminal.create", "terminal.close", "app.quit"),
      listOf(Command.CreateTerminal(null), Command.CloseTerminal(TerminalId(1)), Command.Quit).map { it.name },
    )
  }

  @Test
  fun closingAnUnknownTerminalDoesNothing() {
    store.run(Command.CloseTerminal(TerminalId(99)))
    assertTrue(host.closed.isEmpty())
  }
}
