package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.protocol.FRAME_HEADER_BYTES
import io.github.mataku.nikol.lens.protocol.FrameKind
import io.github.mataku.nikol.lens.protocol.Hello
import io.github.mataku.nikol.lens.protocol.HostCall
import io.github.mataku.nikol.lens.protocol.LENS_SERVER_PROTOCOL_VERSION
import io.github.mataku.nikol.lens.protocol.SERVER_LENS
import io.github.mataku.nikol.lens.protocol.decodeFrameHeader
import io.github.mataku.nikol.lens.protocol.encodeFrame
import io.github.mataku.nikol.lens.protocol.encodeMessage
import java.io.DataInputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream

/** A lens server played by the test, as one taken over would play it: it sends whatever frames the test writes. */
class FakeServer : Process() {
  private val toApp = PipedOutputStream()
  private val appReads = PipedInputStream(toApp, PIPE_BYTES)
  private val appWrites = PipedOutputStream()
  private val fromApp = DataInputStream(PipedInputStream(appWrites, PIPE_BYTES))

  @Volatile private var alive = true

  init {
    send(FrameKind.HELLO, SERVER_LENS, encodeMessage(Hello(LENS_SERVER_PROTOCOL_VERSION)))
  }

  /** Waits for the app to open a lens here and gives its number. */
  fun awaitLens(): Int {
    while (true) {
      val header = ByteArray(FRAME_HEADER_BYTES).also(fromApp::readFully)
      val head = decodeFrameHeader(header, readByApp = false)
      fromApp.readFully(ByteArray(head.length))
      if (head.kind == FrameKind.OPEN) return head.lens
    }
  }

  fun post(lens: Int, name: String, vararg args: String) = send(FrameKind.POST, lens, encodeMessage(HostCall(name, args.toList())))

  fun reply(lens: Int) = send(FrameKind.OK, lens, "{}".encodeToByteArray())

  private fun send(kind: FrameKind, lens: Int, body: ByteArray) {
    toApp.write(encodeFrame(kind, lens, body))
    toApp.flush()
  }

  override fun getOutputStream(): OutputStream = appWrites

  override fun getInputStream(): InputStream = appReads

  override fun getErrorStream(): InputStream = InputStream.nullInputStream()

  override fun waitFor(): Int = 0

  override fun exitValue(): Int = 0

  override fun isAlive(): Boolean = alive

  override fun destroy() {
    alive = false
    toApp.close()
  }

  private companion object {
    const val PIPE_BYTES = 1 shl 20
  }
}
