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
import io.github.mataku.nikol.lens.server.sandbox.nikol_enter_sandbox
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKString
import platform.darwin.EVFILT_PROC
import platform.darwin.EV_ADD
import platform.darwin.NOTE_EXIT
import platform.darwin.kevent
import platform.darwin.kqueue
import platform.posix.EINTR
import platform.posix.errno
import platform.posix.SIGPIPE
import platform.posix.SIG_IGN
import platform.posix.dup
import platform.posix.dup2
import platform.posix.exit
import platform.posix.getppid
import platform.posix.signal

private const val PARENT_THREAD_STACK_BYTES = 512L * 1024
private const val SANDBOX_REASON_BYTES = 512

// Nothing is allowed: the server uses only the pipes it was started with, which a sandbox does not take away, and asks the app for every file.
private const val SANDBOX_PROFILE = "(version 1) (deny default)"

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
  // Going on outside the sandbox would leave a server taken over by a lens's data with the user's rights while the app counts on the sandbox.
  enterSandbox()?.let { why ->
    output.write(FrameKind.HELLO, SERVER_LENS, encodeMessage(Hello(LENS_SERVER_PROTOCOL_VERSION, sandboxFailure = why)))
    exit(4)
  }
  // The end of stdin ends the server when the app goes; this also ends it if another process came to hold the app's end of the pipe, which would keep that end of file from coming.
  if (!startThread(PARENT_THREAD_STACK_BYTES) { endWithParent(parent) }) exit(3)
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

private fun enterSandbox(): String? = memScoped {
  val why = allocArray<ByteVar>(SANDBOX_REASON_BYTES)
  if (nikol_enter_sandbox(SANDBOX_PROFILE, why, SANDBOX_REASON_BYTES.convert()) == 0) null else why.toKString()
}

// Told by kqueue the moment the parent ends, rather than asking for the parent on a timer, which would wake for nothing and notice late.
private fun endWithParent(parent: Int) {
  val queue = kqueue()
  if (queue < 0) return
  memScoped {
    val change = alloc<kevent>()
    change.ident = parent.convert()
    change.filter = EVFILT_PROC.convert()
    change.flags = EV_ADD.convert()
    change.fflags = NOTE_EXIT.convert()
    // Fails when the parent is already gone, and a parent that ended before the watch began is no longer the parent.
    if (kevent(queue, change.ptr, 1, null, 0, null) < 0 || getppid() != parent) exit(0)
    val happened = alloc<kevent>()
    while (true) {
      val count = kevent(queue, null, 0, happened.ptr, 1, null)
      if (count > 0 || (count < 0 && errno != EINTR)) exit(0)
    }
  }
}
