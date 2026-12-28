package io.github.mataku.nikol.platform.process

internal object LinuxServerSocketPlatform : ServerSocketPlatform {
  override val solSocket = 1
  override val sendBuffer = 7
  override val receiveBuffer = 8
  override val receiveTimeout = 20
  override val controlTruncated = 0x8

  // Linux has no such setting for a socket; the JVM handles SIGPIPE itself, so that a write to a peer that has gone fails with EPIPE.
  override val setNoSigpipe = null

  // msg_iovlen, msg_controllen and cmsg_len are 64 bits here. ServerLibc reads and writes their low half, which holds the whole of its small lengths.
  override val messageSize = 56L
  override val messageFlags = 48L
  override val controlHeader = 16
  override val controlLevel = 8
  override val controlAlignment = 8
}
