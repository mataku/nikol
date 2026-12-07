package io.github.mataku.nikol.control

import io.github.mataku.nikol.process.ProcessPlatform
import io.github.mataku.nikol.process.PtyProcess
import io.github.mataku.nikol.delegation.AgentDefinition
import io.github.mataku.nikol.delegation.MonotonicClock
import io.github.mataku.nikol.session.ForegroundWatch
import io.github.mataku.nikol.session.KeptServer
import io.github.mataku.nikol.session.SessionHost
import io.github.mataku.nikol.settings.LoadedSettings
import io.github.mataku.nikol.settings.Settings
import io.github.mataku.nikol.settings.SettingsLoad
import io.github.mataku.nikol.state.AppStore
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.state.FakeClipboard
import io.github.mataku.nikol.state.TerminalId
import io.github.mataku.nikol.terminal.Theme
import io.github.mataku.nikol.terminal.shellEnvironment
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AgentRunEndToEndTest {
  private val home = Files.createTempDirectory(Path.of("/tmp"), "nikol")
  private val support = home.resolve("Library/Application Support/nikol")
  private val work = Files.createDirectories(home.resolve("work"))
  private val cli = System.getProperty("nikol.cli")
  private val fakeAgent = home.resolve("fake-agent.sh").apply {
    writeText(
      """
      |#!/bin/sh
      |result=${'$'}(printf '%s' "${'$'}2" | sed -n 's/.*final report to `\([^`]*\)`.*/\1/p')
      |printf '\033]7501;state=working:app=fake\007'
      |sleep 1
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
    PtyProcess(listOf("/bin/sh"), shellEnvironment(System.getenv(), "/bin/sh") + ("HOME" to home.toString()), directory ?: home.toString())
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
  private val server = UnixSocketServer(support.resolve("nikol.sock"), admits = service::admits, handle = service::handleFrom)

  @AfterTest
  fun cleanUp() {
    storeThread.submit { store.run(Command.Quit) }.get(5, TimeUnit.SECONDS)
    server.close()
    storeThread.shutdown()
    home.toFile().deleteRecursively()
  }

  private fun await(what: String, seconds: Long = 30, done: () -> Boolean) {
    val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds)
    while (!done()) {
      check(System.nanoTime() < until) { "timed out waiting for $what" }
      @Suppress("SleepCall") Thread.sleep(100)
    }
  }

  @Test
  fun aCommandInATabStartsAWorkerInTheNextTabAndGetsItsReport() {
    assertTrue(server.start())
    storeThread.submit { store.run(Command.CreateWorkspace()) }.get(5, TimeUnit.SECONDS)
    val caller: TerminalId = store.state.value.active!!
    val out = home.resolve("out.txt")
    val typed = "printf 'Review the branch.' | '$cli' agent start --agent fake --dir '$work' - > '$home/start.txt' 2>&1; " +
      "'$cli' agent wait 1 --timeout 30 > '$out' 2>&1; echo \$? > '$home/code.txt'\r"
    host.session(caller)!!.input(typed.toByteArray())
    await("the wait to end") { home.resolve("code.txt").exists() }
    assertEquals("run 1 (tab 2)", home.resolve("start.txt").readText().trim())
    assertEquals("0", home.resolve("code.txt").readText().trim(), out.readText())
    assertEquals("fake report for: Review the branch.", out.readText().trim())
    val workspace = store.state.value.workspaces.single()
    assertEquals(2, workspace.tabs.size)
    assertEquals(caller, workspace.activeTerminal)
  }
}
