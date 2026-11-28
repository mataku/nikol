package io.github.mataku.nikol.vt

import io.github.mataku.nikol.terminal.GridSize
import io.github.mataku.nikol.terminal.PasteResult
import io.github.mataku.nikol.terminal.ProgramStatus
import io.github.mataku.nikol.terminal.Theme
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TerminalEngineTest {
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
  fun theWheelBecomesArrowKeysOnTheAlternateScreen() {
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
}
