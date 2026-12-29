package io.github.mataku.nikol.app.memorywatch

import com.sun.management.UnixOperatingSystemMXBean
import io.github.mataku.nikol.app.AppLaunch
import io.github.mataku.nikol.app.launchApp
import io.github.mataku.nikol.terminal.runtime.process.DeferredProcess
import io.github.mataku.nikol.terminal.runtime.server.RemoteProcess
import io.github.mataku.nikol.app.session.TerminalServers
import io.github.mataku.nikol.app.state.AppState
import io.github.mataku.nikol.app.state.AppStore
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.terminal.runtime.process.TerminalProcess
import io.github.mataku.nikol.terminal.runtime.process.shellEnvironment
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import java.lang.management.ManagementFactory
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.swing.SwingUtilities
import kotlin.concurrent.thread
import kotlin.system.exitProcess

private const val CYCLES = 6
private const val TABS = 20
private const val START_WAIT_MILLIS = 60_000L
private const val CYCLE_WAIT_MILLIS = 300_000L
private const val FOOTPRINT_WAIT_SECONDS = 60L
private const val SHELL = "/bin/zsh"

/**
 * Opens [TABS] tabs, has each print a file that fills its scrollback and end, and measures Nikol's processes once every tab is gone, [CYCLES] times.
 * Started by `scripts/memory/run.sh` through `:app:runMemoryWatch` with the file to print and the report to write; the window is the app's own, built by [launchApp].
 */
fun main(args: Array<String>) {
  val (workload, report) = args.map(::File).takeIf { it.size == 2 } ?: run {
    System.err.println("usage: MemoryWatch <file each tab prints> <report.json>")
    exitProcess(2)
  }
  val watch = MemoryWatch(workload, report)
  launchApp(AppLaunch(watch::newProcess, throwaway = true, onStarted = watch::start, exitProcessOnExit = false))
  // The app also quits on its own when its last tab ends, as every tab does once the terminal server is gone.
  watch.end("the app quit before the watch ended")
  exitProcess(if (watch.succeeded) 0 else 1)
}

private class MemoryWatch(private val workload: File, private val report: File) {
  private val anchorTaken = AtomicBoolean(false)
  private val lock = Any()
  private val samples = ArrayList<MemorySample>()
  private var ended = false

  @Volatile
  var succeeded = false
    private set

  // The first tab never ends, since closing the last tab of the last workspace quits the app; it waits on its terminal's input.
  // A shell given typed commands is not used: the user's shell config could change titles and output between runs.
  fun newProcess(directory: String?): TerminalProcess {
    val command = if (anchorTaken.compareAndSet(false, true)) "exec cat" else "cat ${quoted(workload.absolutePath)}"
    val home = System.getProperty("user.home")
    val environment = shellEnvironment(System.getenv(), SHELL)
    return DeferredProcess {
      // Without the server the tabs would run inside the app and the server would go unmeasured; every tab, the first one too, then ends, and the app quits.
      val server = TerminalServers.current() ?: error("the terminal server did not start")
      RemoteProcess(server, listOf(SHELL, "-f", "-c", command), environment, directory ?: home, fallbackDirectory = home)
    }
  }

  fun start(store: AppStore) {
    thread(name = "memory-watch", isDaemon = true) {
      val error = try {
        runBlocking { withTimeout(START_WAIT_MILLIS) { store.state.first { it.terminals.isNotEmpty() } } }
        repeat(CYCLES) { cycle(store, it + 1) }
        null
      } catch (e: Exception) {
        e.toString()
      }
      end(error)
      SwingUtilities.invokeLater { store.run(Command.Quit) }
    }
  }

  /** Writes the report for good, with [error] when it is not null; only the first call counts. */
  fun end(error: String?) {
    synchronized(lock) {
      if (ended) return
      ended = true
      write(error)
      succeeded = error == null
    }
  }

  private fun write(error: String?) {
    report.writeText(memoryReport(samples, error).toString())
  }

  private fun cycle(store: AppStore, number: Int) {
    var opened = emptySet<TerminalId>()
    // In one turn of the UI thread, so that no tab can end before it is counted: exits reach the store on the same thread.
    SwingUtilities.invokeAndWait {
      val before = store.state.value.terminals.keys
      repeat(TABS) { store.run(Command.CreateTab()) }
      opened = store.state.value.terminals.keys - before
    }
    check(opened.size == TABS) { "cycle $number opened ${opened.size} tabs of $TABS" }
    runBlocking { withTimeout(CYCLE_WAIT_MILLIS) { store.state.first { state: AppState -> state.terminals.keys.none(opened::contains) } } }
    // The store drops a terminal from the state before it releases the terminal's screen, in the same turn of the UI thread; this waits for that turn to end.
    SwingUtilities.invokeAndWait {}
    val sample = measure(number)
    synchronized(lock) {
      if (ended) return
      samples += sample
      // After each cycle, so that a run stopped by the workflow's timeout still leaves the cycles it measured.
      write(null)
    }
    println("nikol-memory cycle $number")
  }

  private fun measure(cycle: Int): MemorySample {
    // Twice: objects with finalizers or cleaners are freed only by a later collection.
    repeat(2) { System.gc() }
    val heap = ManagementFactory.getMemoryMXBean().heapMemoryUsage.used
    val threads = ManagementFactory.getThreadMXBean().threadCount
    val descriptors = (ManagementFactory.getOperatingSystemMXBean() as? UnixOperatingSystemMXBean)?.openFileDescriptorCount
    val app = ProcessHandle.current()
    val lensServers = app.children().filter { commandOf(it).contains("nikol-lens-server") }.toList()
    // Found by its path rather than among the children: a server an earlier run left is not this app's child.
    val terminalServer = System.getProperty("nikol.terminalServer")?.let { File(it).canonicalPath }?.let { path ->
      ProcessHandle.allProcesses().filter { commandOf(it) == path }.findFirst().orElse(null)
    }
    // For scripts/memory/run.sh, which ends the server after the app has quit, by this pid rather than by a pattern that could match another one.
    terminalServer?.let { println("nikol-memory terminal-server ${it.pid()}") }
    return MemorySample(
      cycle,
      heap,
      footprint(app.pid()),
      terminalServer?.let { footprint(it.pid()) },
      lensServers.map { footprint(it.pid()) },
      threads,
      descriptors,
    )
  }

  // Written to a file rather than read from a pipe, so that a footprint that hangs is ended at the deadline instead of holding the read.
  private fun footprint(pid: Long): Long? {
    val output = File.createTempFile("nikol-footprint", ".txt")
    try {
      val process = ProcessBuilder("footprint", "-f", "bytes", "--noCategories", "-p", pid.toString())
        .redirectErrorStream(true)
        .redirectOutput(output)
        .redirectInput(ProcessBuilder.Redirect.from(File("/dev/null")))
        .start()
      if (!process.waitFor(FOOTPRINT_WAIT_SECONDS, TimeUnit.SECONDS)) {
        process.destroyForcibly()
        return null
      }
      return parseFootprint(output.readText())
    } finally {
      output.delete()
    }
  }

  private fun commandOf(process: ProcessHandle): String = process.info().command().orElse("")

  private fun quoted(text: String) = "'" + text.replace("'", "'\\''") + "'"
}
