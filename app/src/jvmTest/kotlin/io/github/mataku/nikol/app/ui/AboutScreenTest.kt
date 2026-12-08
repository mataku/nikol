package io.github.mataku.nikol.app.ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.mataku.nikol.app.acknowledgements.Acknowledgement
import io.github.mataku.nikol.settings.core.terminal.Theme
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class AboutScreenTest {
  private val entries = listOf(
    Acknowledgement("libghostty-vt", "1.0.2", "https://ghostty.org", listOf("MIT License"), listOf("native/libghostty-vt.txt")),
    Acknowledgement("uucode", "0.2.0", null, listOf("MIT License", "Unicode License v3"), listOf("native/uucode.txt", "native/uucode-unicode.txt")),
  )
  private val texts = mapOf("native/libghostty-vt.txt" to "MIT text\n", "native/uucode.txt" to "uucode MIT", "native/uucode-unicode.txt" to "unicode")

  @Test
  fun aRowShowsItsLicenseTextOnlyOnceOpened() = runComposeUiTest {
    setContent { AboutScreen(entries, texts::get, Theme.DEFAULT) }
    onNodeWithTag("license-text-libghostty-vt").assertDoesNotExist()
    onNodeWithTag("acknowledgement-libghostty-vt").performClick()
    onNodeWithTag("license-text-libghostty-vt").assertTextEquals("MIT text")
    onNodeWithTag("acknowledgement-libghostty-vt").performClick()
    onNodeWithTag("license-text-libghostty-vt").assertDoesNotExist()
  }

  @Test
  fun theIconShowsBesideTheNameWhenGiven() = runComposeUiTest {
    setContent { AboutScreen(entries, texts::get, Theme.DEFAULT, ImageBitmap(8, 8)) }
    onNodeWithTag("about-icon").assertExists()
  }

  @Test
  fun everyTextOfAnEntryIsShown() = runComposeUiTest {
    setContent { AboutScreen(entries, texts::get, Theme.DEFAULT) }
    onNodeWithTag("acknowledgement-uucode").performClick()
    onNodeWithTag("license-text-uucode").assertTextEquals("uucode MIT\n\nunicode")
  }

  @Test
  fun theOwnersOfTheAgentNamesAreNamed() = runComposeUiTest {
    setContent { AboutScreen(entries, texts::get, Theme.DEFAULT) }
    onNodeWithTag("trademarks").assertTextContains("trademarks of Anthropic, PBC", substring = true)
    onNodeWithTag("trademarks").assertTextContains("trademarks of OpenAI", substring = true)
    onNodeWithTag("trademarks").assertTextContains("not affiliated with", substring = true)
  }
}
