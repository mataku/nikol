package io.github.mataku.nikol.ui.core.mac

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.mataku.nikol.platform.ffi.function
import io.github.mataku.nikol.platform.ffi.linker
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

/**
 * Asks once for each [key], the thing asked about, such as the tab to close, rather than for each wording: a tab whose name changes while it
 * asks would otherwise stack a second alert. An answer that comes after the alert has left the composition is dropped, so that it cannot
 * answer a later question in its place.
 */
@Composable
fun Alert(key: Any, question: AlertQuestion, onConfirm: () -> Unit, onCancel: () -> Unit) {
  val alerts = LocalAlerts.current
  val asked by rememberUpdatedState(question)
  val confirm by rememberUpdatedState(onConfirm)
  val cancel by rememberUpdatedState(onCancel)
  DisposableEffect(key) {
    var live = true
    alerts.ask(asked) { if (live) if (it) confirm() else cancel() }
    onDispose { live = false }
  }
}

fun linkQuestion(url: String): AlertQuestion = AlertQuestion("Open this page in your browser?", "Nikol leaves the app to open $url", "Open")

/** Opens [url] in the browser, once the user agrees when [confirm]; only https links, since a file or app link would act on this Mac. */
fun openLink(url: String, alerts: Alerts = NativeAlerts, confirm: Boolean = true, browse: (URI) -> Unit = { Desktop.getDesktop().browse(it) }) {
  require(url.startsWith("https://")) { "Nikol opens only https links: $url" }
  val uri = runCatching { URI(url) }.getOrNull() ?: return
  val open = { Thread({ browse(uri) }, "nikol-open-link").start() }
  if (confirm) alerts.ask(linkQuestion(url)) { if (it) open() } else open()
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
      val cancel = sendPointer.invokeExact(alert, sel("addButtonWithTitle:"), string(local, question.cancel)) as MemorySegment
      val window = send.invokeExact(alert, sel("window")) as MemorySegment
      matchAppearance(window)
      // NSAlert gives the first button Return; an empty key equivalent takes it away, and "Cancel" keeps Escape. With full keyboard access
      // the first button would also take the focus and answer to Space, so the focus starts on Cancel.
      if (!question.returnConfirms) {
        sendPointer.invokeExact(confirm, sel("setKeyEquivalent:"), string(local, "")) as MemorySegment
        sendPointer.invokeExact(window, sel("setInitialFirstResponder:"), cancel) as MemorySegment
      }
      if (question.destructive) sendFlag.invokeExact(confirm, sel("setHasDestructiveAction:"), true) as Unit
      sendLong.invokeExact(alert, sel("runModal")) as Long == FIRST_BUTTON
    } finally {
      send.invokeExact(alert, sel("release")) as MemorySegment
    }
  }

  // The alert takes the appearance of the window it asks over, which WindowAppearance sets from nikol's theme.
  // Not the application's appearance: AWT leaves it light, and making it follow macOS would darken alerts over a light theme.
  private fun matchAppearance(alertWindow: MemorySegment) {
    val app = send.invokeExact(cls("NSApplication"), sel("sharedApplication")) as MemorySegment
    val key = send.invokeExact(app, sel("keyWindow")) as MemorySegment
    val source = if (key != MemorySegment.NULL) key else send.invokeExact(app, sel("mainWindow")) as MemorySegment
    if (source == MemorySegment.NULL) return
    val appearance = send.invokeExact(source, sel("effectiveAppearance")) as MemorySegment
    sendPointer.invokeExact(alertWindow, sel("setAppearance:"), appearance) as MemorySegment
  }

  // Autoreleased, and released by the main run loop's pool. A NUL would end the C string and hide the rest, so it is shown as ␀.
  private fun string(local: Arena, text: String): MemorySegment =
    sendPointer.invokeExact(cls("NSString"), sel("stringWithUTF8String:"), local.allocateFrom(text.replace('\u0000', '\u2400'))) as MemorySegment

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
