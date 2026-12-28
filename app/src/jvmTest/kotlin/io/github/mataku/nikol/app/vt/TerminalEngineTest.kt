package io.github.mataku.nikol.app.vt

import io.github.mataku.nikol.app.NEEDS_NATIVE_FILES
import io.github.mataku.nikol.app.input.LinkTarget
import io.github.mataku.nikol.app.input.Links
import io.github.mataku.nikol.app.terminal.GridSize
import io.github.mataku.nikol.app.terminal.PasteResult
import io.github.mataku.nikol.app.terminal.ProgramStatus
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.test.support.macOnly
import kotlin.io.path.deleteRecursively
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TerminalEngineTest {
  init {
    macOnly(NEEDS_NATIVE_FILES)
  }

  private class Recorder : TerminalEngine.Events {
    val replies = StringBuilder()
    val statuses = ArrayList<ProgramStatus>()
    val titles = ArrayList<String>()
    val directories = ArrayList<String>()
    var prompts = 0
    var lockedDuringEvent = false
    var engine: TerminalEngine? = null

    override fun onReply(bytes: ByteArray) {
      replies.append(String(bytes))
      lockedDuringEvent = lockedDuringEvent || engine?.isLockedByCurrentThread == true
    }

    override fun onStatus(status: ProgramStatus) {
      statuses += status
    }

    override fun onTitle(title: String) {
      titles += title
    }

    override fun onDirectory(reported: String) {
      directories += reported
    }

    override fun onPromptStarted() {
      prompts++
    }
  }

  private val events = Recorder()
  private val engine = TerminalEngine(GridSize(20, 5), Theme.DEFAULT, events).also { events.engine = it }

  @AfterTest
  fun close() = engine.close()

  private fun feed(text: String) = text.toByteArray().let { engine.feed(it, it.size) }

  private fun rows(all: Boolean = true): Map<Int, RowData> = buildMap { engine.readFrame(all) { y, row -> put(y, row) } }

  private fun text(row: RowData): String = buildString {
    for (x in 0 until row.cols) {
      val grapheme = row.graphemes[x]
      when {
        grapheme != null -> append(grapheme)
        row.codepoints[x] != 0 -> appendCodePoint(row.codepoints[x])
        row.wide[x].toInt() == 0 -> append(' ')
      }
    }
  }.trimEnd()

  @Test
  fun cellLayoutMatchesTheLoadedLibrary() = CellLayout.verify()

  @Test
  fun synchronizedOutputIsTrackedAndReportedAsSupported() {
    assertFalse(engine.isSynchronizedOutput)
    feed("\u001b[?2026h")
    assertTrue(engine.isSynchronizedOutput)
    feed("\u001b[?2026l")
    assertFalse(engine.isSynchronizedOutput)
    feed("\u001b[?2026\$p")
    assertEquals("\u001b[?2026;2\$y", events.replies.toString())
  }

  @Test
  fun showsTextColorsAndAttributes() {
    feed("ab\u001b[1;31mc\u001b[0m\u001b[48;2;1;2;3md\u001b[0m")
    val row = rows().getValue(0)
    assertEquals("abcd", text(row))
    assertEquals(Theme.DEFAULT.ansi[1], row.fg[2])
    assertTrue(row.flags[2] and StyleFlags.BOLD != 0)
    assertEquals(0x010203, row.bg[3])
    assertEquals(RowData.NO_COLOR, row.fg[0])
  }

  @Test
  fun aNewThemeRecolorsWhatIsOnScreenOnTheNextFrame() {
    feed("\u001b[31mred\u001b[0m")
    rows()
    engine.setTheme(Theme.LIGHT)
    val frame = engine.readFrame(false) { _, _ -> }
    assertEquals(Theme.LIGHT.background, frame.background)
    assertEquals(Theme.LIGHT.foreground, frame.foreground)
    engine.setTheme(Theme.DARK)
    val row = rows(all = false).getValue(0)
    assertEquals(Theme.DARK.ansi[1], row.fg[0])
  }

  @Test
  fun colorsAProgramSetOutliveANewTheme() {
    feed("\u001b]4;1;rgb:12/34/56\u0007\u001b]10;rgb:0a/0b/0c\u0007\u001b]11;rgb:01/02/03\u0007\u001b[31mred")
    engine.setTheme(Theme.LIGHT)
    val frame = engine.readFrame(true) { _, _ -> }
    assertEquals(0x0A0B0C, frame.foreground)
    assertEquals(0x010203, frame.background)
    assertEquals(0x123456, rows().getValue(0).fg[0])
  }

  @Test
  fun wideCharactersTakeTwoCells() {
    feed("日本")
    val row = rows().getValue(0)
    assertContentEquals(byteArrayOf(1, 2, 1, 2, 0), row.wide.copyOf(5))
    assertEquals("日本", text(row))
  }

  @Test
  fun joinedEmojiShareACellAlsoAfterAReset() {
    feed("\u001bc👨‍👩‍👧x")
    val row = rows().getValue(0)
    assertEquals("👨‍👩‍👧", row.graphemes[0])
    assertEquals('x'.code, row.codepoints[2])
  }

  @Test
  fun reportsTheThemeAndTheCursor() {
    feed("abc")
    val frame = engine.readFrame(true) { _, _ -> }
    assertEquals(Theme.DEFAULT.background, frame.background)
    assertEquals(Theme.DEFAULT.foreground, frame.foreground)
    assertEquals(3 to 0, frame.cursorX to frame.cursorY)
    assertTrue(frame.cursorVisible)
    feed("\u001b[?25l")
    assertFalse(engine.readFrame(false) { _, _ -> }.cursorVisible)
  }

  @Test
  fun onlyChangedRowsAreReadUnlessAllAreAskedFor() {
    feed("one\r\ntwo")
    rows()
    assertTrue(rows(all = false).isEmpty())
    feed("\u001b[5;1Hlast")
    val changed = rows(all = false)
    assertTrue(4 in changed)
    assertFalse(0 in changed)
    assertEquals(5, rows(all = true).size)
  }

  @Test
  fun structLayoutsMatchTheLoadedLibrary() = Layouts.verify()

  private fun feedLines(count: Int) = feed((1..count).joinToString("\r\n") { "line$it" })

  @Test
  fun scrollingShowsEarlierLinesUntilScrolledToTheBottom() {
    feedLines(10)
    assertEquals("line6", text(rows().getValue(0)))
    assertTrue(engine.isAtBottom)
    engine.scroll(-3)
    assertEquals("line3", text(rows().getValue(0)))
    assertFalse(engine.isAtBottom)
    engine.scrollToBottom()
    assertEquals("line6", text(rows().getValue(0)))
    assertTrue(engine.isAtBottom)
  }

  @Test
  fun scrollingMarksEveryRowChanged() {
    feedLines(10)
    rows()
    engine.scroll(-1)
    assertEquals(5, rows(all = false).size)
  }

  @Test
  fun scrollingToTheBottomFromTheBottomChangesNothing() {
    feedLines(10)
    rows()
    engine.scrollToBottom()
    assertTrue(rows(all = false).isEmpty())
  }

  @Test
  fun outputKeepsAScrolledViewportInPlace() {
    feedLines(10)
    engine.scroll(-3)
    feed("\r\nmore")
    assertEquals("line3", text(rows().getValue(0)))
  }

  private fun scrollbar(): Scrollbar = engine.readFrame(true) { _, _ -> }.scrollbar

  @Test
  fun theScrollbarFollowsTheViewportThroughTheScrollback() {
    feedLines(10)
    assertEquals(Scrollbar(total = 10, offset = 5, length = 5), scrollbar())
    engine.scroll(-3)
    assertEquals(Scrollbar(total = 10, offset = 2, length = 5), scrollbar())
  }

  @Test
  fun scrollingToARowPutsItAtTheTop() {
    feedLines(10)
    engine.scrollToRow(1)
    assertEquals("line2", text(rows().getValue(0)))
    assertFalse(engine.isAtBottom)
  }

  @Test
  fun scrollingToTheLastRowKeepsFollowingNewOutput() {
    feedLines(10)
    engine.scroll(-3)
    engine.scrollToRow(5)
    assertTrue(engine.isAtBottom)
    feed("\r\nmore")
    assertTrue(engine.isAtBottom)
    assertEquals("more", text(rows().getValue(4)))
  }

  @Test
  fun aClosedEngineHasNoScrollbar() {
    feedLines(10)
    engine.close()
    assertEquals(Scrollbar.NONE, scrollbar())
  }

  private fun at(col: Int, row: Int) = GridPoint(col, row, col * 10.0 + 2, row * 20.0 + 5)

  private fun rightOf(col: Int, row: Int) = GridPoint(col, row, col * 10.0 + 8, row * 20.0 + 5)

  private var clock = 1_000_000_000L

  private fun click(col: Int, row: Int, times: Int = 1) = repeat(times) {
    clock += 100_000_000
    engine.selectPress(at(col, row), clock)
    engine.selectRelease(at(col, row))
  }

  private fun selectionOf(row: RowData) = row.selectionStart..row.selectionEnd

  @Test
  fun draggingSelectsCellsAndCopiesTheirText() {
    engine.resize(GridSize(20, 5), 10, 20)
    feed("hello world")
    engine.selectPress(at(0, 0), clock)
    engine.selectDrag(rightOf(4, 0))
    engine.selectRelease(rightOf(4, 0))
    assertEquals(0..4, selectionOf(rows().getValue(0)))
    assertTrue(rows().getValue(1).selectionStart < 0)
    assertEquals("hello", engine.selectedText())
  }

  @Test
  fun doubleClickSelectsAWordAndTripleClickTheLine() {
    engine.resize(GridSize(20, 5), 10, 20)
    feed("hello world")
    click(7, 0, times = 2)
    assertEquals("world", engine.selectedText())
    clock += 1_000_000_000
    click(7, 0, times = 3)
    assertEquals("hello world", engine.selectedText())
  }

  @Test
  fun aSingleClickClearsTheSelection() {
    engine.resize(GridSize(20, 5), 10, 20)
    feed("hello world")
    click(1, 0, times = 2)
    clock += 1_000_000_000
    click(1, 0)
    assertNull(engine.selectedText())
  }

  @Test
  fun changingTheSelectionRedrawsItsRows() {
    engine.resize(GridSize(20, 5), 10, 20)
    feed("hello world")
    rows()
    click(1, 0, times = 2)
    assertTrue(0 in rows(all = false))
    engine.clearSelection()
    assertTrue(0 in rows(all = false))
    assertNull(engine.selectedText())
  }

  @Test
  fun clearingWithoutASelectionRedrawsNothing() {
    feed("hello")
    rows()
    engine.clearSelection()
    assertTrue(rows(all = false).isEmpty())
  }

  private fun selectHello() {
    engine.resize(GridSize(20, 5), 10, 20)
    feed("hello world")
    engine.selectPress(at(0, 0), clock)
    engine.selectDrag(rightOf(4, 0))
    rows()
  }

  @Test
  fun rewritingTheSelectedLineRedrawsItWithTheSelectionThatRemains() {
    selectHello()
    feed("\u001b[H\u001b[2Kabc")
    val row = rows(all = false).getValue(0)
    assertEquals("abc", engine.selectedText())
    assertEquals(0..4, selectionOf(row))
  }

  @Test
  fun copyingJoinsWrappedLines() {
    engine.resize(GridSize(20, 5), 10, 20)
    feed("a".repeat(30) + "\r\nnext")
    engine.selectPress(at(0, 0), clock)
    engine.selectDrag(rightOf(9, 1))
    assertEquals("a".repeat(30), engine.selectedText())
  }

  @Test
  fun draggingAboveTheGridAsksForAutoscroll() {
    engine.resize(GridSize(20, 5), 10, 20)
    feedLines(10)
    engine.selectPress(at(3, 2), clock)
    assertEquals(Autoscroll.NONE, engine.autoscroll)
    engine.selectDrag(GridPoint(3, 0, 32.0, -10.0))
    assertEquals(Autoscroll.UP, engine.autoscroll)
    engine.selectAutoscroll(GridPoint(3, 0, 32.0, -10.0))
    assertFalse(engine.isAtBottom)
    engine.selectRelease(at(3, 0))
    assertEquals(Autoscroll.NONE, engine.autoscroll)
  }

  @Test
  fun pasteWritesTheTextOutsideTheLock() {
    assertEquals(PasteResult.PASTED, engine.paste("ls", allowUnsafe = false))
    assertEquals("ls", events.replies.toString())
    assertFalse(events.lockedDuringEvent)
  }

  @Test
  fun bracketedPasteFramesLinesAndLetsThemThrough() {
    feed("\u001b[?2004h")
    assertEquals(PasteResult.PASTED, engine.paste("a\nb", allowUnsafe = false))
    assertEquals("\u001b[200~a\nb\u001b[201~", events.replies.toString())
  }

  @Test
  fun anUnbracketedLineIsRejectedUnlessAllowed() {
    assertEquals(PasteResult.REJECTED, engine.paste("a\nb", allowUnsafe = false))
    assertEquals("", events.replies.toString())
    assertEquals(PasteResult.PASTED, engine.paste("a\nb", allowUnsafe = true))
    assertEquals("a\rb", events.replies.toString())
  }

  @Test
  fun anEmptyPasteWritesNothing() {
    assertEquals(PasteResult.NOTHING, engine.paste("", allowUnsafe = false))
  }

  private fun linkAt(col: Int, row: Int): LinkTarget? = engine.linkCells(at(col, row))?.let { (cells, index) -> Links.at(cells, index) }

  @Test
  fun aUrlOnScreenIsALink() {
    feed("x https://a.io/b y")
    assertEquals(LinkTarget("https://a.io/b", confirm = false), linkAt(4, 0))
    assertNull(linkAt(0, 0))
  }

  @Test
  fun aUrlWrappedOntoTheNextRowIsOneLink() {
    feed("see https://example.com/long/path ok")
    assertEquals("https://example.com/long/path", linkAt(6, 0)?.url)
    assertEquals("https://example.com/long/path", linkAt(2, 1)?.url)
  }

  @Test
  fun aUrlAfterWideCharactersIsFoundAtItsCell() {
    feed("日本 https://a.io")
    assertEquals("https://a.io", linkAt(6, 0)?.url)
    assertNull(linkAt(1, 0))
  }

  @Test
  fun anOsc8LinkCarriesItsAddress() {
    feed("\u001b]8;;https://a.io/x\u001b\\docs\u001b]8;;\u001b\\ more")
    assertEquals(LinkTarget("https://a.io/x", confirm = true), linkAt(1, 0))
    assertNull(linkAt(6, 0))
  }

  @Test
  fun anOsc8LinkLongerThanAllowedOpensNothing() {
    val uri = "https://a.io/" + "a".repeat(Links.MAX_URL_LENGTH)
    feed("\u001b]8;;$uri\u001b\\docs\u001b]8;;\u001b\\")
    assertNull(linkAt(1, 0))
  }

  @Test
  fun hiddenTextDoesNotLengthenALink() {
    feed("https://a.io\u001b[8m/evil\u001b[0m")
    assertEquals("https://a.io", linkAt(3, 0)?.url)
  }

  @Test
  fun aPointOutsideTheGridHasNoLink() {
    feed("https://a.io")
    assertNull(engine.linkCells(at(-1, 0)))
    assertNull(engine.linkCells(at(0, 9)))
  }

  private fun mouse(action: MouseAction, button: MouseButton?, at: GridPoint, mods: Int = 0) =
    String(engine.encodeMouse(action, button, mods, at, anyButtonPressed = button != null && action != MouseAction.RELEASE))

  @Test
  fun mouseReportsFollowTheTrackingModeTheProgramAsksFor() {
    engine.resize(GridSize(20, 5), 10, 20)
    assertFalse(engine.isMouseTracking)
    assertEquals("", mouse(MouseAction.PRESS, MouseButton.LEFT, at(2, 1)))
    feed("\u001b[?1000h\u001b[?1006h")
    assertTrue(engine.isMouseTracking)
    assertEquals("\u001b[<0;3;2M", mouse(MouseAction.PRESS, MouseButton.LEFT, at(2, 1)))
    assertEquals("\u001b[<0;3;2m", mouse(MouseAction.RELEASE, MouseButton.LEFT, at(2, 1)))
    assertEquals("\u001b[<64;3;2M", mouse(MouseAction.PRESS, MouseButton.WHEEL_UP, at(2, 1)))
    assertEquals("\u001b[<4;1;1M", mouse(MouseAction.PRESS, MouseButton.LEFT, at(0, 0), KeyMods.SHIFT))
  }

  @Test
  fun motionIsReportedOnlyWhenAskedFor() {
    engine.resize(GridSize(20, 5), 10, 20)
    feed("\u001b[?1000h\u001b[?1006h")
    assertEquals("", mouse(MouseAction.MOTION, null, at(4, 1)))
    feed("\u001b[?1003h")
    assertEquals("\u001b[<35;5;2M", mouse(MouseAction.MOTION, null, at(4, 1)))
  }

  @Test
  fun alternateScrollIsOnWithTheAlternateScreenAndOffWithMode1007() {
    assertFalse(engine.isAlternateScroll)
    feed("\u001b[?1049h")
    assertTrue(engine.isAlternateScroll)
    feed("\u001b[?1007l")
    assertFalse(engine.isAlternateScroll)
  }

  @Test
  fun resizeChangesTheGrid() {
    engine.resize(GridSize(30, 8), 10, 20)
    val frame = engine.readFrame(true) { _, _ -> }
    assertEquals(30 to 8, frame.cols to frame.rows)
  }

  @Test
  fun answersQueriesOutsideTheLock() {
    feed("\u001b[6n")
    assertEquals("\u001b[1;1R", events.replies.toString())
    assertFalse(events.lockedDuringEvent)
  }

  @Test
  fun answersTheProgramStatusQueryAndDeliversReports() {
    feed("\u001b]7501;?\u001b\\")
    assertTrue("states=idle,working,done,blocked,error" in events.replies)
    feed("\u001b]7501;state=blocked:kind=permission:app=terraform:msg=QXBwbHk/\u001b\\")
    feed("\u001b]7501;state=working:progress=40:app=build:id=build/test:title=5pel5pys\u0007")
    assertEquals(
      listOf(
        ProgramStatus(ProgramStatus.State.BLOCKED, ProgramStatus.Kind.PERMISSION, null, "", "terraform", "", "Apply?"),
        ProgramStatus(ProgramStatus.State.WORKING, ProgramStatus.Kind.NONE, 40, "build/test", "build", "日本", ""),
      ),
      events.statuses,
    )
  }

  @Test
  fun deliversDirectoriesAsReported() {
    feed("\u001b]7;file://host/Users/me/src\u0007")
    feed("\u001b]7;\u0007")
    assertEquals(listOf("file://host/Users/me/src", ""), events.directories)
  }

  @Test
  fun deliversOnlyPromptStartsFromShellIntegration() {
    feed("\u001b]133;A\u0007$ \u001b]133;B\u0007")
    feed("ls\r\n\u001b]133;C\u0007out\r\n\u001b]133;D;0\u0007")
    assertEquals(1, events.prompts)
    feed("\u001b]133;A\u0007")
    assertEquals(2, events.prompts)
  }

  @Test
  fun deliversTitles() {
    feed("\u001b]2;タイトル\u0007")
    assertEquals(listOf("タイトル"), events.titles)
  }

  @Test
  fun closingTwiceAndUsingAClosedEngineIsHarmless() {
    engine.close()
    engine.close()
    feed("x")
    engine.resize(GridSize(10, 10), 1, 1)
    assertTrue(rows().isEmpty())
    assertEquals(0, engine.encode(KeyInput(GhosttyKey.A, text = "a")).size)
    assertEquals(PasteResult.NOTHING, engine.paste("x", allowUnsafe = true))
  }

  private fun encode(input: KeyInput) = String(engine.encode(input))

  @Test
  fun encodesPlainTextAndControlKeys() {
    assertEquals("a", encode(KeyInput(GhosttyKey.A, text = "a", unshifted = 'a'.code)))
    assertEquals("\u0003", encode(KeyInput(GhosttyKey.C, mods = KeyMods.CTRL, unshifted = 'c'.code)))
    assertEquals("\r", encode(KeyInput(GhosttyKey.ENTER)))
    assertEquals("\u007f", encode(KeyInput(GhosttyKey.BACKSPACE)))
    assertEquals("\t", encode(KeyInput(GhosttyKey.TAB)))
    assertEquals("\u001b[Z", encode(KeyInput(GhosttyKey.TAB, mods = KeyMods.SHIFT)))
    assertEquals("\u001b", encode(KeyInput(GhosttyKey.ESCAPE)))
    assertEquals("\u001b[H", encode(KeyInput(GhosttyKey.HOME)))
    assertEquals("\u001bOP", encode(KeyInput(GhosttyKey.F1)))
  }

  @Test
  fun arrowKeysFollowTheCursorKeyMode() {
    assertEquals("\u001b[A", encode(KeyInput(GhosttyKey.ARROW_UP)))
    feed("\u001b[?1h")
    assertEquals("\u001bOA", encode(KeyInput(GhosttyKey.ARROW_UP)))
  }

  @Test
  fun kittyProtocolTellsShiftEnterApart() {
    feed("\u001b[>1u")
    assertEquals("\r", encode(KeyInput(GhosttyKey.ENTER)))
    assertEquals("\u001b[13;2u", encode(KeyInput(GhosttyKey.ENTER, mods = KeyMods.SHIFT)))
  }

  @Test
  fun releasesAreSilentUnlessAskedFor() {
    val release = KeyInput(GhosttyKey.A, action = KeyAction.RELEASE, unshifted = 'a'.code)
    assertEquals("", encode(release))
    feed("\u001b[>3u")
    assertEquals("\u001b[97;1:3u", encode(release))
  }

  @Test
  fun textFromShiftIsSentAsIs() {
    assertEquals("A", encode(KeyInput(GhosttyKey.A, mods = KeyMods.SHIFT, consumedMods = KeyMods.SHIFT, text = "A", unshifted = 'a'.code)))
    assertEquals("å", encode(KeyInput(GhosttyKey.A, mods = KeyMods.ALT, consumedMods = KeyMods.ALT, text = "å", unshifted = 'a'.code)))
  }

  // The bytes the simulators lens's viewer sends for one frame: zlib-compressed RGB, in chunks, placed at the cursor without moving it.
  private fun sendImage(id: Int, width: Int, height: Int, cols: Int, rows: Int, rgb: ByteArray, at: Pair<Int, Int> = 0 to 0) {
    val deflater = java.util.zip.Deflater().apply { setInput(rgb); finish() }
    val compressed = java.io.ByteArrayOutputStream().also { out -> val buffer = ByteArray(4096); while (!deflater.finished()) out.write(buffer, 0, deflater.deflate(buffer)) }.toByteArray()
    val encoded = java.util.Base64.getEncoder().encodeToString(compressed)
    val chunks = encoded.chunked(16)
    val keys = "a=T,f=24,o=z,i=$id,p=1,C=1,s=$width,v=$height,c=$cols,r=$rows,"
    feed("\u001b[${at.second + 1};${at.first + 1}H")
    chunks.forEachIndexed { index, chunk ->
      feed("\u001b_G${if (index == 0) keys else ""}m=${if (index < chunks.lastIndex) 1 else 0};$chunk\u001b\\")
    }
  }

  private fun frame(all: Boolean = false): Frame = engine.readFrame(all) { _, _ -> }

  private val twoByTwo = byteArrayOf(10, 20, 30, 40, 50, 60, 70, 80, 90, 100, 110, 120)

  @Test
  fun readsAKittyImageAndWhereItIsPlaced() {
    engine.resize(GridSize(20, 5), 10, 20)
    sendImage(id = 7, width = 2, height = 2, cols = 2, rows = 1, rgb = twoByTwo, at = 3 to 1)
    val frame = frame()
    val placement = frame.images.single()
    assertEquals(7, placement.image)
    assertEquals(ImageLayer.ABOVE_TEXT, placement.layer)
    assertEquals(3 to 1, placement.col to placement.row)
    assertEquals(20 to 20, placement.width to placement.height)
    assertEquals(listOf(0, 0, 2, 2), listOf(placement.sourceX, placement.sourceY, placement.sourceWidth, placement.sourceHeight))
    val pixels = frame.pixels.single()
    assertEquals(Triple(7, 2, 2), Triple(pixels.image, pixels.width, pixels.height))
    assertEquals(placement.generation, pixels.generation)
    assertContentEquals(byteArrayOf(10, 20, 30, -1, 40, 50, 60, -1, 70, 80, 90, -1, 100, 110, 120, -1), pixels.rgba)
  }

  @Test
  fun sendsAnImagesPixelsOnlyWhenTheyChange() {
    engine.resize(GridSize(20, 5), 10, 20)
    sendImage(id = 7, width = 2, height = 2, cols = 2, rows = 1, rgb = twoByTwo)
    assertEquals(1, frame().pixels.size)
    feed("x")
    val again = frame()
    assertEquals(1, again.images.size)
    assertEquals(0, again.pixels.size)
    assertEquals(1, frame(all = true).pixels.size)
    sendImage(id = 7, width = 2, height = 2, cols = 2, rows = 1, rgb = twoByTwo.reversedArray())
    assertEquals(1, frame().pixels.size)
  }

  // Both redraw every row, but leave the pixels as they were, so copying them again would only hold the lock longer.
  @Test
  fun aSelectionOrThemeChangeDoesNotSendPixelsAgain() {
    engine.resize(GridSize(20, 5), 10, 20)
    sendImage(id = 7, width = 2, height = 2, cols = 2, rows = 1, rgb = twoByTwo)
    feed("\u001b[4;1Hhello")
    assertEquals(1, frame().pixels.size)
    engine.selectPress(at(0, 3), clock)
    engine.selectDrag(rightOf(4, 3))
    assertEquals("hello", engine.selectedText())
    assertEquals(0, frame().pixels.size)
    engine.setTheme(Theme.LIGHT)
    assertEquals(0, frame().pixels.size)
  }

  @Test
  fun aSnapshotOfAClosedEngineIsEmpty() {
    engine.close()
    assertEquals(0, engine.snapshot().size)
  }

  @Test
  fun aDeletedImageIsNoLongerPlaced() {
    engine.resize(GridSize(20, 5), 10, 20)
    sendImage(id = 1, width = 2, height = 2, cols = 2, rows = 1, rgb = twoByTwo)
    assertEquals(listOf(1), frame().images.map { it.image })
    // The viewer sends each frame under the other of two ids and then deletes the one shown before.
    sendImage(id = 2, width = 2, height = 2, cols = 2, rows = 1, rgb = twoByTwo)
    feed("\u001b_Ga=d,d=I,i=1,q=2\u001b\\")
    assertEquals(listOf(2), frame().images.map { it.image })
    feed("\u001b_Ga=d,d=A,q=2\u001b\\")
    assertEquals(emptyList(), frame().images)
  }

  @Test
  fun aTerminalWithoutImagesReadsNone() {
    feed("hello")
    val frame = frame()
    assertEquals(emptyList(), frame.images)
    assertEquals(emptyList(), frame.pixels)
  }

  // With these media, output from any program, one over ssh included, could make Nikol read local files and learn from the reply whether they exist.
  @Test
  fun readsNoImageFromAFileATemporaryFileOrSharedMemory() {
    // Read from the terminal as well as tried below: a sent image shows only the file medium, since shared memory needs a name of its own and the temporary file medium reads only the folder it is given.
    assertEquals(Triple(false, "", false), engine.kittyImageMedia())
    engine.resize(GridSize(20, 5), 10, 20)
    val folder = java.nio.file.Files.createTempDirectory("nikol-kitty")
    try {
      val file = folder.resolve("tty-graphics-protocol-image.rgb")
      java.nio.file.Files.write(file, twoByTwo)
      val path = java.util.Base64.getEncoder().encodeToString(file.toString().toByteArray())
      events.replies.clear()
      for ((id, medium) in listOf(11 to "f", 12 to "t", 13 to "s")) {
        feed("\u001b_Ga=T,t=$medium,f=24,i=$id,s=2,v=2,c=2,r=1;$path\u001b\\")
      }
      assertEquals(emptyList(), frame().images)
      assertFalse("OK" in events.replies, "replies: ${events.replies}")
      // A temporary file that was read is deleted, which would also tell the sender it was there.
      assertTrue(java.nio.file.Files.exists(file))
    } finally {
      folder.deleteRecursively()
    }
  }

  // The viewer learns the size of its cells from these, and maps a click in pixels onto the device's screen.
  @Test
  fun reportsItsSizeInPixelsAndMousePositionsInPixelsWhenAsked() {
    engine.resize(GridSize(20, 5), 10, 20)
    events.replies.clear()
    feed("\u001b[?2048h")
    assertEquals("\u001b[48;5;20;100;200t", events.replies.toString())
    events.replies.clear()
    feed("\u001b[18t")
    assertEquals("\u001b[8;5;20t", events.replies.toString())
    events.replies.clear()
    engine.resize(GridSize(30, 6), 10, 20)
    assertEquals("\u001b[48;6;30;120;300t", events.replies.toString())
    feed("\u001b[?1002h\u001b[?1006h\u001b[?1016h")
    val pressed = engine.encodeMouse(MouseAction.PRESS, MouseButton.LEFT, 0, GridPoint(3, 2, 35.0, 47.0), anyButtonPressed = false)
    assertEquals("\u001b[<0;35;47M", String(pressed))
  }

  @Test
  fun keepsTwoFramesOfAScreenTheSizeOfAWindow() {
    engine.resize(GridSize(200, 50), 10, 30)
    val width = 2000
    val height = 1500
    val frame = ByteArray(width * height * 3)
    sendImage(id = 1, width = width, height = height, cols = 200, rows = 50, rgb = frame)
    sendImage(id = 2, width = width, height = height, cols = 200, rows = 50, rgb = frame)
    assertEquals(listOf(1, 2), frame().images.map { it.image }.sorted())
  }
  private fun found(): Found? = engine.readFrame(true) { _, _ -> }.found

  private fun findAll(query: String): Found {
    engine.find(query)
    var count = found()?.count
    while (count?.searching == true) count = engine.advanceFind()
    return checkNotNull(found())
  }

  @Test
  fun noSearchAddsNothingToTheFrame() {
    feed("hello")
    assertNull(found())
  }

  @Test
  fun findsTheMatchesOnScreenIgnoringAsciiCase() {
    feed("foo bar\r\nBAR baz")
    val result = findAll("bar")
    assertEquals(FindCount(2, null, false), result.count)
    assertEquals(
      setOf(FoundRange(GridCell(4, 0), GridCell(6, 0)), FoundRange(GridCell(0, 1), GridCell(2, 1))),
      result.matches.toSet(),
    )
    assertNull(result.selected)
  }

  @Test
  fun findsJapaneseText() {
    feed("あいう")
    assertEquals(GridCell(2, 0), findAll("い").matches.single().start)
  }

  @Test
  fun aMatchCanRunOntoTheNextRow() {
    feed("x".repeat(18) + "abcd")
    assertEquals(FoundRange(GridCell(18, 0), GridCell(1, 1)), findAll("abcd").matches.single())
  }

  @Test
  fun steppingGoesTowardOlderMatchesAndBack() {
    feedLines(4)
    assertEquals(4, findAll("line").count.total)
    assertTrue(engine.findStep(older = true))
    assertEquals(0, found()?.count?.selected)
    assertEquals(FoundRange(GridCell(0, 3), GridCell(3, 3)), found()?.selected)
    engine.findStep(older = true)
    assertEquals(1, found()?.count?.selected)
    engine.findStep(older = false)
    assertEquals(0, found()?.count?.selected)
  }

  @Test
  fun steppingScrollsToAMatchInTheScrollback() {
    feedLines(20)
    assertEquals(1, findAll("line3").count.total)
    rows()
    engine.findStep(older = true)
    assertFalse(engine.isAtBottom)
    assertEquals(5, rows(all = false).size)
    val selected = checkNotNull(found()?.selected)
    assertEquals(0, selected.start.col)
    assertTrue(selected.start.row in 0 until 5)
  }

  @Test
  fun steppingWithoutMatchesSelectsNothing() {
    feed("hello")
    findAll("absent")
    assertFalse(engine.findStep(older = true))
  }

  @Test
  fun endingTheSearchRemovesItFromTheFrame() {
    feed("hello")
    findAll("hello")
    engine.find(null)
    assertNull(found())
    assertNull(engine.advanceFind())
  }

  @Test
  fun anEmptyQueryEndsTheSearch() {
    feed("hello")
    findAll("hello")
    engine.find("")
    assertNull(found())
  }

  @Test
  fun closingWhileTheSearchAdvancesIsSafe() {
    feedLines(2000)
    engine.find("line")
    val advancing = Thread { while (engine.advanceFind() != null) continue }
    advancing.start()
    engine.close()
    advancing.join(5000)
    assertFalse(advancing.isAlive)
    assertNull(engine.advanceFind())
  }
  @Test
  fun aScrolledViewportShowsOnlyItsOwnMatches() {
    feedLines(30)
    engine.scroll(-10)
    val result = findAll("line")
    assertEquals(30, result.count.total)
    assertEquals((0 until 5).toList(), result.matches.map { it.start.row }.sorted())
  }

  @Test
  fun theColorSchemeQueryIsAnsweredWithTheThemesShade() {
    feed("\u001b[?996n")
    assertEquals("\u001b[?997;1n", events.replies.toString())
    events.replies.clear()
    engine.setTheme(Theme.LIGHT)
    feed("\u001b[?996n")
    assertEquals("\u001b[?997;2n", events.replies.toString())
  }

  @Test
  fun aProgramThatAskedHearsWhenTheShadeChanges() {
    feed("\u001b[?2031h")
    engine.setTheme(Theme.LIGHT)
    assertEquals("\u001b[?997;2n", events.replies.toString())
    events.replies.clear()
    engine.setTheme(Theme.LIGHT)
    assertEquals("", events.replies.toString())
    engine.setTheme(Theme.DARK)
    assertEquals("\u001b[?997;1n", events.replies.toString())
    assertFalse(events.lockedDuringEvent)
  }

  @Test
  fun aProgramThatDidNotAskHearsNothingWhenTheShadeChanges() {
    engine.setTheme(Theme.LIGHT)
    feed("\u001b[?2031h\u001b[?2031l")
    engine.setTheme(Theme.DARK)
    assertEquals("", events.replies.toString())
  }
}
