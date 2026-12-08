package io.github.mataku.nikol.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.mataku.nikol.settings.core.notice.NoticeKind
import io.github.mataku.nikol.app.state.BlockedReason
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.app.state.LensNotice
import io.github.mataku.nikol.app.state.Notice
import io.github.mataku.nikol.app.state.NoticeId
import io.github.mataku.nikol.app.state.TabId
import io.github.mataku.nikol.app.terminal.ProgramStatus
import io.github.mataku.nikol.settings.core.terminal.Theme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class NoticeStackTest {
  private val commands = ArrayList<Command>()
  private val done = Notice(NoticeId(1), NoticeKind.DONE, TabId(1), "Claude Code", "nikol")
  private val blocked = Notice(NoticeId(2), NoticeKind.BLOCKED, TabId(2), "Codex", "dotfiles")

  @Test
  fun eachNoticeShowsTheAgentAndWhatHappened() = runComposeUiTest {
    setContent { NoticeStack(listOf(done, blocked), emptyList(), true, Theme.DEFAULT, { commands += it }) }
    onNodeWithText("Claude Code").assertExists()
    onNodeWithText("Done in nikol").assertExists()
    onNodeWithText("Waiting for you in dotfiles").assertExists()
  }

  @Test
  fun aBlockedNoticeShowsWhyUnderWhere() = runComposeUiTest {
    val asking = blocked.copy(blocked = BlockedReason(ProgramStatus.Kind.PERMISSION, "trust this folder"))
    setContent { NoticeStack(listOf(asking), emptyList(), true, Theme.DEFAULT, { commands += it }) }
    onNodeWithText("Waiting for approval in dotfiles").assertExists()
    onNodeWithText("trust this folder").assertExists()
  }

  @Test
  fun clickingANoticeOpensItsTab() = runComposeUiTest {
    setContent { NoticeStack(listOf(done), emptyList(), true, Theme.DEFAULT, { commands += it }) }
    onNodeWithTag("notice-1").performClick()
    assertEquals(listOf<Command>(Command.OpenNotice(NoticeId(1))), commands)
  }

  @Test
  fun theCloseButtonDismissesWithoutOpening() = runComposeUiTest {
    setContent { NoticeStack(listOf(done), emptyList(), true, Theme.DEFAULT, { commands += it }) }
    onNodeWithTag("notice-close-1").performClick()
    assertEquals(listOf<Command>(Command.DismissNotice(NoticeId(1))), commands)
  }

  @Test
  fun aNoticeIsDismissedAfterThreeSeconds() = runComposeUiTest {
    mainClock.autoAdvance = false
    setContent { NoticeStack(listOf(done), emptyList(), true, Theme.DEFAULT, { commands += it }) }
    mainClock.advanceTimeBy(NOTICE_MILLIS - 100)
    assertTrue(commands.isEmpty())
    mainClock.advanceTimeBy(200)
    assertEquals(listOf<Command>(Command.DismissNotice(NoticeId(1))), commands)
  }

  @Test
  fun theCountWaitsWhileTheWindowHasNoFocus() = runComposeUiTest {
    mainClock.autoAdvance = false
    var focused by mutableStateOf(false)
    setContent { NoticeStack(listOf(done), emptyList(), focused, Theme.DEFAULT, { commands += it }) }
    mainClock.advanceTimeBy(NOTICE_MILLIS * 2)
    assertTrue(commands.isEmpty())
    onAllNodesWithText("Done in nikol").assertCountEquals(1)
    focused = true
    mainClock.advanceTimeBy(NOTICE_MILLIS + 100)
    assertEquals(listOf<Command>(Command.DismissNotice(NoticeId(1))), commands)
  }

  private val copied = LensNotice(NoticeId(1), "Inbox", "Copied the link")

  // The label tells a lens's notice from an agent's, which a lens named after an agent could otherwise imitate.
  @Test
  fun aLensNoticeShowsTheLensUnderALensLabelAndItsText() = runComposeUiTest {
    setContent { NoticeStack(listOf(done), listOf(copied), true, Theme.DEFAULT, { commands += it }) }
    onNodeWithText("Inbox").assertExists()
    onNodeWithTag("lens-notice-label-1").assertExists()
    onAllNodesWithText("lens").assertCountEquals(1)
    onNodeWithText("Copied the link").assertExists()
    onNodeWithText("Claude Code").assertExists()
  }

  // A lens's notice has no tab to open, so a click only takes it away.
  @Test
  fun clickingOrClosingALensNoticeDismissesIt() = runComposeUiTest {
    setContent { NoticeStack(emptyList(), listOf(copied), true, Theme.DEFAULT, { commands += it }) }
    onNodeWithTag("lens-notice-1").performClick()
    onNodeWithTag("lens-notice-close-1").performClick()
    assertEquals(listOf<Command>(Command.DismissLensNotice(NoticeId(1)), Command.DismissLensNotice(NoticeId(1))), commands)
  }

  @Test
  fun aLensNoticeIsDismissedAfterThreeSeconds() = runComposeUiTest {
    mainClock.autoAdvance = false
    setContent { NoticeStack(emptyList(), listOf(copied), true, Theme.DEFAULT, { commands += it }) }
    mainClock.advanceTimeBy(NOTICE_MILLIS - 100)
    assertTrue(commands.isEmpty())
    mainClock.advanceTimeBy(200)
    assertEquals(listOf<Command>(Command.DismissLensNotice(NoticeId(1))), commands)
  }
}
