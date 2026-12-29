package io.github.mataku.nikol.terminal.runtime.server

import java.net.UnixDomainSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.SelectionKey
import java.nio.channels.Selector
import java.nio.channels.SocketChannel

fun main(args: Array<String>) {
  // Opened before the connect, and the wait counted from the connect: a pause between the two on a loaded machine would let the server's close of a silent peer, a second after the connect, pass for a refusal.
  val selector = Selector.open()
  val until = System.nanoTime() + (args[1].toDouble() * 1_000_000_000).toLong()
  // On stdout, which the test reads, so that its failure says why rather than showing nothing.
  val channel = try {
    SocketChannel.open(UnixDomainSocketAddress.of(args[0]))
  } catch (e: java.io.IOException) {
    println("not connected: ${e.message}")
    return
  }
  channel.configureBlocking(false)
  channel.register(selector, SelectionKey.OP_READ)
  val left = (until - System.nanoTime()) / 1_000_000
  println(
    when {
      left <= 0 -> "late"
      selector.select(left) == 0 -> "admitted"
      channel.read(ByteBuffer.allocate(1)) < 0 -> if (System.nanoTime() <= until) "refused" else "late"
      else -> "answered"
    },
  )
}
