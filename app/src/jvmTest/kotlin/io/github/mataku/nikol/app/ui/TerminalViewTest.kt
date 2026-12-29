package io.github.mataku.nikol.app.ui

import io.github.mataku.nikol.app.NEEDS_MENLO
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import kotlin.io.path.deleteRecursively
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.TimeoutCancellationException
import java.nio.file.Path
import java.nio.file.Files
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import io.github.mataku.nikol.terminal.runtime.process.PtyProcess
import io.github.mataku.nikol.app.session.TerminalSession
import io.github.mataku.nikol.settings.core.Settings
import io.github.mataku.nikol.app.state.TerminalEvent
import io.github.mataku.nikol.terminal.runtime.GridSize
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.terminal.runtime.process.shellEnvironment
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

@EnabledOnOs(OS.MAC, disabledReason = NEEDS_MENLO)
class TerminalViewTest {
  private val theme = Theme.DEFAULT
  private val events = CopyOnWriteArrayList<TerminalEvent>()
  private val sessions = ArrayList<TerminalSession>()
  private var shown by mutableStateOf(true)
  private var density by mutableStateOf(Density(1f))
  private var settings by mutableStateOf(Settings())
  private lateinit var scene: ImageComposeScene
  private var time = 0L
  private var pressedAt = 1_000_000_000L

  private fun start(script: String): TerminalSession =
    TerminalSession(PtyProcess(listOf("/bin/sh", "-c", script), shellEnvironment(System.getenv(), "/bin/sh")), GridSize(40, 10), theme) { events += it }
      .also {
        sessions += it
        it.start()
      }

  private fun show(session: TerminalSession) {
    scene = ImageComposeScene(800, 400, Density(1f)) {
      CompositionLocalProvider(LocalDensity provides density) {
        if (shown) TerminalView(session, rememberGlyphs(settings), theme, null, {}, Modifier.fillMaxSize(), pressNanos = { pressedAt })
      }
    }
  }

  private fun render(): Image {
    time += 16_000_000
    return scene.render(time)
  }

  private fun textRowHeight(image: Image, color: Int = theme.ansi[1]): Int {
    // Read in one call: one call into Skia for each pixel, for every frame looked at while waiting, kept a core busy.
    val info = ImageInfo(image.width, image.height, ColorType.BGRA_8888, ColorAlphaType.PREMUL)
    val pixels = Bitmap.makeFromImage(image).use { checkNotNull(it.readPixels(info)) }
    val colors = ByteBuffer.wrap(pixels).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer()
    val rows = (0 until image.height).filter { y ->
      (0 until image.width / 2).any { x -> colors.get(y * image.width + x) and 0xFFFFFF == color }
    }
    return if (rows.isEmpty()) 0 else rows.last() - rows.first() + 1
  }

  // Polled: the view under test takes the session's change signal itself, so the test can only draw again and look.
  private fun renderUntil(what: String, condition: (Image) -> Boolean): Image {
    val deadline = System.nanoTime() + 10_000_000_000
    while (System.nanoTime() < deadline) {
      val image = render()
      if (condition(image)) return image
      @Suppress("SleepCall") Thread.sleep(5)
    }
    fail("timed out waiting for $what")
  }

  private val folder: Path = Files.createTempDirectory("nikol-view")

  // The program prints only once the test creates the file, so that the output comes while the view is away.
  private fun printsRedOnGo(go: Path) = "while [ ! -e '$go' ]; do sleep 0.02; done; printf '\\033[41mred\\033[0m'; sleep 20"

  // Only while no view shows the session: a view takes its change signal.
  private fun awaitRead(session: TerminalSession, text: String = "red") {
    fun read(): Boolean {
      var found = false
      session.readFrame(true) { _, row -> if (row.codepoints.joinToString("") { if (it == 0) " " else String(Character.toChars(it)) }.contains(text)) found = true }
      return found
    }
    try {
      runBlocking { withTimeout(10_000) { while (!read()) session.changed.receive() } }
    } catch (e: TimeoutCancellationException) {
      fail("the terminal never read '$text'")
    }
  }

  @AfterTest
  fun close() {
    if (::scene.isInitialized) scene.close()
    sessions.forEach { it.release() }
    folder.deleteRecursively()
  }

  @Test
  fun aDensityChangeRedrawsLargerAndKeepsTheShell() {
    val session = start("printf '\\033[41mred\\033[0m'; sleep 20")
    show(session)
    val small = textRowHeight(renderUntil("the red cells") { textRowHeight(it) > 0 })
    density = Density(2f)
    renderUntil("larger red cells") { textRowHeight(it) > small * 3 / 2 }
    assertFalse(events.any { it is TerminalEvent.Exited })
    assertFalse(session.isReleased)
  }

  @Test
  fun detachingAndAttachingAgainShowsOutputFromInBetween() {
    val go = folder.resolve("go")
    val session = start(printsRedOnGo(go))
    show(session)
    render()
    shown = false
    render()
    Files.createFile(go)
    awaitRead(session)
    assertEquals(0, textRowHeight(render()))
    shown = true
    renderUntil("the red cells") { textRowHeight(it) > 0 }
    assertTrue(events.none { it is TerminalEvent.Exited })
  }

  @Test
  fun aMarginInTheBackgroundColorSurroundsTheText() {
    val session = start("printf '\\033[41m%400s\\033[0m'; sleep 20")
    show(session)
    val image = renderUntil("the red cells") { textRowHeight(it) > 0 }
    val bitmap = Bitmap.makeFromImage(image)
    assertEquals(theme.background, bitmap.getColor(4, 4) and 0xFFFFFF)
    assertEquals(theme.background, bitmap.getColor(4, 12) and 0xFFFFFF)
    assertEquals(theme.background, bitmap.getColor(796, 12) and 0xFFFFFF)
    assertEquals(theme.ansi[1], bitmap.getColor(12, 12) and 0xFFFFFF)
  }

  @Test
  fun theShellFollowsTheSizeOfTheView() {
    val session = start("trap 'stty size > /dev/null; printf \"\\033[41m \\033[0m\"' WINCH; printf ready; while :; do sleep 0.05; done")
    awaitRead(session, "ready")
    show(session)
    renderUntil("the resize") { textRowHeight(it) > 0 }
    val expected = Glyphs(14f).cells(inset = 8f).gridFor(800, 400)
    val frame = session.readFrame(false) { _, _ -> }
    assertEquals(expected, GridSize(frame.cols, frame.rows))
  }

  @Test
  fun aNewFontSizeResizesTheShownTerminal() {
    val session = start("sleep 20")
    show(session)
    render()
    settings = Settings(fontSize = 20)
    val expected = Glyphs(20f).cells(inset = 8f).gridFor(800, 400)
    val deadline = System.nanoTime() + 5_000_000_000
    var size: GridSize
    do {
      render()
      val frame = session.readFrame(false) { _, _ -> }
      size = GridSize(frame.cols, frame.rows)
    } while (size != expected && System.nanoTime() < deadline)
    assertEquals(expected, size)
  }

  @OptIn(ExperimentalComposeUiApi::class)
  @Test
  fun theWheelScrollsBackToEarlierOutput() {
    val session = start("printf '\\033[41mred\\033[0m\\n'; seq 100; printf '\\033[42mgreen\\033[0m'; sleep 20")
    show(session)
    renderUntil("the last output") { textRowHeight(it, theme.ansi[2]) > 0 && textRowHeight(it) == 0 }
    scene.sendPointerEvent(PointerEventType.Scroll, Offset(100f, 100f), scrollDelta = Offset(0f, -200f))
    renderUntil("the red cells") { textRowHeight(it) > 0 }
    assertFalse(session.isReleased)
  }

  @OptIn(ExperimentalComposeUiApi::class)
  @Test
  fun draggingSelectsText() {
    val session = start("printf '\\033[41mhello\\033[0m world'; sleep 20")
    show(session)
    renderUntil("the red cells") { textRowHeight(it) > 0 }
    render()
    val glyphs = Glyphs(14f)
    val y = 8f + glyphs.cellHeight / 2
    val pressed = PointerButtons(isPrimaryPressed = true)
    scene.sendPointerEvent(PointerEventType.Press, Offset(9f, y), buttons = pressed, button = PointerButton.Primary)
    scene.sendPointerEvent(PointerEventType.Move, Offset(8f + glyphs.cellWidth * 4.9f, y), buttons = pressed)
    scene.sendPointerEvent(PointerEventType.Release, Offset(8f + glyphs.cellWidth * 4.9f, y), buttons = PointerButtons(), button = PointerButton.Primary)
    assertEquals("hello", session.selectedText())
    // Past the double-click interval: a press right after the last one would select the word under it.
    pressedAt += 800_000_000
    scene.sendPointerEvent(PointerEventType.Press, Offset(9f, y), buttons = pressed, button = PointerButton.Primary)
    scene.sendPointerEvent(PointerEventType.Release, Offset(9f, y), buttons = PointerButtons(), button = PointerButton.Primary)
    assertNull(session.selectedText())
  }

  @Test
  fun switchingToAHiddenTerminalShowsWhatItPrintedWhileHidden() {
    val visible = start("printf '\\033[42mgreen\\033[0m'; sleep 20")
    val go = folder.resolve("go")
    val hidden = start(printsRedOnGo(go))
    var current by mutableStateOf(visible)
    scene = ImageComposeScene(800, 400, Density(1f)) {
      key(current) { TerminalView(current, rememberGlyphs(), theme, null, {}, Modifier.fillMaxSize()) }
    }
    renderUntil("the green cells") { textRowHeight(it, theme.ansi[2]) > 0 }
    Files.createFile(go)
    awaitRead(hidden)
    assertEquals(0, textRowHeight(render()))
    current = hidden
    renderUntil("the red cells") { textRowHeight(it) > 0 && textRowHeight(it, theme.ansi[2]) == 0 }
    current = visible
    renderUntil("the green cells again") { textRowHeight(it, theme.ansi[2]) > 0 }
    assertTrue(events.none { it is TerminalEvent.Exited })
  }
}
