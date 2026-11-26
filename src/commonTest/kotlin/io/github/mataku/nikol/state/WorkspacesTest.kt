package io.github.mataku.nikol.state

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class WorkspacesTest {
  private val all = listOf(1, 2, 3)

  @Test
  fun steppingWrapsAroundAtTheEnds() {
    assertEquals(2, stepped(all, 1, 1))
    assertEquals(1, stepped(all, 3, 1))
    assertEquals(3, stepped(all, 1, -1))
  }

  @Test
  fun steppingWithoutItemsGoesNowhere() {
    assertNull(stepped(emptyList<Int>(), null, 1))
  }

  @Test
  fun removingTheActiveItemActivatesTheNextOneOrElseThePrevious() {
    assertEquals(3, activeAfterRemoving(all, 2, 2))
    assertEquals(2, activeAfterRemoving(all, 3, 3))
    assertNull(activeAfterRemoving(listOf(1), 1, 1))
  }

  @Test
  fun removingAHiddenItemKeepsTheActiveOne() {
    assertEquals(1, activeAfterRemoving(all, 1, 3))
  }

  private fun tab(n: Int) = Tab(TabId(n), TerminalId(n))

  private val workspace = Workspace(WorkspaceId(1), listOf(tab(1), tab(2), tab(3)), TabId(2))

  @Test
  fun aNewTabGoesRightOfTheActiveOneAndBecomesActive() {
    val next = workspace.withTab(tab(4))
    assertEquals(listOf(1, 2, 4, 3), next.tabs.map { it.id.value })
    assertEquals(TabId(4), next.activeTab)
  }

  @Test
  fun removingTheActiveTabActivatesTheNextOneOrElseThePrevious() {
    assertEquals(TabId(3), workspace.withoutTab(TabId(2))!!.activeTab)
    assertEquals(TabId(2), workspace.copy(activeTab = TabId(3)).withoutTab(TabId(3))!!.activeTab)
  }

  @Test
  fun removingAHiddenTabKeepsTheActiveOne() {
    val next = workspace.withoutTab(TabId(1))!!
    assertEquals(listOf(2, 3), next.tabs.map { it.id.value })
    assertEquals(TabId(2), next.activeTab)
  }

  @Test
  fun removingTheLastTabLeavesNoWorkspace() {
    assertNull(Workspace(WorkspaceId(1), listOf(tab(1)), TabId(1)).withoutTab(TabId(1)))
  }

  @Test
  fun removingAnUnknownTabChangesNothing() {
    assertEquals(workspace, workspace.withoutTab(TabId(9)))
  }

  @Test
  fun aWorkspaceAlwaysHasItsActiveTab() {
    assertFailsWith<IllegalArgumentException> { Workspace(WorkspaceId(1), emptyList(), TabId(1)) }
    assertFailsWith<IllegalArgumentException> { Workspace(WorkspaceId(1), listOf(tab(1)), TabId(2)) }
  }

  @Test
  fun theActiveTerminalIsTheActiveTabs() {
    assertEquals(TerminalId(2), workspace.activeTerminal)
  }
}
