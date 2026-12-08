package io.github.mataku.nikol.app.persist

import io.github.mataku.nikol.app.state.KeptTerminals
import kotlin.test.Test
import kotlin.test.assertEquals

class KeptTabsTest {
  private val a = "a".repeat(32)
  private val b = "b".repeat(32)
  private val c = "c".repeat(32)
  private val d = "d".repeat(32)

  private fun layout(vararg tabs: SavedTab) = SavedLayout(workspaces = listOf(SavedWorkspace(tabs = tabs.toList())))

  private fun worker(caller: Int, live: String?) = SavedTab(worker = true, run = SavedRun(1, "claude", "/runs/1", caller), live = live)

  @Test
  fun aTabWhoseProgramRunsConnectsAgain() {
    val kept = layout(SavedTab(live = a), SavedTab(live = b), SavedTab()).keptTabs(KeptTerminals(setOf(a), mapOf(b to 0)))
    assertEquals(listOf(TabReturn.REATTACH, TabReturn.ENDED, TabReturn.RESTORE), (0..2).map { kept.outcome(0, it) })
    assertEquals(emptySet(), kept.discard)
  }

  @Test
  fun anIdTheServerDoesNotKnowRestoresAsAfterAnyRestart() {
    val kept = layout(SavedTab(live = a)).keptTabs(KeptTerminals.NONE)
    assertEquals(TabReturn.RESTORE, kept.outcome(0, 0))
  }

  @Test
  fun aWorkerConnectsAgainOnlyWithItsCaller() {
    val withCaller = layout(SavedTab(live = a), worker(0, b)).keptTabs(KeptTerminals(setOf(a, b), emptyMap()))
    assertEquals(TabReturn.REATTACH, withCaller.outcome(0, 1))
    val callerEnded = layout(SavedTab(live = a), worker(0, b)).keptTabs(KeptTerminals(setOf(b), mapOf(a to 0)))
    assertEquals(TabReturn.ENDED, callerEnded.outcome(0, 1))
    assertEquals(setOf(b), callerEnded.discard)
  }

  @Test
  fun aWorkerWithoutItsRunDoesNotConnectAgain() {
    val kept = layout(SavedTab(live = a), SavedTab(worker = true, live = b)).keptTabs(KeptTerminals(setOf(a, b), emptyMap()))
    assertEquals(TabReturn.ENDED, kept.outcome(0, 1))
    assertEquals(setOf(b), kept.discard)
  }

  @Test
  fun keptTerminalsNoTabNamesAreEnded() {
    val kept = layout(SavedTab(live = a)).keptTabs(KeptTerminals(setOf(a, c, d), emptyMap()))
    assertEquals(setOf(c, d), kept.discard)
  }

  // Its program may still run there, and a resume would start the same session a second time, out of sight.
  @Test
  fun withTheServerOutOfReachATabThatWasKeptStartsAShellAndResumesNothing() {
    val kept = layout(SavedTab(live = a), SavedTab()).keptTabs(KeptTerminals.UNREACHABLE)
    assertEquals(listOf(TabReturn.SHELL, TabReturn.RESTORE), (0..1).map { kept.outcome(0, it) })
  }

  @Test
  fun aLiveIdOfAnotherShapeIsDropped() {
    assertEquals(null, SavedTab(live = "../x").normalized().live)
    assertEquals(a, SavedTab(live = a).normalized().live)
  }
}
