package io.github.mataku.nikol.platform.process

/**
 * What the system answers differently on each OS: the values and calls that `Libc` leaves out because they are not plain POSIX.
 * Everything in this package that is the same on every POSIX system stays in `Libc` and the classes that call it.
 */
interface ProcessPlatform {
  /** The `ioctl` request that sets a terminal's window size (`TIOCSWINSZ`). */
  val setWindowSize: Long

  /**
   * The `posix_spawn` flags that start a program in a session of its own, with signals at their defaults and none blocked,
   * and with none of the app's descriptors left open in it.
   */
  val spawnFlags: Int

  /** Where `pw_shell` sits in `struct passwd`, and the size of the struct. */
  val passwdShellOffset: Long
  val passwdSize: Long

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

  /** A source of exits, execs and signals of other processes, or null where the system has none and callers look on a timer. */
  fun processEvents(): ProcessEvents?

  companion object {
    val current: ProcessPlatform by lazy {
      val os = System.getProperty("os.name").orEmpty()
      check(os.startsWith("Mac")) { "Nikol has no process support for $os" }
      MacProcessPlatform
    }
  }
}
