package io.github.mataku.nikol.state

import io.github.mataku.nikol.terminal.GridSize
import io.github.mataku.nikol.terminal.PasteResult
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

    val selections = HashMap<TerminalId, String>()
    val pasted = ArrayList<Triple<TerminalId, String, Boolean>>()
    var unsafe = false

    override fun selectedText(id: TerminalId): String? = selections[id]

    override fun paste(id: TerminalId, text: String, allowUnsafe: Boolean): PasteResult {
      if (unsafe && !allowUnsafe) return PasteResult.REJECTED
      pasted += Triple(id, text, allowUnsafe)
      return PasteResult.PASTED
    }
  }

  private class FakeClipboard : Clipboard {
    var text: String? = null

    override fun read(): String? = text

    override fun write(text: String) {
      this.text = text
    }
  }

  private val host = FakeHost()
  private val clipboard = FakeClipboard()
  private val posted = ArrayList<() -> Unit>()
  private val store = AppStore(host, clipboard) { posted += it }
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

  @Test
  fun copyWritesTheSelectionOfTheActiveTerminal() {
    create()
    val id = create()
    host.selections[id] = "picked"
    store.run(Command.Copy)
    assertEquals("picked", clipboard.text)
  }

  @Test
  fun copyWithoutASelectionKeepsTheClipboard() {
    create()
    clipboard.text = "before"
    store.run(Command.Copy)
    assertEquals("before", clipboard.text)
  }

  @Test
  fun pasteSendsTheClipboardToTheActiveTerminal() {
    val id = create()
    clipboard.text = "ls"
    store.run(Command.Paste)
    assertEquals(listOf(Triple(id, "ls", false)), host.pasted)
    assertNull(state.pendingPaste)
  }

  @Test
  fun aRejectedPasteWaitsForConfirmation() {
    val id = create()
    host.unsafe = true
    clipboard.text = "rm -rf ~\n"
    store.run(Command.Paste)
    assertEquals(PendingPaste(id, "rm -rf ~\n"), state.pendingPaste)
    assertTrue(host.pasted.isEmpty())
    store.run(Command.ConfirmPaste)
    assertEquals(listOf(Triple(id, "rm -rf ~\n", true)), host.pasted)
    assertNull(state.pendingPaste)
  }

  @Test
  fun aCancelledPasteSendsNothing() {
    create()
    host.unsafe = true
    clipboard.text = "x\n"
    store.run(Command.Paste)
    store.run(Command.CancelPaste)
    assertNull(state.pendingPaste)
    assertTrue(host.pasted.isEmpty())
  }

  @Test
  fun anEmptyClipboardPastesNothing() {
    create()
    store.run(Command.Paste)
    clipboard.text = ""
    store.run(Command.Paste)
    assertTrue(host.pasted.isEmpty())
  }
}
