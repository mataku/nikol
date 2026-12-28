package io.github.mataku.nikol.app.vt

import io.github.mataku.nikol.app.NEEDS_NATIVE_FILES
import io.github.mataku.nikol.app.terminal.GridSize
import io.github.mataku.nikol.app.terminal.ProgramStatus
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.test.support.macOnly
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class SnapshotTest {
  init {
    macOnly(NEEDS_NATIVE_FILES)
  }

  private class Replies : TerminalEngine.Events {
    val text = StringBuilder()

    override fun onReply(bytes: ByteArray) {
      text.append(String(bytes))
    }

    override fun onStatus(status: ProgramStatus) = Unit

    override fun onTitle(title: String) = Unit

    override fun onDirectory(reported: String) = Unit

    override fun onPromptStarted() = Unit
  }

  private val size = GridSize(20, 5)

  private fun TerminalEngine.feed(text: String) = text.toByteArray().let { feed(it, it.size) }

  private fun TerminalEngine.screen(): List<String> = buildList {
    readFrame(true) { _, row ->
      add(
        buildString {
          for (x in 0 until row.cols) if (row.codepoints[x] != 0) appendCodePoint(row.codepoints[x]) else append(' ')
        }.trimEnd(),
      )
    }
  }

  private fun tracked(): TerminalEngine = TerminalEngine(size, Theme.DEFAULT, Replies()).also { it.trackContinuation(1L shl 20) }

  @Test
  fun aSnapshotTakenInsideASequenceEndsAsTheWholeOutputDoes() {
    val before = "line one\r\nline two\r\n\u001b[3"
    val after = "1mred\u001b[0m and plain\r\n"
    val whole = tracked().apply { feed(before + after) }
    val source = tracked().apply { feed(before) }
    val restored = TerminalEngine(size, Theme.DEFAULT, Replies(), source.snapshot()).apply { feed(after) }
    assertEquals(whole.screen(), restored.screen())
    listOf(whole, source, restored).forEach { it.close() }
  }

  @Test
  fun scrollbackAndTheAlternateScreenComeBack() {
    val source = tracked().apply {
      feed((1..30).joinToString("\r\n") { "row $it" })
      feed("\u001b[?1049hon the alternate screen")
    }
    val restored = TerminalEngine(size, Theme.DEFAULT, Replies(), source.snapshot())
    assertEquals(source.screen(), restored.screen())
    restored.feed("\u001b[?1049l")
    source.feed("\u001b[?1049l")
    assertEquals(source.screen(), restored.screen())
    restored.scroll(-10)
    source.scroll(-10)
    assertEquals(source.screen(), restored.screen())
    listOf(source, restored).forEach { it.close() }
  }

  @Test
  fun theTitleAndTheReportedDirectoryComeBack() {
    val source = tracked().apply { feed("\u001b]2;my title\u0007\u001b]7;file://host/Users/me/src\u0007") }
    val restored = TerminalEngine(size, Theme.DEFAULT, Replies(), source.snapshot())
    assertEquals("my title" to "file://host/Users/me/src", restored.titleAndDirectory())
    listOf(source, restored).forEach { it.close() }
  }

  // The launch may guess a window size other than the one the terminal had when nikol quit.
  @Test
  fun aSnapshotComesBackInATerminalOfAnotherSize() {
    val source = tracked().apply { feed((1..30).joinToString("\r\n") { "row $it" }) }
    val wider = GridSize(40, 8)
    val restored = TerminalEngine(wider, Theme.DEFAULT, Replies(), source.snapshot())
    restored.resize(wider, 0, 0)
    restored.feed("\r\nafter")
    val rows = restored.screen()
    assertEquals(8, rows.size)
    assertEquals("after", rows.last { it.isNotEmpty() })
    listOf(source, restored).forEach { it.close() }
  }

  @Test
  fun modesAProgramSetComeBack() {
    val replies = Replies()
    val source = tracked().apply { feed("\u001b[?2004h\u001b[?1000h\u001b[?2027l") }
    val restored = TerminalEngine(size, Theme.DEFAULT, replies, source.snapshot())
    restored.feed("\u001b[?2004\$p\u001b[?1000\$p\u001b[?2027\$p")
    assertEquals("\u001b[?2004;1\$y\u001b[?1000;1\$y\u001b[?2027;2\$y", replies.text.toString())
    replies.text.clear()
    restored.feed("\u001bc\u001b[?2027\$p")
    assertEquals("\u001b[?2027;1\$y", replies.text.toString())
    listOf(source, restored).forEach { it.close() }
  }

  @Test
  fun aSnapshotThatDoesNotDecodeFailsTheEngineAndANewOneStillStarts() {
    assertFailsWith<IllegalStateException> { TerminalEngine(size, Theme.DEFAULT, Replies(), byteArrayOf(1, 2, 3, 4)) }
    TerminalEngine(size, Theme.DEFAULT, Replies(), null).close()
  }
}
