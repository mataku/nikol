package io.github.mataku.nikol.app.session

import io.github.mataku.nikol.app.process.AwaitedOutput
import java.util.concurrent.TimeUnit
import java.util.concurrent.CompletableFuture
import io.github.mataku.nikol.app.ffi.nativeFile
import io.github.mataku.nikol.app.process.PtyProcess
import io.github.mataku.nikol.app.process.RemoteProcess
import io.github.mataku.nikol.app.process.TerminalServerClient
import io.github.mataku.nikol.app.terminal.GridSize
import io.github.mataku.nikol.app.terminal.PasteResult
import io.github.mataku.nikol.app.terminal.TerminalProcess
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.app.terminal.shellEnvironment
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

class ServerRepliesTest {
  private val server = io.github.mataku.nikol.app.process.startServer()
  private val sessions = ArrayList<TerminalSession>()

  @AfterTest
  fun stop() {
    sessions.forEach(TerminalSession::release)
    server.hangUp()
  }

  private class Tee(private val delegate: TerminalProcess) : TerminalProcess by delegate {
    private val output = AwaitedOutput()

    val text: String get() = output.text

    fun await(expected: String) = output.await(10) { expected in it }

    override fun start(size: GridSize, listener: TerminalProcess.Listener) = delegate.start(
      size,
      object : TerminalProcess.Listener {
        override fun onOutput(buffer: ByteArray, length: Int) {
          output.write(buffer, length)
          listener.onOutput(buffer, length)
        }

        override fun onExit(code: Int) = listener.onExit(code)
      },
    )
  }

  private fun script(queries: String) =
    "stty raw -echo; printf '$queries'; s=''; while IFS= read -r -s -t 1 -k 1 c; do s+=\$c; done; " +
      "print -n 'REPLY:'; print -rn -- \$s | od -An -tx1 | tr -d ' \\n'; print ':END'"

  private fun answers(process: (List<String>) -> TerminalProcess, queries: String, theme: Theme = Theme.DEFAULT, paste: String? = null): String {
    val tee = Tee(process(listOf("/bin/zsh", "-f", "-c", script(queries))))
    // Made with the cell size rather than resized after the start: the program asks at once, before a later resize could reach the server.
    val session = TerminalSession(tee, GridSize(80, 24), theme, cellWidth = 9, cellHeight = 18) {}.also { synchronized(sessions) { sessions += it } }
    session.start()
    if (paste != null) assertEquals(PasteResult.PASTED, session.paste(paste, allowUnsafe = true))
    if (!tee.await(":END")) fail("no reply in ${tee.text}")
    val reply = tee.text.substringAfter("REPLY:", "").substringBefore(":END", "")
    return reply
  }

  // Not one after the other: each ends only after a second of silence, the wait that catches a second answer to a query, and the two waits would add up.
  private fun bothAnswers(queries: String, theme: Theme = Theme.DEFAULT, paste: String? = null): Pair<String, String> {
    val local = CompletableFuture.supplyAsync { answers(local, queries, theme, paste) }
    val remote = answers(remote, queries, theme, paste)
    return local.get(20, TimeUnit.SECONDS) to remote
  }

  private val local: (List<String>) -> TerminalProcess = { argv -> PtyProcess(argv, shellEnvironment(System.getenv(), "/bin/zsh")) }
  private val remote: (List<String>) -> TerminalProcess = { argv -> RemoteProcess(server, argv, shellEnvironment(System.getenv(), "/bin/zsh")) }

  @Test
  fun deviceAttributesAndCursorPositionAreAnsweredOnce() {
    val queries = "\\033[c\\033[6n"
    val (expected, reached) = bothAnswers(queries)
    assertTrue(expected.isNotEmpty())
    assertEquals(expected, reached)
  }

  @Test
  fun colorQueriesAreAnsweredWithTheThemeColors() {
    val queries = "\\033]10;?\\007\\033]11;?\\007\\033]4;1;?\\007"
    val (expected, reached) = bothAnswers(queries)
    assertTrue(expected.isNotEmpty())
    assertEquals(expected, reached)
  }

  @Test
  fun aChangedThemeReachesTheServer() {
    val light = Theme.DEFAULT.let {
      Theme(0x111111, 0xFAFAFA, it.chrome, it.cursor, it.cursorText, it.composing, it.ansi, it.agentMarks, it.extended)
    }
    val queries = "\\033]10;?\\007\\033]11;?\\007"
    val (expected, reached) = bothAnswers(queries, light)
    val text = expected.chunked(2).map { it.toInt(16).toChar() }.joinToString("").lowercase()
    assertTrue("11/11" in text && "fa/fa" in text, text)
    assertEquals(expected, reached)
  }

  @Test
  fun sizeReportsUseTheCellSize() {
    val queries = "\\033[14t\\033[16t\\033[18t"
    val (expected, reached) = bothAnswers(queries)
    assertTrue(expected.isNotEmpty())
    assertEquals(expected, reached)
  }

  @Test
  fun programStatusQueriesAreAnswered() {
    val queries = "\\033]7501;?\\033\\\\"
    val (expected, reached) = bothAnswers(queries)
    assertTrue(expected.isNotEmpty())
    assertEquals(expected, reached)
  }

  // A paste is written by the app's engine through the same callback as its answers, which the app drops once the server answers.
  @Test
  fun aPasteStillReachesTheProgram() {
    val (expected, reached) = bothAnswers("", paste = "pasted")
    assertTrue("706173746564" in expected, expected)
    assertEquals(expected, reached)
  }

  @Test
  fun theColorSchemeQueryIsAnsweredOnceWithTheThemesShade() {
    assertEquals(DARK_REPORT to DARK_REPORT, bothAnswers("\\033[?996n", Theme.DARK))
    assertEquals(LIGHT_REPORT to LIGHT_REPORT, bothAnswers("\\033[?996n", Theme.LIGHT))
  }

  @Test
  fun aProgramThatAskedHearsOnceWhenTheShadeChanges() {
    val local = CompletableFuture.supplyAsync { reportAfterThemeChange(local) }
    assertEquals(LIGHT_REPORT, reportAfterThemeChange(remote))
    assertEquals(LIGHT_REPORT, local.get(20, TimeUnit.SECONDS))
  }

  private fun reportAfterThemeChange(process: (List<String>) -> TerminalProcess): String {
    val tee = Tee(process(listOf("/bin/zsh", "-f", "-c", script("\\033[?2031hready"))))
    val session = TerminalSession(tee, GridSize(80, 24), Theme.DARK) {}.also { synchronized(sessions) { sessions += it } }
    session.start()
    if (!tee.await("ready")) fail("no ready in ${tee.text}")
    session.setTheme(Theme.LIGHT)
    if (!tee.await(":END")) fail("no reply in ${tee.text}")
    return tee.text.substringAfter("REPLY:").substringBefore(":END")
  }

  private companion object {
    const val DARK_REPORT = "1b5b3f3939373b316e"
    const val LIGHT_REPORT = "1b5b3f3939373b326e"
  }
}
