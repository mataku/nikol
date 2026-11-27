package io.github.mataku.nikol.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.unit.Density
import java.io.File
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.mataku.nikol.settings.Settings
import io.github.mataku.nikol.settings.SettingsLoad
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.terminal.Theme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class SettingsScreenTest {
  private val commands = ArrayList<Command>()
  private var revealed = 0
  private val families = listOf("Cica", "Courier New", "Menlo")

  private fun screen(
    settings: Settings = Settings(),
    load: SettingsLoad = SettingsLoad.OK,
    usedFamily: String = "Menlo",
    families: List<String>? = this.families,
  ): @Composable () -> Unit = {
    SettingsScreen(settings, load, families, usedFamily, "~/Library/Application Support/nikol/settings.json", Theme.DEFAULT, { commands += it }, { revealed++ })
  }

  @Test
  fun thePopupButtonShowsTheChosenFamily() = runComposeUiTest {
    setContent(screen(Settings(fontFamily = "Cica"), usedFamily = "Cica"))
    onNodeWithTag("font-picker").assertTextEquals("Cica")
  }

  @Test
  fun choosingAFamilyFromThePopupSetsIt() = runComposeUiTest {
    setContent(screen())
    onNodeWithTag("font-picker").performClick()
    onNodeWithTag("font-item-Cica").performClick()
    assertEquals(listOf<Command>(Command.SetFontFamily("Cica")), commands)
    onAllNodesWithTag("font-item-Cica").assertCountEquals(0)
  }

  @Test
  fun theDefaultEntryGoesBackToTheDefaultFont() = runComposeUiTest {
    setContent(screen(Settings(fontFamily = "Cica"), usedFamily = "Cica"))
    onNodeWithTag("font-picker").performClick()
    onNodeWithTag("font-item-default").performClick()
    assertEquals(listOf<Command>(Command.SetFontFamily(null)), commands)
  }

  @Test
  fun typingNarrowsThePopupList() = runComposeUiTest {
    setContent(screen())
    onNodeWithTag("font-picker").performClick()
    onNodeWithTag("font-filter").performTextInput("cour")
    onAllNodesWithTag("font-item-Cica").assertCountEquals(0)
    onAllNodesWithTag("font-item-Courier New").assertCountEquals(1)
  }

  @Test
  fun theSliderSetsTheFontSize() = runComposeUiTest {
    setContent(screen(Settings(fontSize = 14)))
    onNodeWithTag("font-size-slider").performSemanticsAction(SemanticsActions.SetProgress) { it(20f) }
    assertEquals(listOf<Command>(Command.SetFontSize(20)), commands)
  }

  @Test
  fun theArrowKeysStepTheFontSizeByOne() = runComposeUiTest {
    setContent(screen(Settings(fontSize = 14)))
    onNodeWithTag("font-size-slider").requestFocus().performKeyInput { pressKey(Key.DirectionRight) }
    onNodeWithTag("font-size-slider").performKeyInput { pressKey(Key.DirectionLeft) }
    assertEquals(listOf<Command>(Command.SetFontSize(15), Command.SetFontSize(13)), commands)
  }

  @Test
  fun theSizeIsShownBesideTheSlider() = runComposeUiTest {
    setContent(screen(Settings(fontSize = 18)))
    onNodeWithTag("font-size-value").assertTextEquals("18")
  }

  @Test
  fun theSwitchTogglesCopyOnSelect() = runComposeUiTest {
    var settings by mutableStateOf(Settings())
    setContent {
      SettingsScreen(settings, SettingsLoad.OK, families, "Menlo", "", Theme.DEFAULT, { commands += it }, {})
    }
    onNodeWithTag("copy-on-select").performClick()
    settings = settings.copy(copyOnSelect = true)
    waitForIdle()
    onNodeWithTag("copy-on-select").performClick()
    assertEquals(listOf<Command>(Command.SetCopyOnSelect(true), Command.SetCopyOnSelect(false)), commands)
  }

  @Test
  fun theSwitchTogglesRestoringWorkspaces() = runComposeUiTest {
    var settings by mutableStateOf(Settings())
    setContent {
      SettingsScreen(settings, SettingsLoad.OK, families, "Menlo", "", Theme.DEFAULT, { commands += it }, {})
    }
    onNodeWithTag("restore-workspaces").performClick()
    settings = settings.copy(restoreWorkspaces = false)
    waitForIdle()
    onNodeWithTag("restore-workspaces").performClick()
    assertEquals(listOf<Command>(Command.SetRestoreWorkspaces(false), Command.SetRestoreWorkspaces(true)), commands)
  }

  @Test
  fun aMissingFamilyIsExplained() = runComposeUiTest {
    setContent(screen(Settings(fontFamily = "Cica"), usedFamily = "Menlo"))
    onNodeWithText("Cica is not installed; using Menlo.").assertExists()
  }

  @Test
  fun anUnreadableFileIsExplained() = runComposeUiTest {
    setContent(screen(load = SettingsLoad.UNREADABLE))
    onNodeWithText("settings.json could not be read, so the defaults are in use and changes are not saved.").assertExists()
  }

  @Test
  fun aReadableFileShowsNoWarning() = runComposeUiTest {
    setContent(screen())
    onAllNodesWithText("could not be read", substring = true).assertCountEquals(0)
    onAllNodesWithText("could not be used", substring = true).assertCountEquals(0)
  }

  @Test
  fun theFooterRevealsTheFile() = runComposeUiTest {
    setContent(screen())
    onNodeWithText("Show in Finder").performClick()
    assertEquals(1, revealed)
  }

  @Test
  fun thePopupWaitsForTheFamilies() = runComposeUiTest {
    setContent(screen(families = null))
    onNodeWithTag("font-picker").performClick()
    onNodeWithText("Loading fonts…").assertExists()
  }

  @Test
  fun drawsTheScreenForReview() {
    val directory = System.getProperty("nikol.shots") ?: return
    val settings = Settings(fontFamily = "Cica", fontSize = 14, copyOnSelect = true)
    val shot = ImageComposeScene(1280, 900, Density(2f)) {
      SettingsScreen(settings, SettingsLoad.OK, listOf("Cica", "Courier New", "HackGen Console NF", "Menlo", "SF Mono"), "Menlo", "~/Library/Application Support/nikol/settings.json", Theme.DEFAULT, {}, {}, Modifier.fillMaxSize())
    }
    try {
      File(directory, "settings.png").writeBytes(shot.render().encodeToData()!!.bytes)
    } finally {
      shot.close()
    }
  }
}
