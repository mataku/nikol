package io.github.mataku.nikol.state

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WorkspaceRenameTest {
  private val workspace = Workspace(WorkspaceId(1), listOf(Tab(TabId(1), TerminalId(1))), TabId(1))
  private val other = Workspace(WorkspaceId(2), listOf(Tab(TabId(2), TerminalId(2))), TabId(2))
  private val state = AppState(
    terminals = mapOf(TerminalId(1) to TerminalInfo(directory = "/Users/me/nikol"), TerminalId(2) to TerminalInfo()),
    workspaces = listOf(workspace, other),
    activeWorkspace = workspace.id,
  )

  @Test
  fun aNameIsTrimmed() {
    assertEquals("api", workspaceNameInput("  api \t"))
  }

  @Test
  fun aBlankNameIsNoName() {
    assertNull(workspaceNameInput(""))
    assertNull(workspaceNameInput("   "))
  }

  @Test
  fun invisibleFormattingIsRemoved() {
    assertEquals("evil", workspaceNameInput("e‮v​il"))
  }

  @Test
  fun controlCharactersBecomeSpaces() {
    assertEquals("a b c", workspaceNameInput("a\nb\tc\u0007"))
  }

  @Test
  fun aLongNameIsCutWithoutSplittingAPair() {
    assertEquals(WORKSPACE_NAME_LIMIT, workspaceNameInput("x".repeat(WORKSPACE_NAME_LIMIT + 10))!!.length)
    val name = workspaceNameInput("x".repeat(WORKSPACE_NAME_LIMIT - 1) + "😀")!!
    assertEquals("x".repeat(WORKSPACE_NAME_LIMIT - 1), name)
  }

  @Test
  fun aNameReplacesTheAutomaticOne() {
    val renamed = state.withWorkspaceRenamed(workspace.id, "api")
    assertEquals("api", renamed.workspaceName(renamed.workspaces.first()))
    assertEquals("Workspace 2", renamed.workspaceName(renamed.workspaces.last()))
  }

  @Test
  fun aBlankNameGoesBackToTheAutomaticOne() {
    val renamed = state.withWorkspaceRenamed(workspace.id, "api").withWorkspaceRenamed(workspace.id, " ")
    assertNull(renamed.workspaces.first().name)
    assertEquals("nikol", renamed.workspaceName(renamed.workspaces.first()))
  }

  @Test
  fun keepingTheAutomaticNameLeavesItFollowingTheDirectory() {
    val renamed = state.withWorkspaceRenamed(workspace.id, "nikol")
    assertNull(renamed.workspaces.first().name)
  }

  @Test
  fun aNameEqualToTheAutomaticOneIsKeptOnceSet() {
    val renamed = state.withWorkspaceRenamed(workspace.id, "api").withWorkspaceRenamed(workspace.id, "nikol")
    assertEquals("nikol", renamed.workspaces.first().name)
  }

  @Test
  fun renamingEndsTheEdit() {
    val editing = state.withOverlays { it.copy(renamingWorkspace = workspace.id) }
    assertNull(editing.withWorkspaceRenamed(workspace.id, "api").overlays.renamingWorkspace)
  }

  @Test
  fun anUnknownWorkspaceIsNotRenamed() {
    assertEquals(state, state.withWorkspaceRenamed(WorkspaceId(9), "api"))
  }

  @Test
  fun closingTheWorkspaceEndsItsEdit() {
    val editing = state.withOverlays { it.copy(renamingWorkspace = workspace.id) }
    assertNull(editing.withoutWorkspace(workspace).overlays.renamingWorkspace)
    assertEquals(workspace.id, editing.withoutWorkspace(other).overlays.renamingWorkspace)
  }
}
