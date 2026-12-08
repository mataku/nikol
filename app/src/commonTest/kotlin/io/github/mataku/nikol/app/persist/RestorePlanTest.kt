package io.github.mataku.nikol.app.persist

import io.github.mataku.nikol.app.state.KeptTerminals
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RestorePlanTest {
  private val a = "a".repeat(32)
  private val b = "b".repeat(32)
  private val c = "c".repeat(32)

  private val caller = SavedTab(agent = SavedAgent("claude-code", session = "0b8f6a52-7c1e-4d2a-9f3b-1e2d3c4b5a69"))

  private fun layout(vararg tabs: SavedTab) = SavedLayout(workspaces = listOf(SavedWorkspace(tabs = tabs.toList())))

  private fun worker(run: Int, live: String? = null) = SavedTab(worker = true, run = SavedRun(run, "claude", "/runs/$run", 0), live = live)

  private fun plan(
    layout: SavedLayout,
    kept: KeptTerminals = KeptTerminals.NONE,
    claimed: Set<Int> = emptySet(),
    runFolders: Set<String> = setOf("/runs/1", "/runs/2"),
    workerInput: (SavedTab) -> String? = { "resume ${it.run?.id}\r" },
  ) = restorePlan(layout, layout.keptTabs(kept), claimed, runFolders::contains, workerInput)

  private fun RestorePlan.starts() = tabs.flatten().map { it.start }

  @Test
  fun aTabWhoseProgramKeptRunningConnectsToItAndIsPrepared() {
    val plan = plan(layout(SavedTab(live = a)), KeptTerminals(setOf(a), emptyMap()))
    assertEquals(listOf(TabStart.Reattach(a)), plan.starts())
    assertEquals(setOf(a), plan.reattach)
  }

  @Test
  fun aTabWhoseProgramEndedIsLeftOut() {
    val plan = plan(layout(SavedTab(live = a), SavedTab()), KeptTerminals(emptySet(), mapOf(a to 0)))
    assertEquals(listOf(TabStart.Fresh(null)), plan.starts())
  }

  @Test
  fun withTheServerOutOfReachAKeptTabStartsAShellOutOfReach() {
    val plan = plan(layout(SavedTab(live = a, agent = caller.agent)), KeptTerminals.UNREACHABLE)
    assertEquals(listOf(TabStart.Unreachable), plan.starts())
  }

  @Test
  fun aTabThatWasNotKeptResumesItsAgent() {
    val plan = plan(layout(caller))
    assertEquals(listOf(TabStart.Fresh(caller.agent?.resumeInput())), plan.starts())
  }

  @Test
  fun aWorkerWhoseCallerResumesResumesWithItsRun() {
    val plan = plan(layout(caller, worker(1)))
    val restored = plan.tabs.single()[1]
    assertEquals(TabStart.Fresh("resume 1\r"), restored.start)
    assertEquals(1, restored.run?.id)
  }

  @Test
  fun aWorkerWhoseRunCannotComeBackIsLeftOut() {
    assertEquals(1, plan(layout(caller, worker(1)), workerInput = { null }).tabs.single().size)
    assertEquals(1, plan(layout(SavedTab(), worker(1))).tabs.single().size)
  }

  @Test
  fun aRunComesBackToOneTabOnly() {
    val plan = plan(layout(caller, worker(1), worker(1)))
    assertEquals(2, plan.tabs.single().size)
    assertEquals(1, plan(layout(caller, worker(1)), claimed = setOf(1)).tabs.single().size)
  }

  @Test
  fun aKeptWorkerConnectsAgainWithItsRun() {
    val plan = plan(layout(SavedTab(live = a), worker(1, live = b)), KeptTerminals(setOf(a, b), emptyMap()))
    val restored = plan.tabs.single()[1]
    assertEquals(TabStart.Reattach(b), restored.start)
    assertEquals(1, restored.run?.id)
  }

  // It might be a worker whose run is lost, so it is ended rather than left running where nothing answers for it.
  @Test
  fun aKeptWorkerWhoseRunDoesNotComeBackIsEndedWithTheTerminalsNoTabNames() {
    val plan = plan(layout(SavedTab(live = a), worker(1, live = b)), KeptTerminals(setOf(a, b, c), emptyMap()), claimed = setOf(1))
    assertEquals(listOf(TabStart.Reattach(a)), plan.starts())
    assertEquals(setOf(b, c), plan.discard)
    assertEquals(setOf(a), plan.reattach)
  }

  @Test
  fun aKeptWorkerWhoseRunFolderIsGoneIsEnded() {
    val plan = plan(layout(SavedTab(live = a), worker(1, live = b)), KeptTerminals(setOf(a, b), emptyMap()), runFolders = emptySet())
    assertEquals(setOf(b), plan.discard)
  }

  @Test
  fun aTabThatIsNotAWorkerHasNoRun() {
    val tab = SavedTab(run = SavedRun(1, "claude", "/runs/1", 0))
    assertNull(plan(layout(tab)).tabs.single().single().run)
  }
}
