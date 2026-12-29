package io.github.mataku.nikol.app.session

import io.github.mataku.nikol.terminal.runtime.process.AwaitedOutput
import io.github.mataku.nikol.terminal.runtime.process.makeFifo
import io.github.mataku.nikol.terminal.runtime.process.releaseFifo
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.TimeUnit
import java.util.concurrent.CompletableFuture
import io.github.mataku.nikol.platform.file.nativeFile
import io.github.mataku.nikol.terminal.runtime.process.PtyProcess
import io.github.mataku.nikol.terminal.runtime.server.RemoteProcess
import io.github.mataku.nikol.terminal.runtime.server.TerminalServerClient
import io.github.mataku.nikol.terminal.runtime.server.startServer
import io.github.mataku.nikol.terminal.runtime.GridSize
import io.github.mataku.nikol.terminal.runtime.PasteResult
import io.github.mataku.nikol.terminal.runtime.process.TerminalProcess
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.terminal.runtime.process.shellEnvironment
import kotlin.io.path.deleteRecursively
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

class ServerRepliesTest {
  private val server = startServer()
  private val sessions = ArrayList<TerminalSession>()
  private val folder = Files.createTempDirectory("nikol-replies")
  private val holds = AtomicInteger()

  @AfterTest
  fun stop() {
    sessions.forEach(TerminalSession::release)
    server.hangUp()
    folder.deleteRecursively()
  }

  private class Tee(private val delegate: TerminalProcess) : TerminalProcess by delegate {
    private val output = AwaitedOutput()

    val text: String get() = output.text

    fun await(expected: String) = output.await(10) { expected in it }

    override fun start(size: GridSize, listener: TerminalProcess.Listener) = delegate.start(
      size,
      object : TerminalProcess.Listener {
        override fun onOutput(buffer: ByteArray, length: Int) {
          // After the app's engine took it, so that a text awaited here has every answer of the app's to what came before it queued.
          listener.onOutput(buffer, length)
          output.write(buffer, length)
        }

        override fun onExit(code: Int) = listener.onExit(code)
      },
    )
  }

  private fun script(ask: String, read: String) =
    "stty raw -echo; $ask; s=''; while IFS= read -r -s $read; do s+=\$c; done; " +
      "print -n 'REPLY:'; print -rn -- \$s | od -An -tx1 | tr -d ' \\n'; print ':END'"

  private fun answers(process: (List<String>) -> TerminalProcess, queries: String, theme: Theme = Theme.DEFAULT, paste: String? = null): String {
    val hold = folder.resolve("hold-${holds.incrementAndGet()}").also(::makeFifo)
    val ask = "printf '${queries}asking'; : < '$hold'; printf asked"
    val tee = Tee(process(listOf("/bin/zsh", "-f", "-c", script(ask, "-k 1 c && [[ \$c != $LAST ]]"))))
    // Made with the cell size rather than resized after the start: the program asks at once, before a later resize could reach the server.
    val session = TerminalSession(tee, GridSize(80, 24), theme, cellWidth = 9, cellHeight = 18) {}.also { synchronized(sessions) { sessions += it } }
    session.start()
    if (paste != null) assertEquals(PasteResult.PASTED, session.paste(paste, allowUnsafe = true))
    // The server forwards what it read before it answers the queries in it, but reads on only after. So "asked", printed once "asking" was read, shows here after every answer was queued, a second one too, and what is typed then comes last.
    if (!tee.await("asking")) fail("no queries in ${tee.text}")
    releaseFifo(hold)
    if (!tee.await("asked")) fail("the program did not go on in ${tee.text}")
    session.input(LAST.toByteArray())
    if (!tee.await(":END")) fail("no reply in ${tee.text}")
    val reply = tee.text.substringAfter("REPLY:", "").substringBefore(":END", "")
    return reply
  }

  // Not one after the other: each starts a shell.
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

  // Ends after a second of silence once a first byte came, however long that takes, which catches a second report: the theme reaches the server over another socket than input, so nothing typed after the change is sure to come after the report.
  private fun reportAfterThemeChange(process: (List<String>) -> TerminalProcess): String {
    val tee = Tee(process(listOf("/bin/zsh", "-f", "-c", script("printf '\\033[?2031hready'", "\${s:+-t} \${s:+1} -k 1 c"))))
    val session = TerminalSession(tee, GridSize(80, 24), Theme.DARK) {}.also { synchronized(sessions) { sessions += it } }
    session.start()
    if (!tee.await("ready")) fail("no ready in ${tee.text}")
    session.setTheme(Theme.LIGHT)
    if (!tee.await(":END")) fail("no reply in ${tee.text}")
    return tee.text.substringAfter("REPLY:").substringBefore(":END")
  }

  private companion object {
    /** Typed last; in no answer. */
    const val LAST = "@"
    const val DARK_REPORT = "1b5b3f3939373b316e"
    const val LIGHT_REPORT = "1b5b3f3939373b326e"
  }
}
