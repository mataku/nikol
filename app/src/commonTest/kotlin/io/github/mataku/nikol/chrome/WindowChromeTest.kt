package io.github.mataku.nikol.chrome

import io.github.mataku.nikol.settings.Settings
import io.github.mataku.nikol.state.AppState
import io.github.mataku.nikol.state.FindBar
import io.github.mataku.nikol.state.Floating
import io.github.mataku.nikol.state.Overlays
import io.github.mataku.nikol.state.Tab
import io.github.mataku.nikol.state.TabId
import io.github.mataku.nikol.state.TerminalId
import io.github.mataku.nikol.state.TerminalInfo
import io.github.mataku.nikol.state.Workspace
import io.github.mataku.nikol.state.WorkspaceId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WindowChromeTest {
  private val id = TerminalId(1)

  private fun state(title: String = "", overlays: Overlays = Overlays()) = AppState(
    terminals = mapOf(id to TerminalInfo(title = title)),
    workspaces = listOf(Workspace(WorkspaceId(1), listOf(Tab(TabId(1), id)), TabId(1))),
    activeWorkspace = WorkspaceId(1),
    overlays = overlays,
  )

  @Test
  fun theWindowTakesTheShownTerminalsTitleWithoutInvisibleCharacters() {
    assertEquals("vim a.txt", windowTitle(state("vim​ a.txt")))
    assertEquals("claude", windowTitle(state("⠋ claude")))
  }

  @Test
  fun aBlankTitleOrNoTerminalShowsTheAppsName() {
    assertEquals("Nikol", windowTitle(state("  ")))
    assertEquals("Nikol", windowTitle(AppState()))
  }

  @Test
  fun theTerminalTakesTheKeyboardOnlyWhileNothingTypedIntoIsOpen() {
    assertTrue(terminalTakesFocus(state()))
    listOf(
      Overlays(floating = Floating.Shortcuts),
      Overlays(floating = Floating.NewTabMenu("")),
      Overlays(floating = Floating.Popup("inbox")),
      Overlays(find = FindBar(id)),
      Overlays(focusedLensFields = setOf("name")),
    ).forEach { assertFalse(terminalTakesFocus(state(overlays = it)), "$it") }
  }

  @Test
  fun quitOffersTheOtherWayOnlyWhileWorkspacesAreRestored() {
    assertEquals("Quit Nikol and Keep Programs Running", quitTheOtherWayLabel(Settings()))
    assertEquals("Quit Nikol and End All Programs", quitTheOtherWayLabel(Settings(keepProgramsOnQuit = true)))
    assertNull(quitTheOtherWayLabel(Settings(restoreWorkspaces = false, keepProgramsOnQuit = true)))
  }
}
