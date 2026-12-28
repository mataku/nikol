@file:OptIn(ExperimentalForeignApi::class)

package io.github.mataku.nikol.lens.server

import io.github.mataku.nikol.lens.protocol.Failure
import io.github.mataku.nikol.lens.protocol.Frame
import io.github.mataku.nikol.lens.protocol.FrameKind
import io.github.mataku.nikol.lens.protocol.Hello
import io.github.mataku.nikol.lens.protocol.LENS_SERVER_PROTOCOL_VERSION
import io.github.mataku.nikol.lens.protocol.MAX_LENSES
import io.github.mataku.nikol.lens.protocol.SERVER_LENS
import io.github.mataku.nikol.lens.protocol.encodeMessage
import kotlinx.cinterop.ExperimentalForeignApi
import platform.posix.SIGPIPE
import platform.posix.SIG_IGN
import platform.posix.dup
import platform.posix.dup2
import platform.posix.exit
import platform.posix.getppid
import platform.posix.signal

private const val PARENT_THREAD_STACK_BYTES = 512L * 1024

/**
 * Runs the lenses of the app that started it, speaking frames over stdin and stdout, and ends when the app goes.
 * It opens no file and runs in a sandbox that allows none: the app reads every file a lens names and checks the path.
 */
fun main(args: Array<String>) {
  // The app says who it is: by the time this runs, an app that already ended would have left launchd as the parent, which never ends.
  val parent = args.indexOf("--parent").takeIf { it >= 0 }?.let { args.getOrNull(it + 1)?.toIntOrNull() } ?: getppid()
  if (getppid() != parent) exit(0)
  // A write to an app that went away fails with EPIPE, which ends the server below, rather than killing it with a signal.
  signal(SIGPIPE, SIG_IGN)
  // Frames go to a copy of stdout and stdout itself to stderr, so that whatever the runtime or quickjs-kt prints cannot break a frame.
  val output = FrameOutput(dup(1))
  dup2(2, 1)
  val app = AppProcess(parent)
  // Going on outside the sandbox would leave a server taken over by a lens's data with the user's rights while the app counts on the sandbox.
  enterSandbox()?.let { why ->
    output.write(FrameKind.HELLO, SERVER_LENS, encodeMessage(Hello(LENS_SERVER_PROTOCOL_VERSION, sandboxFailure = why)))
    exit(4)
  }
  // The end of stdin ends the server when the app goes; this also ends it if another process came to hold the app's end of the pipe, which would keep that end of file from coming.
  if (!startThread(PARENT_THREAD_STACK_BYTES) { app.awaitEnd() }) exit(3)
  val router = LensRouter {
    LensWorker(output).also { worker -> if (!startThread(WORKER_STACK_BYTES) { worker.run() }) exit(3) }
  }
  try {
    output.write(FrameKind.HELLO, SERVER_LENS, encodeMessage(Hello(LENS_SERVER_PROTOCOL_VERSION)))
    val input = FrameInput(0)
    while (true) route(input.read(), router, output)
  } catch (e: PipeEnded) {
    exit(0)
  }
}

private fun route(frame: Frame, router: LensRouter<LensWorker>, output: FrameOutput) {
  when (frame.kind) {
    FrameKind.OPEN -> router.open(frame.lens)?.queue?.put(frame)
      ?: output.write(FrameKind.FAIL, frame.lens, encodeMessage(Failure("Nikol runs at most $MAX_LENSES lenses at once", stopped = true)))
    FrameKind.CLOSE -> router.close(frame.lens)?.queue?.put(frame)
    else -> router.workerOf(frame.lens)?.queue?.put(frame)
  }
}
