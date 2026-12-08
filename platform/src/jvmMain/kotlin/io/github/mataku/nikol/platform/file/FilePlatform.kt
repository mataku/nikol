package io.github.mataku.nikol.platform.file

/** The `open` flags, which differ by OS. */
internal interface FilePlatform {
  /** Opens a file only for reading, without following a link, without waiting on a FIFO, and closed in programs nikol starts. */
  val untrustedReadFlags: Int

  /** The same as [untrustedReadFlags], but following a link. */
  val linkedReadFlags: Int

  companion object {
    val current: FilePlatform by lazy {
      val os = System.getProperty("os.name").orEmpty()
      check(os.startsWith("Mac")) { "Nikol has no file support for $os" }
      MacFilePlatform
    }
  }
}

internal object MacFilePlatform : FilePlatform {
  // O_RDONLY, O_NONBLOCK, O_NOFOLLOW and O_CLOEXEC.
  override val untrustedReadFlags = 0 or 0x4 or 0x100 or 0x1000000
  override val linkedReadFlags = 0 or 0x4 or 0x1000000
}
