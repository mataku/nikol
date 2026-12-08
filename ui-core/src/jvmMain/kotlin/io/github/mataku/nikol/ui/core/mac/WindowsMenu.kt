package io.github.mataku.nikol.ui.core.mac

import io.github.mataku.nikol.platform.ffi.function
import io.github.mataku.nikol.platform.ffi.linker
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.invoke.MethodHandles
import java.lang.invoke.MethodType

/**
 * Hands the menu titled [TITLE] to AppKit as the app's Window menu, so that macOS adds its own items to it, such as the list of windows and the tiling ones.
 * AWT builds a native menu bar for each window that has one, so this runs again whenever a window with the menu comes to the front.
 */
object WindowsMenu {
  const val TITLE = "Window"

  private val arena = Arena.global()
  private val objc = SymbolLookup.libraryLookup("/usr/lib/libobjc.A.dylib", arena)

  @Suppress("unused")
  private val appKit = SymbolLookup.libraryLookup("/System/Library/Frameworks/AppKit.framework/AppKit", arena)

  private val getClass = objc.function("objc_getClass", ADDRESS, ADDRESS)
  private val selector = objc.function("sel_registerName", ADDRESS, ADDRESS)
  private val msgSend = objc.find("objc_msgSend").orElseThrow()
  private val send = linker.downcallHandle(msgSend, FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS))
  private val sendPointer = linker.downcallHandle(msgSend, FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS, ADDRESS))
  private val sendVoidPointer = linker.downcallHandle(msgSend, FunctionDescriptor.ofVoid(ADDRESS, ADDRESS, ADDRESS))

  private val dispatchAsync = linker.defaultLookup().function("dispatch_async_f", null, ADDRESS, ADDRESS, ADDRESS)
  private val mainQueue = linker.defaultLookup().find("_dispatch_main_q").orElseThrow()
  private val registerStub = linker.upcallStub(
    MethodHandles.lookup().findStatic(WindowsMenu::class.java, "register", MethodType.methodType(Void.TYPE, MemorySegment::class.java)),
    FunctionDescriptor.ofVoid(ADDRESS),
    arena,
  )
  private val arrangeStub = linker.upcallStub(
    MethodHandles.lookup().findStatic(WindowsMenu::class.java, "arrange", MethodType.methodType(Void.TYPE, MemorySegment::class.java)),
    FunctionDescriptor.ofVoid(ADDRESS),
    arena,
  )

  private const val MAX_TRIES = 20
  private const val RETRY_MILLIS = 250L

  // AWT builds the native menu bar after the window comes to the front, so a menu that is not there yet is looked for again a little later.
  private val retry = BoundedRetry(
    MAX_TRIES,
    later = { attempt -> Thread({ @Suppress("SleepCall") Thread.sleep(RETRY_MILLIS); attempt() }, "nikol-windows-menu").apply { isDaemon = true }.start() },
    attempt = { dispatchAsync.invokeExact(mainQueue, MemorySegment.NULL, registerStub) as Unit },
  )

  fun install() = retry.start()

  /** Brings every window of the app to the front, as the system's Bring All to Front does. */
  fun bringAllToFront() {
    dispatchAsync.invokeExact(mainQueue, MemorySegment.NULL, arrangeStub) as Unit
  }

  // An exception thrown out of an upcall ends the JVM, so nothing may leave here.
  @JvmStatic
  private fun register(@Suppress("UNUSED_PARAMETER") context: MemorySegment) {
    try {
      retry.finished(Arena.ofConfined().use(::place))
    } catch (e: Throwable) {
      System.err.println("nikol: cannot set the Window menu: $e")
      retry.finished(true)
    }
  }

  @JvmStatic
  private fun arrange(@Suppress("UNUSED_PARAMETER") context: MemorySegment) {
    try {
      sendVoidPointer.invokeExact(app(), sel("arrangeInFront:"), MemorySegment.NULL) as Unit
    } catch (e: Throwable) {
      System.err.println("nikol: cannot bring the windows to the front: $e")
    }
  }

  private fun place(local: Arena): Boolean {
    val app = app()
    val main = send.invokeExact(app, sel("mainMenu")) as MemorySegment
    if (main == MemorySegment.NULL) return false
    val item = sendPointer.invokeExact(main, sel("itemWithTitle:"), string(local, TITLE)) as MemorySegment
    if (item == MemorySegment.NULL) return false
    val menu = send.invokeExact(item, sel("submenu")) as MemorySegment
    if (menu == MemorySegment.NULL) return false
    sendVoidPointer.invokeExact(app, sel("setWindowsMenu:"), menu) as Unit
    return true
  }

  private fun app(): MemorySegment = send.invokeExact(cls("NSApplication"), sel("sharedApplication")) as MemorySegment

  private fun string(local: Arena, text: String): MemorySegment =
    sendPointer.invokeExact(cls("NSString"), sel("stringWithUTF8String:"), local.allocateFrom(text)) as MemorySegment

  private fun cls(name: String): MemorySegment = Arena.ofConfined().use { getClass.invokeExact(it.allocateFrom(name)) as MemorySegment }

  private fun sel(name: String): MemorySegment = Arena.ofConfined().use { selector.invokeExact(it.allocateFrom(name)) as MemorySegment }
}
