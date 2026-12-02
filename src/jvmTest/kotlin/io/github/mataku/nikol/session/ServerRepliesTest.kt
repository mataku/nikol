package io.github.mataku.nikol.session

import io.github.mataku.nikol.ffi.nativeFile
import io.github.mataku.nikol.process.PtyProcess
import io.github.mataku.nikol.process.RemoteProcess
import io.github.mataku.nikol.process.TerminalServerClient
import io.github.mataku.nikol.terminal.GridSize
import io.github.mataku.nikol.terminal.PasteResult
import io.github.mataku.nikol.terminal.TerminalProcess
import io.github.mataku.nikol.terminal.Theme
import io.github.mataku.nikol.terminal.shellEnvironment
import java.io.ByteArrayOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

class ServerRepliesTest {
  private val server = TerminalServerClient.start(checkNotNull(System.getProperty("nikol.terminalServer")), nativeFile("ctty").absolutePath)
  private val sessions = ArrayList<TerminalSession>()

  @AfterTest
  fun stop() {
    sessions.forEach(TerminalSession::release)
    server.hangUp()
  }

  private class Tee(private val delegate: TerminalProcess) : TerminalProcess by delegate {
    private val output = ByteArrayOutputStream()

    val text: String get() = synchronized(output) { output.toString(Charsets.UTF_8) }

    override fun start(size: GridSize, listener: TerminalProcess.Listener) = delegate.start(
      size,
      object : TerminalProcess.Listener {
        override fun onOutput(buffer: ByteArray, length: Int) {
          synchronized(output) { output.write(buffer, 0, length) }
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
    val session = TerminalSession(tee, GridSize(80, 24), theme) {}.also { sessions += it }
    session.start()
    session.resize(GridSize(80, 24), 9, 18)
    if (paste != null) assertEquals(PasteResult.PASTED, session.paste(paste, allowUnsafe = true))
    val deadline = System.nanoTime() + 10_000_000_000
    while (":END" !in tee.text && System.nanoTime() < deadline) Thread.sleep(10)
    val reply = tee.text.substringAfter("REPLY:", "").substringBefore(":END", "")
    if (":END" !in tee.text) fail("no reply in ${tee.text}")
    return reply
  }

  private val local: (List<String>) -> TerminalProcess = { argv -> PtyProcess(argv, shellEnvironment(System.getenv(), "/bin/zsh")) }
  private val remote: (List<String>) -> TerminalProcess = { argv -> RemoteProcess(server, argv, shellEnvironment(System.getenv(), "/bin/zsh")) }

  @Test
  fun deviceAttributesAndCursorPositionAreAnsweredOnce() {
    val queries = "\\033[c\\033[6n"
    val expected = answers(local, queries)
    assertTrue(expected.isNotEmpty())
    assertEquals(expected, answers(remote, queries))
  }

  @Test
  fun colorQueriesAreAnsweredWithTheThemeColors() {
    val queries = "\\033]10;?\\007\\033]11;?\\007\\033]4;1;?\\007"
    val expected = answers(local, queries)
    assertTrue(expected.isNotEmpty())
    assertEquals(expected, answers(remote, queries))
  }

  @Test
  fun aChangedThemeReachesTheServer() {
    val light = Theme.DEFAULT.let {
      Theme(0x111111, 0xFAFAFA, it.chrome, it.cursor, it.cursorText, it.composing, it.ansi, it.agentMarks, it.extended)
    }
    val queries = "\\033]10;?\\007\\033]11;?\\007"
    val expected = answers(local, queries, light)
    assertEquals(expected, answers(remote, queries, light))
  }

  @Test
  fun sizeReportsUseTheCellSize() {
    val queries = "\\033[14t\\033[16t\\033[18t"
    val expected = answers(local, queries)
    assertTrue(expected.isNotEmpty())
    assertEquals(expected, answers(remote, queries))
  }

  @Test
  fun programStatusQueriesAreAnswered() {
    val queries = "\\033]7501;?\\033\\\\"
    assertEquals(answers(local, queries), answers(remote, queries))
  }

  // A paste is written by the app's engine through the same callback as its answers, which the app drops once the server answers.
  @Test
  fun aPasteStillReachesTheProgram() {
    val expected = answers(local, "", paste = "pasted")
    assertTrue("706173746564" in expected, expected)
    assertEquals(expected, answers(remote, "", paste = "pasted"))
  }
}
