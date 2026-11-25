package io.github.mataku.nikol.vt

import io.github.mataku.nikol.terminal.GridSize
import io.github.mataku.nikol.terminal.ProgramStatus
import io.github.mataku.nikol.terminal.Theme
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TerminalEngineTest {
  private class Recorder : TerminalEngine.Events {
    val replies = StringBuilder()
    val statuses = ArrayList<ProgramStatus>()
    val titles = ArrayList<String>()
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
