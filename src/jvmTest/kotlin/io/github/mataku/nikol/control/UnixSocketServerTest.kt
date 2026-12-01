package io.github.mataku.nikol.control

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
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UnixSocketServerTest {
  // Short, since a socket path may have at most 103 bytes and the temporary folder of macOS is long.
  private val folder = Files.createTempDirectory(Path.of("/tmp"), "nikol")
  private val path = folder.resolve("s.sock")
  private val servers = ArrayList<UnixSocketServer>()

  @AfterTest
  fun cleanUp() {
    servers.forEach(UnixSocketServer::close)
    folder.toFile().deleteRecursively()
  }

  private fun server(handle: (Int, String) -> String) = UnixSocketServer(path, handle = { pid, line, _ -> handle(pid, line) }).also { servers += it }

  private fun request(line: String): String = SocketChannel.open(StandardProtocolFamily.UNIX).use { channel ->
    channel.connect(UnixDomainSocketAddress.of(path))
    channel.write(ByteBuffer.wrap("$line\n".toByteArray()))
    val buffer = ByteBuffer.allocate(1 shl 20)
    while (channel.read(buffer) >= 0) Unit
    String(buffer.array(), 0, buffer.position()).trimEnd('\n')
  }

  // The server may close before the line is written or read, which fails with a broken pipe or a reset; either way the line went unread.
  private fun requestToAServerThatMayCloseFirst(line: String): String = SocketChannel.open(StandardProtocolFamily.UNIX).use { channel ->
    channel.connect(UnixDomainSocketAddress.of(path))
    runCatching { channel.write(ByteBuffer.wrap("$line\n".toByteArray())) }
    val buffer = ByteBuffer.allocate(1 shl 20)
    runCatching { while (channel.read(buffer) >= 0) Unit }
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
    UnixSocketServer(path, admits = { false }, handle = { _, line, _ -> line.also { read += it } }).also { servers += it }.start()
    assertEquals("", requestToAServerThatMayCloseFirst("hello"))
    assertTrue(read.isEmpty())
  }

  @Test
  fun aCallerThatSendsNothingIsClosedAfterTheReadTimeout() {
    UnixSocketServer(path, readTimeoutSeconds = 1, handle = { _, line, _ -> line }).also { servers += it }.start()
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
    UnixSocketServer(path, handle = { _, _, peerGone ->
      handling.countDown()
      while (!peerGone()) Thread.sleep(20)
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
}
