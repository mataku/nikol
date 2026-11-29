package io.github.mataku.nikol.ui.mac

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.mataku.nikol.ffi.function
import io.github.mataku.nikol.ffi.linker
import java.awt.Desktop
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_BOOLEAN
import java.lang.foreign.ValueLayout.JAVA_LONG
import java.lang.invoke.MethodHandles
import java.lang.invoke.MethodType
import java.net.URI
import java.util.concurrent.ConcurrentLinkedQueue
import javax.swing.SwingUtilities

/**
 * A question for the user with two answers. [returnConfirms] is false for a question asked right after a key, such as closing a tab with
 * Cmd+W or pasting with Cmd+V, so that a quick Return cannot answer it unread; Escape always cancels.
 */
data class AlertQuestion(
  val title: String,
  val text: String,
  val confirm: String,
  val cancel: String = "Cancel",
  val returnConfirms: Boolean = true,
  val destructive: Boolean = false,
)

/** Asks [question] without blocking the caller and gives the answer, true for [AlertQuestion.confirm], on AWT's event thread. */
fun interface Alerts {
  fun ask(question: AlertQuestion, onAnswer: (Boolean) -> Unit)
}

val LocalAlerts = staticCompositionLocalOf<Alerts> { NativeAlerts }

/** Asks [question] once while it is in the composition; a different question asks again. */
@Composable
fun Alert(question: AlertQuestion, onConfirm: () -> Unit, onCancel: () -> Unit) {
  val alerts = LocalAlerts.current
  val confirm by rememberUpdatedState(onConfirm)
  val cancel by rememberUpdatedState(onCancel)
  LaunchedEffect(question) { alerts.ask(question) { if (it) confirm() else cancel() } }
}

fun linkQuestion(url: String): AlertQuestion = AlertQuestion("Open this page in your browser?", "nikol leaves the app to open $url", "Open")

/** Opens [url] in the browser once the user agrees; only https links, since a file or app link would act on this Mac. */
fun openLink(url: String, alerts: Alerts = NativeAlerts) {
  require(url.startsWith("https://")) { "nikol opens only https links: $url" }
  alerts.ask(linkQuestion(url)) { open ->
    if (open) Thread({ Desktop.getDesktop().browse(URI(url)) }, "nikol-open-link").start()
  }
}

/**
 * The system's own alert (NSAlert), so that a question from nikol looks and behaves as every other app's on the Mac. It runs on the main
 * queue without blocking the caller: AppKit's thread may itself wait on AWT's, so waiting for the answer could lock both.
 */
object NativeAlerts : Alerts {
  private val arena = Arena.global()
  private val objc = SymbolLookup.libraryLookup("/usr/lib/libobjc.A.dylib", arena)

  @Suppress("unused")
  private val appKit = SymbolLookup.libraryLookup("/System/Library/Frameworks/AppKit.framework/AppKit", arena)

  private val getClass = objc.function("objc_getClass", ADDRESS, ADDRESS)
  private val selector = objc.function("sel_registerName", ADDRESS, ADDRESS)
  private val msgSend = objc.find("objc_msgSend").orElseThrow()
  private val send = linker.downcallHandle(msgSend, FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS))
  private val sendPointer = linker.downcallHandle(msgSend, FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS, ADDRESS))
  private val sendFlag = linker.downcallHandle(msgSend, FunctionDescriptor.ofVoid(ADDRESS, ADDRESS, JAVA_BOOLEAN))
  private val sendLong = linker.downcallHandle(msgSend, FunctionDescriptor.of(JAVA_LONG, ADDRESS, ADDRESS))

  private val dispatchAsync = linker.defaultLookup().function("dispatch_async_f", null, ADDRESS, ADDRESS, ADDRESS)
  private val mainQueue = linker.defaultLookup().find("_dispatch_main_q").orElseThrow()
  private val pending = ConcurrentLinkedQueue<() -> Unit>()
  private val drainStub = linker.upcallStub(
    MethodHandles.lookup().findStatic(NativeAlerts::class.java, "drain", MethodType.methodType(Void.TYPE, MemorySegment::class.java)),
    FunctionDescriptor.ofVoid(ADDRESS),
    arena,
  )

  private const val FIRST_BUTTON = 1000L

  override fun ask(question: AlertQuestion, onAnswer: (Boolean) -> Unit) {
    // A failed alert answers Cancel: without an answer, a question such as a pending close would block the next one forever.
    pending += {
      val answer = try {
        run(question)
      } catch (e: Throwable) {
        System.err.println("nikol: an alert failed: $e")
        false
      }
      SwingUtilities.invokeLater { onAnswer(answer) }
    }
    dispatchAsync.invokeExact(mainQueue, MemorySegment.NULL, drainStub) as Unit
  }

  private fun run(question: AlertQuestion): Boolean = Arena.ofConfined().use { local ->
    val alert = send.invokeExact(send.invokeExact(cls("NSAlert"), sel("alloc")) as MemorySegment, sel("init")) as MemorySegment
    try {
      sendPointer.invokeExact(alert, sel("setMessageText:"), string(local, question.title)) as MemorySegment
      sendPointer.invokeExact(alert, sel("setInformativeText:"), string(local, question.text)) as MemorySegment
      val confirm = sendPointer.invokeExact(alert, sel("addButtonWithTitle:"), string(local, question.confirm)) as MemorySegment
      sendPointer.invokeExact(alert, sel("addButtonWithTitle:"), string(local, question.cancel)) as MemorySegment
      // NSAlert gives the first button Return; an empty key equivalent takes it away, and "Cancel" keeps Escape.
      if (!question.returnConfirms) sendPointer.invokeExact(confirm, sel("setKeyEquivalent:"), string(local, "")) as MemorySegment
      if (question.destructive) sendFlag.invokeExact(confirm, sel("setHasDestructiveAction:"), true) as Unit
      sendLong.invokeExact(alert, sel("runModal")) as Long == FIRST_BUTTON
    } finally {
      send.invokeExact(alert, sel("release")) as MemorySegment
    }
  }

  // Autoreleased, and released by the main queue's pool once the block returns.
  private fun string(local: Arena, text: String): MemorySegment =
    sendPointer.invokeExact(cls("NSString"), sel("stringWithUTF8String:"), local.allocateFrom(text)) as MemorySegment

  // An exception thrown out of an upcall ends the JVM, so nothing may leave here.
  @JvmStatic
  private fun drain(@Suppress("UNUSED_PARAMETER") context: MemorySegment) {
    while (true) {
      val next = pending.poll() ?: return
      try {
        next()
      } catch (e: Throwable) {
        System.err.println("nikol: an alert failed: $e")
      }
    }
  }

  private fun cls(name: String): MemorySegment = Arena.ofConfined().use { getClass.invokeExact(it.allocateFrom(name)) as MemorySegment }

  private fun sel(name: String): MemorySegment = Arena.ofConfined().use { selector.invokeExact(it.allocateFrom(name)) as MemorySegment }
}
