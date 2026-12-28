package io.github.mataku.nikol.app.control

import io.github.mataku.nikol.app.NEEDS_AGENT_COMMANDS
import io.github.mataku.nikol.app.process.readFifo
import io.github.mataku.nikol.app.process.makeFifo
import io.github.mataku.nikol.app.process.releaseFifo
import io.github.mataku.nikol.agent.protocol.Methods
import io.github.mataku.nikol.test.support.macOnly
import kotlin.concurrent.thread
import io.github.mataku.nikol.platform.process.ProcessPlatform
import io.github.mataku.nikol.app.process.PtyProcess
import io.github.mataku.nikol.settings.core.delegation.AgentDefinition
import io.github.mataku.nikol.app.delegation.MonotonicClock
import io.github.mataku.nikol.app.session.ForegroundWatch
import io.github.mataku.nikol.app.session.KeptServer
import io.github.mataku.nikol.app.session.SessionHost
import io.github.mataku.nikol.settings.core.LoadedSettings
import io.github.mataku.nikol.settings.core.Settings
import io.github.mataku.nikol.settings.core.SettingsLoad
import io.github.mataku.nikol.app.state.AppStore
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.app.state.FakeClipboard
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.app.terminal.shellEnvironment
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.io.path.deleteRecursively
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AgentRunEndToEndTest {
  init {
    macOnly(NEEDS_AGENT_COMMANDS)
  }

  private val home = Files.createTempDirectory(Path.of("/tmp"), "nikol")
  private val support = home.resolve("Library/Application Support/nikol")
  private val work = Files.createDirectories(home.resolve("work"))
  private val cli = System.getProperty("nikol.cli")
  // The agent reports only once `agent wait` asks, so that the run is still at work when the command comes, however long that takes.
  private val waited = home.resolve("waited").also(::makeFifo)
  private val fakeAgent = home.resolve("fake-agent.sh").apply {
    writeText(
      """
      |#!/bin/sh
      |result=${'$'}(printf '%s' "${'$'}2" | sed -n 's/.*final report to `\([^`]*\)`.*/\1/p')
      |printf '\033]7501;state=working:app=fake\007'
      |: < '$waited'
      |printf 'fake report for: %s\n' "${'$'}(printf '%s' "${'$'}2" | head -n 1)" > "${'$'}result"
      |printf '\033]7501;state=done:app=fake\007'
      |exec sleep 60
      |
      """.trimMargin(),
    )
    toFile().setExecutable(true)
  }
  private val storeThread = Executors.newSingleThreadExecutor()
  private val host = SessionHost(Theme.DEFAULT, KeptServer.None, ForegroundWatch(ProcessPlatform.current.processEvents())) { directory ->
    // Without a history file: a shell writes it as it ends, which Quit does not wait for, and so into the folder while the test deletes it.
    val variables = mapOf("HOME" to home.toString(), "HISTFILE" to "")
    PtyProcess(listOf("/bin/sh"), shellEnvironment(System.getenv(), "/bin/sh") + variables, directory ?: home.toString())
  }
  private val settings = Settings(agents = mapOf("fake" to AgentDefinition(fakeAgent.toString())))
  private val store = AppStore(host, FakeClipboard(), LoadedSettings(settings, SettingsLoad.OK)) { storeThread.execute(it) }
  private val service = AgentRunService(
    support.resolve("runs"),
    RoleFiles(home.resolve(".config/nikol/roles")),
    state = { store.state.value },
    run = { command -> storeThread.execute { store.run(command) } },
    probe = host::probe,
    shellOf = host::shellProcessId,
    parentOf = ProcessPlatform.current::parent,
    clock = MonotonicClock::millis,
  )
  private val server = UnixSocketServer(support.resolve("nikol.sock"), admits = service::admits, handle = { caller, line, peerGone ->
    if (Methods.WAIT in line) thread(isDaemon = true) { releaseFifo(waited) }
    service.handleFrom(caller, line, peerGone)
  })

  @AfterTest
  fun cleanUp() {
    storeThread.submit { store.run(Command.Quit) }.get(5, TimeUnit.SECONDS)
    server.close()
    storeThread.shutdown()
    home.deleteRecursively()
  }


  @Test
  fun aCommandInATabStartsAWorkerInTheNextTabAndGetsItsReport() {
    assertTrue(server.start())
    storeThread.submit { store.run(Command.CreateWorkspace()) }.get(5, TimeUnit.SECONDS)
    val caller: TerminalId = store.state.value.active!!
    val out = home.resolve("out.txt")
    val code = home.resolve("code.txt").also(::makeFifo)
    val typed = "printf 'Review the branch.' | '$cli' agent start --agent fake --dir '$work' - > '$home/start.txt' 2>&1; " +
      "'$cli' agent wait 1 --timeout 30 > '$out' 2>&1; echo \$? > '$home/code.txt'\r"
    host.session(caller)!!.input(typed.toByteArray())
    val exitCode = readFifo(code, 30).trim()
    assertEquals("run 1 (tab 2)", home.resolve("start.txt").readText().trim())
    assertEquals("0", exitCode, out.readText())
    val printed = out.readText().lines().filter { it.isNotBlank() }
    assertEquals("fake report for: Review the branch.", printed.first())
    assertTrue(Regex("nikol: run 1 finished in \\d+s").matches(printed.last()), out.readText())
    assertEquals(2, printed.size, out.readText())
    val workspace = store.state.value.workspaces.single()
    assertEquals(2, workspace.tabs.size)
    assertEquals(caller, workspace.activeTerminal)
  }
}
