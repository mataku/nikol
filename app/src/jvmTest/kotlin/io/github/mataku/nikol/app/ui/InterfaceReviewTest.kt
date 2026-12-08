package io.github.mataku.nikol.app.ui

import io.github.mataku.nikol.app.chrome.SIDEBAR_DEFAULT_WIDTH
import io.github.mataku.nikol.app.chrome.tabBarModel
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.app.agent.AgentRecords
import io.github.mataku.nikol.lens.runtime.LensNode
import io.github.mataku.nikol.lens.runtime.LensPanel
import io.github.mataku.nikol.lens.runtime.TextStyle
import io.github.mataku.nikol.lens.runtime.ui.LocalLensClock
import io.github.mataku.nikol.settings.core.DEFAULT_INTERFACE_FONT_SIZE
import io.github.mataku.nikol.settings.core.InterfaceType
import io.github.mataku.nikol.app.state.AppState
import io.github.mataku.nikol.app.state.Tab
import io.github.mataku.nikol.app.state.TabId
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.state.TerminalInfo
import io.github.mataku.nikol.app.state.Workspace
import io.github.mataku.nikol.app.state.WorkspaceId
import io.github.mataku.nikol.app.terminal.ProgramStatus
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.ui.core.InterfaceText
import io.github.mataku.nikol.ui.core.LocalInterfaceText
import io.github.mataku.nikol.ui.core.SYSTEM_INTERFACE_FONT
import io.github.mataku.nikol.ui.core.interfaceFontFamily
import io.github.mataku.nikol.ui.core.opaque
import java.io.File
import kotlin.test.Test

class InterfaceReviewTest {
  private val now = 1_700_000_000_000L

  private fun agent(title: String, state: ProgramStatus.State, app: String = "claude-code", minutesAgo: Long = 0) = TerminalInfo(
    title = title,
    directory = "/Users/me/src/nikol",
    process = app,
    foregroundIsShell = false,
    agent = AgentRecords().report(ProgramStatus(state, ProgramStatus.Kind.NONE, null, "", app, "", ""), 1, at = now - minutesAgo * 60_000),
  )

  private val state = AppState(
    terminals = mapOf(
      TerminalId(1) to agent("✳ エージェント状態の通知音", ProgramStatus.State.WORKING),
      TerminalId(2) to TerminalInfo(directory = "/Users/me/src/nikol", process = "fish"),
      TerminalId(3) to agent("計画を作成して進捗を表示 | nikol", ProgramStatus.State.DONE, "codex", minutesAgo = 5),
      TerminalId(4) to agent("✳ Fix the login bug", ProgramStatus.State.BLOCKED, minutesAgo = 135),
    ),
    workspaces = listOf(
      Workspace(WorkspaceId(1), listOf(Tab(TabId(1), TerminalId(1)), Tab(TabId(2), TerminalId(2)), Tab(TabId(3), TerminalId(3))), TabId(1)),
      Workspace(WorkspaceId(2), listOf(Tab(TabId(4), TerminalId(4))), TabId(4)),
    ),
    activeWorkspace = WorkspaceId(1),
  )

  private val footer = LensNode.Row(
    listOf(
      LensNode.Row(listOf(LensNode.Icon("branch", size = 12, color = "dim"), LensNode.Text("feature/header-footer", style = TextStyle.DIM, grow = false)), gap = 4, height = 16),
      LensNode.Fill,
    ) + listOf("⌘/" to "Shortcuts", "⌘T" to "New tab", "⌘N" to "New workspace", "⌘," to "Settings").map { (key, label) ->
      LensNode.Button(label, listOf(LensNode.Row(listOf(LensNode.Text(key, style = TextStyle.DIM, grow = false), LensNode.Text(label, style = TextStyle.DIM, grow = false)), gap = 4, height = 16)))
    },
    gap = 12,
    height = 16,
  )

  @Test
  fun drawsTheInterfaceInEachFontForReview() {
    val directory = System.getProperty("nikol.shots") ?: return
    for ((name, family) in listOf("ui-figtree" to null, "ui-system" to SYSTEM_INTERFACE_FONT)) {
      val text = InterfaceText(interfaceFontFamily(family), InterfaceType(DEFAULT_INTERFACE_FONT_SIZE))
      val sidebar = BundledSidebar(state)
      val shot = ImageComposeScene(2400, 760, Density(2f)) {
        CompositionLocalProvider(LocalInterfaceText provides text, LocalLensClock provides { now }) {
          Row(Modifier.fillMaxSize()) {
            sidebar.View(modifier = Modifier.width(SIDEBAR_DEFAULT_WIDTH.dp).fillMaxHeight())
            Column(Modifier.weight(1f).fillMaxHeight()) {
              TabBar(state.tabBarModel(), Theme.DEFAULT, {}, Modifier.fillMaxWidth().height(TITLE_BAR_HEIGHT))
              Box(Modifier.weight(1f).fillMaxWidth().background(Color(opaque(Theme.DEFAULT.background))))
              FooterView(LensPanel("Footer", footer, null), Theme.DEFAULT, {})
            }
          }
        }
      }
      try {
        File(directory, "$name.png").writeBytes(shot.render().encodeToData()!!.bytes)
      } finally {
        shot.close()
        sidebar.close()
      }
    }
  }

  @Test
  fun drawsTheSidebarCloseUpForReview() {
    val directory = System.getProperty("nikol.shots") ?: return
    val scale = 4
    val sidebar = BundledSidebar(state)
    val shot = ImageComposeScene(SIDEBAR_DEFAULT_WIDTH * scale, 380 * scale, Density(scale.toFloat())) {
      CompositionLocalProvider(LocalLensClock provides { now }) { sidebar.View() }
    }
    try {
      File(directory, "sidebar-close-up.png").writeBytes(shot.render().encodeToData()!!.bytes)
    } finally {
      shot.close()
      sidebar.close()
    }
  }
}
