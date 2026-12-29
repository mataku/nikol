package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.app.delegation.RunId
import io.github.mataku.nikol.terminal.runtime.engine.FindCount
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppStoreFindTest {
  private val host = FakeHost()
  private val posted = ArrayList<() -> Unit>()
  private val store = AppStore(host, FakeClipboard()) { posted += it }
  private val state get() = store.state.value
  private val find get() = state.overlays.find

  private fun send(id: TerminalId, event: TerminalEvent) {
    host.listeners.getValue(id)(event)
    posted.toList().also { posted.clear() }.forEach { it() }
  }

  private fun create(): TerminalId {
    store.run(Command.CreateWorkspace())
    return state.active!!
  }

  @Test
  fun nothingOpensWithoutATerminalOnScreen() {
    store.run(Command.OpenFind)
    assertNull(find)
  }

  @Test
  fun opensForTheTerminalOnScreenAndSearchesAsTheQueryChanges() {
    val terminal = create()
    store.run(Command.OpenFind)
    assertEquals(FindBar(terminal), find)
    assertTrue(host.finds.isEmpty())
    store.run(Command.SetFindQuery("err"))
    store.run(Command.SetFindQuery("err"))
    store.run(Command.SetFindQuery("error"))
    assertEquals(listOf<Pair<TerminalId, String?>>(terminal to "err", terminal to "error"), host.finds)
    assertEquals("error", find?.query)
  }

  @Test
  fun openingAgainAsksTheFieldForFocusAndKeepsTheQuery() {
    create()
    store.run(Command.OpenFind)
    store.run(Command.SetFindQuery("err"))
    store.run(Command.OpenFind)
    assertEquals("err", find?.query)
    assertEquals(1, find?.focusRequest)
  }

  @Test
  fun theFieldIsAskedForFocusAgainWhenWhatOpenedOverItCloses() {
    create()
    store.run(Command.OpenFind)
    store.run(Command.TogglePopup("containers"))
    assertEquals(0, find?.focusRequest)
    store.run(Command.ClosePopup)
    assertEquals(1, find?.focusRequest)
    store.run(Command.ToggleShortcuts)
    store.run(Command.TogglePopup("containers"))
    assertEquals(1, find?.focusRequest)
    store.run(Command.TogglePopup("containers"))
    assertEquals(2, find?.focusRequest)
  }

  @Test
  fun theFieldIsAskedForFocusAgainWhenALensFieldLetsGo() {
    create()
    store.run(Command.OpenFind)
    store.run(Command.SetLensFieldFocused("name", true))
    store.run(Command.SetLensFieldFocused("name", false))
    assertEquals(1, find?.focusRequest)
  }

  @Test
  fun stepsGoToTheTerminalOnlyWithAQuery() {
    val terminal = create()
    store.run(Command.FindNext)
    store.run(Command.OpenFind)
    store.run(Command.FindNext)
    store.run(Command.SetFindQuery("err"))
    store.run(Command.FindNext)
    store.run(Command.FindPrevious)
    assertEquals(listOf(terminal to true, terminal to false), host.steps)
  }

  @Test
  fun countsFromTheTerminalAreShownAndANewQueryStartsAgain() {
    val terminal = create()
    store.run(Command.OpenFind)
    store.run(Command.SetFindQuery("err"))
    send(terminal, TerminalEvent.FindCounted(FindCount(3, 0, false)))
    assertEquals(FindCount(3, 0, false), find?.count)
    store.run(Command.SetFindQuery("erro"))
    assertEquals(FindCount.NONE, find?.count)
  }

  @Test
  fun aCountForAnotherOrAClosedSearchIsIgnored() {
    val terminal = create()
    send(terminal, TerminalEvent.FindCounted(FindCount(3, 0, false)))
    assertNull(find)
    store.run(Command.OpenFind)
    send(terminal, TerminalEvent.FindCounted(FindCount(3, 0, false)))
    assertEquals(FindCount.NONE, find?.count)
  }

  @Test
  fun closingEndsTheSearch() {
    val terminal = create()
    store.run(Command.OpenFind)
    store.run(Command.SetFindQuery("err"))
    store.run(Command.CloseFind)
    assertNull(find)
    assertEquals(terminal to null, host.finds.last())
  }

  @Test
  fun anotherTabOrWorkspaceComingOnScreenEndsTheSearch() {
    val first = create()
    store.run(Command.OpenFind)
    store.run(Command.SetFindQuery("err"))
    store.run(Command.CreateTab())
    assertNull(find)
    assertEquals(first to null, host.finds.last())
    val second = state.active!!
    store.run(Command.OpenFind)
    store.run(Command.CreateWorkspace())
    assertNull(find)
    assertEquals(second to null, host.finds.last())
  }

  @Test
  fun closingTheTabEndsTheSearch() {
    create()
    store.run(Command.CreateTab())
    store.run(Command.OpenFind)
    store.run(Command.CloseTab())
    assertNull(find)
  }

  @Test
  fun aShownWorkerIsSearchedRatherThanItsCaller() {
    val caller = create()
    store.run(Command.StartRun(RunId(1), caller, "codex", reportsStatus = true, folder = "/runs/1-100", directory = "/src/app", script = "/start/1.sh"))
    val run = state.runs.getValue(RunId(1))
    store.run(Command.SelectTab(run.tab))
    store.run(Command.OpenFind)
    assertEquals(run.terminal, find?.terminal)
    store.run(Command.HideWorker)
    assertNull(find)
  }
}
