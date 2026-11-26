package io.github.mataku.nikol.state

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WorkspacesTest {
  private val a = Workspace(WorkspaceId(1), TerminalId(1))
  private val b = Workspace(WorkspaceId(2), TerminalId(2))
  private val c = Workspace(WorkspaceId(3), TerminalId(3))
  private val all = listOf(a, b, c)

  @Test
  fun steppingWrapsAroundAtTheEnds() {
    assertEquals(b.id, stepped(all, a.id, 1))
    assertEquals(a.id, stepped(all, c.id, 1))
    assertEquals(c.id, stepped(all, a.id, -1))
  }

  @Test
  fun steppingWithoutWorkspacesGoesNowhere() {
    assertNull(stepped(emptyList(), null, 1))
  }

  @Test
  fun removingTheActiveWorkspaceActivatesTheNextOneOrElseThePrevious() {
    assertEquals(c.id, activeAfterRemoving(all, b.id, b))
    assertEquals(b.id, activeAfterRemoving(all, c.id, c))
    assertNull(activeAfterRemoving(listOf(a), a.id, a))
  }

  @Test
  fun removingAHiddenWorkspaceKeepsTheActiveOne() {
    assertEquals(a.id, activeAfterRemoving(all, a.id, c))
  }
}
