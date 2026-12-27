package io.github.mataku.nikol.app.control

import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.io.path.deleteRecursively
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UnixSocketServerTest {
  // Short, since a socket path may have at most 103 bytes and the temporary folder of macOS is long.
  private val folder = Files.createTempDirectory(Path.of("/tmp"), "nikol")
  private val path = folder.resolve("s.sock")
  private val servers = ArrayList<UnixSocketServer<*>>()

  @AfterTest
  fun cleanUp() {
    servers.forEach { it.close() }
    folder.deleteRecursively()
  }

  private fun server(handle: (Int, String) -> String) = UnixSocketServer(path, admits = { it }, handle = { pid, line, _ -> handle(pid, line) }).also { servers += it }

  private fun request(line: String): String = SocketChannel.open(StandardProtocolFamily.UNIX).use { channel ->
    channel.connect(UnixDomainSocketAddress.of(path))
    channel.write(ByteBuffer.wrap("$line\n".toByteArray()))
    val buffer = ByteBuffer.allocate(1 shl 20)
    while (channel.read(buffer) >= 0) continue
    String(buffer.array(), 0, buffer.position()).trimEnd('\n')
  }

  // The server may close before the line is written or read, which fails with a broken pipe or a reset; either way the line went unread.
  private fun requestToAServerThatMayCloseFirst(line: String): String = SocketChannel.open(StandardProtocolFamily.UNIX).use { channel ->
    channel.connect(UnixDomainSocketAddress.of(path))
    val _ = runCatching { channel.write(ByteBuffer.wrap("$line\n".toByteArray())) }
    val buffer = ByteBuffer.allocate(1 shl 20)
    val _ = runCatching { while (channel.read(buffer) >= 0) continue }
    String(buffer.array(), 0, buffer.position()).trimEnd('\n')
  }

  @Test
  fun answersWithTheHandlersLineAndTheCallersProcessId() {
    assertTrue(server { pid, line -> "$pid:$line" }.start())
    assertEquals("${ProcessHandle.current().pid()}:hello", request("hello"))
  }

  @Test
  fun aLongRequestArrivesWhole() {
    assertTrue(server { _, line -> line.length.toString() }.start())
    assertEquals("300000", request("x".repeat(300_000)))
  }

  @Test
  fun onlyTheOwnerMayUseTheSocket() {
    server { _, line -> line }.start()
    assertEquals(PosixFilePermissions.fromString("rw-------"), Files.getPosixFilePermissions(path))
  }

  @Test
  fun aSecondServerLeavesALiveOneAlone() {
    assertTrue(server { _, _ -> "first" }.start())
    assertFalse(server { _, _ -> "second" }.start())
    assertEquals("first", request("hi"))
  }

  @Test
  fun aSocketFileLeftByACrashIsReplaced() {
    ServerSocketChannel.open(StandardProtocolFamily.UNIX).use { it.bind(UnixDomainSocketAddress.of(path)) }
    assertTrue(path.toFile().exists())
    assertTrue(server { _, _ -> "new" }.start())
    assertEquals("new", request("hi"))
  }

  @Test
  fun aCallerThatIsNotAdmittedIsClosedUnread() {
    val read = ArrayList<String>()
    UnixSocketServer<Int>(path, admits = { null }, handle = { _, line, _ -> line.also { read += it } }).also { servers += it }.start()
    assertEquals("", requestToAServerThatMayCloseFirst("hello"))
    assertTrue(read.isEmpty())
  }

  @Test
  fun aCallerThatSendsNothingIsClosedAfterTheReadTimeout() {
    UnixSocketServer(path, admits = { it }, readTimeoutSeconds = 1, handle = { _, line, _ -> line }).also { servers += it }.start()
    val started = System.nanoTime()
    SocketChannel.open(StandardProtocolFamily.UNIX).use { channel ->
      channel.connect(UnixDomainSocketAddress.of(path))
      assertEquals(-1, channel.read(ByteBuffer.allocate(16)))
    }
    assertTrue(System.nanoTime() - started < 5_000_000_000L)
  }

  @Test
  fun aHandlerLearnsThatItsCallerHasGone() {
    val handling = CountDownLatch(1)
    val gone = CountDownLatch(1)
    UnixSocketServer(path, admits = { it }, handle = { _, _, peerGone ->
      handling.countDown()
      // Polled, as a handler in the app does: the server hands it a question, not an event.
      while (!peerGone()) @Suppress("SleepCall") Thread.sleep(20)
      gone.countDown()
      ""
    }).also { servers += it }.start()
    SocketChannel.open(StandardProtocolFamily.UNIX).use { channel ->
      channel.connect(UnixDomainSocketAddress.of(path))
      channel.write(ByteBuffer.wrap("wait\n".toByteArray()))
      // macOS answers LOCAL_PEERPID only while the peer is connected, so hanging up before the server asks would refuse the call.
      assertTrue(handling.await(5, TimeUnit.SECONDS))
    }
    assertTrue(gone.await(5, TimeUnit.SECONDS))
  }

  @Test
  fun closeRemovesTheSocket() {
    val server = server { _, line -> line }.apply { start() }
    server.close()
    assertFalse(path.toFile().exists())
  }

  @Test
  fun aCallerSendingAByteNowAndThenIsClosedOnceTheRequestTakesLongerThanTheTimeout() {
    UnixSocketServer(path, admits = { it }, readTimeoutSeconds = 1, handle = { _, line, _ -> line }).also { servers += it }.start()
    val started = System.nanoTime()
    SocketChannel.open(StandardProtocolFamily.UNIX).use { channel ->
      channel.connect(UnixDomainSocketAddress.of(path))
      channel.configureBlocking(false)
      val closed = runCatching {
        repeat(20) {
          channel.write(ByteBuffer.wrap("x".toByteArray()))
          // Not a wait for something: the pause between bytes is the slow caller this test plays.
          @Suppress("SleepCall") Thread.sleep(250)
          if (channel.read(ByteBuffer.allocate(16)) < 0) return@runCatching true
        }
        false
      }.getOrDefault(true)
      assertTrue(closed)
    }
    assertTrue(System.nanoTime() - started < 4_000_000_000L)
  }

  @Test
  fun aPeerReadingOnManyConnectionsCannotTakeAnotherWhileOtherPeersAreServed() {
    val peer = java.util.concurrent.atomic.AtomicReference("worker")
    // Counted down once a connection is counted as reading, not in admits: between the two, the fifth connection could be counted as the fourth and served.
    val reading = CountDownLatch(4)
    UnixSocketServer(path, admits = { peer.get() }, readTimeoutSeconds = 5, beforeRead = { reading.countDown() }, handle = { who, line, _ -> "$who:$line" }).also { servers += it }.start()
    val idle = List(4) { SocketChannel.open(StandardProtocolFamily.UNIX).apply { connect(UnixDomainSocketAddress.of(path)) } }
    try {
      assertTrue(reading.await(5, TimeUnit.SECONDS))
      val started = System.nanoTime()
      assertEquals("", requestToAServerThatMayCloseFirst("hello"))
      assertTrue(System.nanoTime() - started < 3_000_000_000L)
      peer.set("caller")
      assertEquals("caller:hi", request("hi"))
    } finally {
      idle.forEach { it.close() }
    }
  }
}
