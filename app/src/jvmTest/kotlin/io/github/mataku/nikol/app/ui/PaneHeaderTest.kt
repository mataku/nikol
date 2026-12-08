package io.github.mataku.nikol.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.app.chrome.BarTab
import io.github.mataku.nikol.app.chrome.PaneHeaderModel
import io.github.mataku.nikol.app.chrome.TabBarModel
import io.github.mataku.nikol.app.state.TabId
import io.github.mataku.nikol.app.state.TabLabel
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.ui.core.opaque
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class PaneHeaderTest {
  private val model = PaneHeaderModel(place = "nikol/.claude/worktrees/pane-header", branch = "feature/pane-header")

  private fun bottomEnds(prism: Boolean): Pair<Color, Color> {
    val scene = ImageComposeScene(400, 32, Density(1f)) {
      PaneHeader(model, Theme.DEFAULT, dimmed = false, onFocus = {}, onClose = {}, Modifier.fillMaxSize(), prism = prism)
    }
    try {
      val pixels = scene.render().toComposeImageBitmap().toPixelMap()
      return pixels[1, pixels.height - 1] to pixels[pixels.width - 2, pixels.height - 1]
    } finally {
      scene.close()
    }
  }

  @Test
  fun theFocusedPanesHeaderEndsInAPrismLineFromPinkToCyan() {
    val (start, end) = bottomEnds(prism = true)
    assertTrue(start.red > 0.8f && start.blue > 0.6f && start.green < 0.4f, "start $start")
    assertTrue(end.green > 0.7f && end.blue > 0.8f && end.red < 0.3f, "end $end")
  }

  @Test
  fun anotherPanesHeaderEndsInItsDivider() {
    val (start, end) = bottomEnds(prism = false)
    assertEquals(start, end)
    assertTrue(start.red < 0.5f, "start $start")
  }

  @Test
  fun showsThePlaceAndTheBranch() = runComposeUiTest {
    setContent { PaneHeader(model, Theme.DEFAULT, dimmed = false, onFocus = {}, onClose = {}, Modifier.width(600.dp)) }
    onNodeWithTag("pane-header-place").assertTextEquals("nikol/.claude/worktrees/pane-header")
    onNodeWithTag("pane-header-branch").assertTextEquals("feature/pane-header")
  }

  @Test
  fun aFolderOutsideARepositoryShowsNoBranch() = runComposeUiTest {
    setContent { PaneHeader(PaneHeaderModel(place = "Downloads"), Theme.DEFAULT, dimmed = false, onFocus = {}, onClose = {}, Modifier.width(600.dp)) }
    onNodeWithTag("pane-header-branch").assertDoesNotExist()
  }

  @Test
  fun theCrossClosesThePaneAndTheBarFocusesIt() = runComposeUiTest {
    var closed = 0
    var focused = 0
    setContent { PaneHeader(model, Theme.DEFAULT, dimmed = false, onFocus = { focused++ }, onClose = { closed++ }, Modifier.width(600.dp)) }
    onNodeWithTag("pane-header-close").performClick()
    onNodeWithTag("pane-header-place").performClick()
    assertEquals(1 to 1, closed to focused)
  }

  @Test
  fun aNarrowHeaderKeepsTheCloseButtonInside() = runComposeUiTest {
    setContent { PaneHeader(model, Theme.DEFAULT, dimmed = false, onFocus = {}, onClose = {}, Modifier.width(160.dp)) }
    val header = onNodeWithTag("pane-header").getBoundsInRoot()
    val close = onNodeWithTag("pane-header-close").getBoundsInRoot()
    assertTrue(close.right <= header.right, "the cross at ${close.right} lies past the header's end at ${header.right}")
  }

  @Test
  fun theIconLinesUpWithTheFirstTabsIconAbove() = runComposeUiTest {
    val tabs = TabBarModel(listOf(BarTab(TabId(1), TabLabel.Program("fish"), active = true, separated = false)), null)
    setContent {
      Column(Modifier.width(600.dp)) {
        TabBar(tabs, Theme.DEFAULT, {}, Modifier.fillMaxWidth().height(TITLE_BAR_HEIGHT))
        PaneHeader(PaneHeaderModel(place = "nikol"), Theme.DEFAULT, dimmed = false, onFocus = {}, onClose = {}, Modifier.fillMaxWidth())
      }
    }
    assertEquals(onNodeWithTag("tab-1-icon").getBoundsInRoot().left, onNodeWithTag("pane-header-icon").getBoundsInRoot().left)
  }

  @Test
  fun drawsPaneHeadersUnderTheTabBarForReview() {
    val directory = System.getProperty("nikol.shots") ?: return
    val tabs = TabBarModel(
      listOf(
        BarTab(TabId(1), TabLabel.Agent("claude-code", "Pane header"), active = true, separated = false),
        BarTab(TabId(3), TabLabel.Program("fish"), active = false, separated = false),
      ),
      null,
    )
    val left = PaneHeaderModel(agent = "claude-code", place = "nikol/.claude/worktrees/pane-header", branch = "feature/pane-header")
    val right = PaneHeaderModel(place = "nikol", branch = "develop")
    for ((name, theme) in listOf("pane-header" to Theme.DEFAULT, "pane-header-light" to Theme.LIGHT)) {
      val shot = ImageComposeScene(1200, 360, Density(2f)) {
        val background = Color(opaque(theme.background))
        val text = TextStyle(color = Color(opaque(theme.foreground)), fontFamily = FontFamily.Monospace, fontSize = 12.sp)
        Column(Modifier.fillMaxSize().background(background)) {
          TabBar(tabs, theme, {}, Modifier.fillMaxWidth().height(TITLE_BAR_HEIGHT))
          Row(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
              PaneHeader(left, theme, dimmed = false, onFocus = {}, onClose = {})
              BasicText("> make check\nBUILD SUCCESSFUL", Modifier.padding(8.dp), style = text)
            }
            Box(Modifier.width(1.dp).fillMaxHeight().background(Color(opaque(theme.foreground)).copy(alpha = 0.25f)))
            Column(Modifier.weight(1f).fillMaxHeight()) {
              PaneHeader(right, theme, dimmed = true, onFocus = {}, onClose = {})
              Box(Modifier.fillMaxSize()) {
                BasicText("> ls\nREADME.md  docs  src", Modifier.padding(8.dp), style = text)
                Box(Modifier.fillMaxSize().background(background.copy(alpha = UNFOCUSED_PANE_DIM)))
              }
            }
          }
        }
      }
      try {
        File(directory, "$name.png").writeBytes(shot.render().encodeToData()!!.bytes)
      } finally {
        shot.close()
      }
    }
  }
}
