package io.github.mataku.nikol.platform.process

import io.github.mataku.nikol.platform.ffi.forThisSystem
import java.lang.foreign.MemorySegment

/**
 * What the system answers differently on each OS: the values and calls that `Libc` leaves out because they are not plain POSIX.
 * Everything in this package that is the same on every POSIX system stays in `Libc` and the classes that call it.
 */
interface ProcessPlatform {
  /** The `ioctl` request that sets a terminal's window size (`TIOCSWINSZ`). */
  val setWindowSize: Long

  /**
   * The `posix_spawn` flags that start a program in a session of its own, with signals at their defaults and none blocked.
   * Together with [closeOthers], they leave none of the app's descriptors open in it, as long as the spawn's file actions set up every descriptor below the first one closed.
   */
  val spawnFlags: Int

  /** The room to allocate for a `posix_spawnattr_t`, a `posix_spawn_file_actions_t` and a `sigset_t`, in bytes. */
  val spawnAttributesSize: Long
  val spawnActionsSize: Long
  val signalSetSize: Long

  /** Added last to a spawn's file [actions]: closes the descriptors from [first] up in the program, where [spawnFlags] cannot say so. */
  fun closeOthers(actions: MemorySegment, first: Int)

  /** Where `pw_shell` sits in `struct passwd`, and the size of the struct. */
  val passwdShellOffset: Long
  val passwdSize: Long

  /** The shell of an account that names none. */
  val fallbackShell: String

  /**
   * What to wait on before each read of [terminal], the app's end of the terminal that [pid], a child not waited for yet, runs in.
   * Null where the read itself returns once the program ends, even while a program it left behind holds the terminal.
   */
  fun outputWait(terminal: Int, pid: Int): OutputWait?

  /** Runs [command] in a shell that reads none of the user's startup files. */
  fun commandLine(command: String): List<String>

  /** A program that does nothing for as long as it is left running. */
  val idleCommandLine: List<String>

  /** The name of the process, as the system shows it, or null when it is gone. */
  fun name(pid: Int): String?

  /** The working directory of the process, or null when it is gone or belongs to another user. */
  fun directory(pid: Int): String?

  fun startMillis(pid: Int): Long?

  /** The id of the process's parent, or null when it is gone. */
  fun parent(pid: Int): Int?

  /** A source of exits, and where the system tells them of execs and signals, of other processes, or null where the system has none and callers look on a timer. */
  fun processEvents(): ProcessEvents?

  companion object {
    val current: ProcessPlatform by lazy { forThisSystem("process", { MacProcessPlatform }, { LinuxProcessPlatform }) }
  }
}
