package io.github.mataku.nikol.process

/**
 * What the system answers differently on each OS: the values and calls that `Libc` leaves out because they are not plain POSIX.
 * Everything in this package that is the same on every POSIX system stays in `Libc` and the classes that call it.
 */
internal interface ProcessPlatform {
  /** The `ioctl` request that sets a terminal's window size (`TIOCSWINSZ`). */
  val setWindowSize: Long

  /**
   * The `posix_spawn` flags that start a program in a session of its own, with signals at their defaults and none blocked,
   * and with none of the app's descriptors left open in it.
   */
  val spawnFlags: Int

  /** The `open` flags that open a file only for reading, without following a link, without waiting on a FIFO, and closed in programs nikol starts. */
  val untrustedReadFlags: Int

  /** The same as [untrustedReadFlags], but following a link. */
  val linkedReadFlags: Int

  /** Where `pw_shell` sits in `struct passwd`, and the size of the struct. */
  val passwdShellOffset: Long
  val passwdSize: Long

  /** The name of the process, as the system shows it, or null when it is gone. */
  fun name(pid: Int): String?

  /** The working directory of the process, or null when it is gone or belongs to another user. */
  fun directory(pid: Int): String?

  fun startMillis(pid: Int): Long?

  /** The id of the process's parent, or null when it is gone. */
  fun parent(pid: Int): Int?

  companion object {
    val current: ProcessPlatform by lazy {
      val os = System.getProperty("os.name").orEmpty()
      check(os.startsWith("Mac")) { "nikol has no process support for $os" }
      MacProcessPlatform
    }
  }
}
