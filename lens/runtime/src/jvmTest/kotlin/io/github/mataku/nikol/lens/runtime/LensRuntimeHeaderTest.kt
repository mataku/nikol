package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.core.LensLimits
import io.github.mataku.nikol.lens.core.LensSlot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFalse

class LensRuntimeHeaderTest {
  private val root: Path = Files.createTempDirectory("nikol-lens-header")
  private val home: Path = root.resolve("home").createDirectories()
  private val lenses: Path = root.resolve("lenses").createDirectories()
  private val bundled: Path = root.resolve("bundled").createDirectories()
  private val logged = mutableListOf<String>()
  private val header = LensRuntime(
    lenses,
    LensFiles(home),
    MutableStateFlow(LensState(emptyList(), focused = true)).map(::SharedLensState),
    { _, _ -> },
    limits = LensLimits(callMillis = 300),
    log = { synchronized(logged) { logged += it } },
    slot = LensSlot.HEADER,
    bundledDir = bundled,
  )
  private var tick = 1_000_000L

  @AfterTest
  fun cleanUp() {
    header.close()
    root.toFile().deleteRecursively()
  }

  private fun write(file: Path, text: String) {
    file.parent.createDirectories()
    file.writeText(text)
    Files.setLastModifiedTime(file, FileTime.fromMillis(tick++ * 1000))
  }

  private fun headerLens(folder: Path, source: String) {
    write(folder.resolve("manifest.json"), """{ "name": "Mine", "slot": "header" }""")
    write(folder.resolve("main.js"), source)
  }

  private fun drawing(id: String) = """nikol.register({ render() { return nikol.ui.row([nikol.ui.headerButton("$id")]); } });"""

  private fun awaitButton(id: String): LensPanel? = try {
    runBlocking { withTimeout(10_000) { header.panel.first { ((it?.tree as? LensNode.Row)?.children?.firstOrNull() as? LensNode.HeaderButton)?.id == id } } }
  } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
    throw AssertionError("panel stayed ${header.panel.value}; logged ${synchronized(logged) { logged.toList() }}", e)
  }

  @Test
  fun theUsersHeaderLensRunsInPlaceOfTheBundledOneWhateverItsFolderIsNamed() {
    headerLens(bundled.resolve("header"), drawing("bundled"))
    headerLens(lenses.resolve("my-buttons"), drawing("mine"))
    header.start()
    awaitButton("mine")
  }

  // Without a header the user could not reach the lenses and the Scheduler from the tab bar, so nikol's own one takes over; the bar has no room to say why, which the log does.
  @Test
  fun aHeaderLensThatFailsToLoadGivesWayToTheBundledOne() {
    headerLens(bundled.resolve("header"), drawing("bundled"))
    headerLens(lenses.resolve("header"), "throw new Error('broken');")
    header.start()
    val panel = awaitButton("bundled")
    assertFalse(panel?.error.orEmpty().startsWith("Your sidebar lens failed"), panel?.error)
  }
}
