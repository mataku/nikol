package io.github.mataku.nikol.ui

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
import io.github.mataku.nikol.notice.NoticeKind
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.state.Notice
import io.github.mataku.nikol.state.NoticeId
import io.github.mataku.nikol.state.TabId
import io.github.mataku.nikol.terminal.Theme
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
    setContent { NoticeStack(listOf(done, blocked), true, Theme.DEFAULT, { commands += it }) }
    onNodeWithText("Claude Code").assertExists()
    onNodeWithText("Done in nikol").assertExists()
    onNodeWithText("Waiting for you in dotfiles").assertExists()
  }

  @Test
  fun clickingANoticeOpensItsTab() = runComposeUiTest {
    setContent { NoticeStack(listOf(done), true, Theme.DEFAULT, { commands += it }) }
    onNodeWithTag("notice-1").performClick()
    assertEquals(listOf<Command>(Command.OpenNotice(NoticeId(1))), commands)
  }

  @Test
  fun theCloseButtonDismissesWithoutOpening() = runComposeUiTest {
    setContent { NoticeStack(listOf(done), true, Theme.DEFAULT, { commands += it }) }
    onNodeWithTag("notice-close-1").performClick()
    assertEquals(listOf<Command>(Command.DismissNotice(NoticeId(1))), commands)
  }

  @Test
  fun aNoticeIsDismissedAfterThreeSeconds() = runComposeUiTest {
    mainClock.autoAdvance = false
    setContent { NoticeStack(listOf(done), true, Theme.DEFAULT, { commands += it }) }
    mainClock.advanceTimeBy(NOTICE_MILLIS - 100)
    assertTrue(commands.isEmpty())
    mainClock.advanceTimeBy(200)
    assertEquals(listOf<Command>(Command.DismissNotice(NoticeId(1))), commands)
  }

  @Test
  fun theCountWaitsWhileTheWindowHasNoFocus() = runComposeUiTest {
    mainClock.autoAdvance = false
    var focused by mutableStateOf(false)
    setContent { NoticeStack(listOf(done), focused, Theme.DEFAULT, { commands += it }) }
    mainClock.advanceTimeBy(NOTICE_MILLIS * 2)
    assertTrue(commands.isEmpty())
    onAllNodesWithText("Done in nikol").assertCountEquals(1)
    focused = true
    mainClock.advanceTimeBy(NOTICE_MILLIS + 100)
    assertEquals(listOf<Command>(Command.DismissNotice(NoticeId(1))), commands)
  }
}
