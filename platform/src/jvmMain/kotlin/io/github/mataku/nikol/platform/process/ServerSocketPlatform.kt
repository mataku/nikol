package io.github.mataku.nikol.platform.process

/** The values and struct layouts of the socket calls in [ServerLibc] that differ by OS. */
internal interface ServerSocketPlatform {
  val solSocket: Int
  val sendBuffer: Int
  val receiveBuffer: Int
  val receiveTimeout: Int

  /** `MSG_CTRUNC`: descriptors that came with a message did not fit and are lost. */
  val controlTruncated: Int

  /** The `fcntl` command that keeps a write to a peer that has gone from raising SIGPIPE, or null where a write needs none. */
  val setNoSigpipe: Int?

  /** The size of `struct msghdr` and where `msg_flags` sits in it; the fields before it are at the same places on every 64-bit system. */
  val messageSize: Long
  val messageFlags: Long

  /** The size of `struct cmsghdr`, where `cmsg_level` sits in it with `cmsg_type` after it, and what the next header is aligned to. */
  val controlHeader: Int
  val controlLevel: Int
  val controlAlignment: Int

  companion object {
    val current: ServerSocketPlatform by lazy {
      val os = System.getProperty("os.name").orEmpty()
      check(os.startsWith("Mac")) { "Nikol has no terminal server support for $os" }
      MacServerSocketPlatform
    }
  }
}

internal object MacServerSocketPlatform : ServerSocketPlatform {
  override val solSocket = 0xFFFF
  override val sendBuffer = 0x1001
  override val receiveBuffer = 0x1002
  override val receiveTimeout = 0x1006
  override val controlTruncated = 0x20

  // F_SETNOSIGPIPE.
  override val setNoSigpipe = 73

  override val messageSize = 48L
  override val messageFlags = 44L
  override val controlHeader = 12
  override val controlLevel = 4
  override val controlAlignment = 4
}
