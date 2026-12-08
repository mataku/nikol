package io.github.mataku.nikol.app.ui.mac

import io.github.mataku.nikol.platform.ffi.function
import io.github.mataku.nikol.platform.ffi.linker
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_BOOLEAN
import java.lang.foreign.ValueLayout.JAVA_LONG
import java.lang.invoke.MethodHandles
import java.lang.invoke.MethodType
import java.util.concurrent.atomic.AtomicReference

/**
 * The other way to quit, as an item of the app menu that shows in place of Quit while Option is held, as Finder and Safari do theirs.
 * Both items ask the app to terminate, so the quit handler tells them apart by [optionHeld].
 */
object QuitMenu {
  private val arena = Arena.global()
  private val objc = SymbolLookup.libraryLookup("/usr/lib/libobjc.A.dylib", arena)

  @Suppress("unused")
  private val appKit = SymbolLookup.libraryLookup("/System/Library/Frameworks/AppKit.framework/AppKit", arena)

  private val getClass = objc.function("objc_getClass", ADDRESS, ADDRESS)
  private val selector = objc.function("sel_registerName", ADDRESS, ADDRESS)
  private val msgSend = objc.find("objc_msgSend").orElseThrow()
  private val send = linker.downcallHandle(msgSend, FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS))
  private val sendPointer = linker.downcallHandle(msgSend, FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS, ADDRESS))
  private val sendThree = linker.downcallHandle(msgSend, FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS))
  private val sendFlag = linker.downcallHandle(msgSend, FunctionDescriptor.ofVoid(ADDRESS, ADDRESS, JAVA_BOOLEAN))
  private val sendLongArg = linker.downcallHandle(msgSend, FunctionDescriptor.ofVoid(ADDRESS, ADDRESS, JAVA_LONG))
  private val sendIndex = linker.downcallHandle(msgSend, FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS, JAVA_LONG))
  private val sendInsert = linker.downcallHandle(msgSend, FunctionDescriptor.ofVoid(ADDRESS, ADDRESS, ADDRESS, JAVA_LONG))
  private val sendLong = linker.downcallHandle(msgSend, FunctionDescriptor.of(JAVA_LONG, ADDRESS, ADDRESS))

  private val dispatchAsync = linker.defaultLookup().function("dispatch_async_f", null, ADDRESS, ADDRESS, ADDRESS)
  private val mainQueue = linker.defaultLookup().find("_dispatch_main_q").orElseThrow()
  private val wanted = AtomicReference<String?>()
  private val applyStub = linker.upcallStub(
    MethodHandles.lookup().findStatic(QuitMenu::class.java, "apply", MethodType.methodType(Void.TYPE, MemorySegment::class.java)),
    FunctionDescriptor.ofVoid(ADDRESS),
    arena,
  )

  private const val MAX_TRIES = 20
  private const val RETRY_MILLIS = 500L
  private val tries = java.util.concurrent.atomic.AtomicInteger()

  private const val COMMAND = 1L shl 20
  private const val OPTION = 1L shl 19

  // Touched only on the main thread.
  private var item: MemorySegment = MemorySegment.NULL

  /** Shows [title] as the item under Quit while Option is held, or no item with null. */
  fun show(title: String?) {
    wanted.set(title ?: "")
    tries.set(0)
    dispatch()
  }

  private fun dispatch() {
    dispatchAsync.invokeExact(mainQueue, MemorySegment.NULL, applyStub) as Unit
  }

  /** Whether Option is held now; NSEvent answers this on any thread. */
  fun optionHeld(): Boolean = try {
    sendLong.invokeExact(cls("NSEvent"), sel("modifierFlags")) as Long and OPTION != 0L
  } catch (e: Throwable) {
    System.err.println("nikol: cannot read the modifier keys: $e")
    false
  }

  // An exception thrown out of an upcall ends the JVM, so nothing may leave here.
  @JvmStatic
  private fun apply(@Suppress("UNUSED_PARAMETER") context: MemorySegment) {
    try {
      val title = wanted.get() ?: return
      val placed = Arena.ofConfined().use { local -> place(local, title) }
      // AWT may build the app menu after the first window shows, so a menu that is not there yet is looked for again a little later.
      if (!placed && tries.incrementAndGet() < MAX_TRIES) Thread({ @Suppress("SleepCall") Thread.sleep(RETRY_MILLIS); dispatch() }, "nikol-quit-menu").apply { isDaemon = true }.start()
    } catch (e: Throwable) {
      System.err.println("nikol: cannot change the Quit menu: $e")
    }
  }

  private fun place(local: Arena, title: String): Boolean {
    if (item == MemorySegment.NULL) {
      val app = send.invokeExact(cls("NSApplication"), sel("sharedApplication")) as MemorySegment
      val main = send.invokeExact(app, sel("mainMenu")) as MemorySegment
      if (main == MemorySegment.NULL) return false
      val appMenu = send.invokeExact(sendIndex.invokeExact(main, sel("itemAtIndex:"), 0L) as MemorySegment, sel("submenu")) as MemorySegment
      if (appMenu == MemorySegment.NULL) return false
      val terminate = sel("terminate:")
      val count = sendLong.invokeExact(appMenu, sel("numberOfItems")) as Long
      val quit = (0 until count).firstOrNull { index ->
        val candidate = sendIndex.invokeExact(appMenu, sel("itemAtIndex:"), index) as MemorySegment
        (send.invokeExact(candidate, sel("action")) as MemorySegment) == terminate
      } ?: return false
      val created = send.invokeExact(cls("NSMenuItem"), sel("alloc")) as MemorySegment
      item = sendThree.invokeExact(created, sel("initWithTitle:action:keyEquivalent:"), string(local, title), terminate, string(local, "q")) as MemorySegment
      sendLongArg.invokeExact(item, sel("setKeyEquivalentModifierMask:"), COMMAND or OPTION) as Unit
      sendFlag.invokeExact(item, sel("setAlternate:"), true) as Unit
      sendInsert.invokeExact(appMenu, sel("insertItem:atIndex:"), item, quit + 1) as Unit
    }
    sendPointer.invokeExact(item, sel("setTitle:"), string(local, title.ifEmpty { " " })) as MemorySegment
    sendFlag.invokeExact(item, sel("setHidden:"), title.isEmpty()) as Unit
    return true
  }

  private fun string(local: Arena, text: String): MemorySegment =
    sendPointer.invokeExact(cls("NSString"), sel("stringWithUTF8String:"), local.allocateFrom(text)) as MemorySegment

  private fun cls(name: String): MemorySegment = Arena.ofConfined().use { getClass.invokeExact(it.allocateFrom(name)) as MemorySegment }

  private fun sel(name: String): MemorySegment = Arena.ofConfined().use { selector.invokeExact(it.allocateFrom(name)) as MemorySegment }
}
