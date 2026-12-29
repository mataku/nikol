package io.github.mataku.nikol.app.webview

import io.github.mataku.nikol.platform.ffi.function
import io.github.mataku.nikol.platform.ffi.linker
import io.github.mataku.nikol.platform.file.nativeFile
import io.github.mataku.nikol.lens.runtime.ColorScheme
import java.awt.Window
import java.awt.event.KeyEvent
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.lang.foreign.ValueLayout.JAVA_DOUBLE
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_LONG
import java.lang.invoke.MethodHandles
import java.lang.invoke.MethodType
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/** A still picture of a page: premultiplied RGBA rows at the screen's backing scale. */
class WebViewSnapshot(val width: Int, val height: Int, val pixels: ByteArray)

/** One web page laid over a window; every call returns at once and takes effect on the system's UI thread. */
interface WebViewHandle : AutoCloseable {
  fun load(url: String)

  fun reload()

  /** Places the page in points from the top left of the window's content. */
  fun place(x: Double, y: Double, width: Double, height: Double)

  fun setHidden(hidden: Boolean)

  /** Sets what the page's `prefers-color-scheme` answers; null follows the window. */
  fun setColorScheme(scheme: ColorScheme?)

  /** Calls [done] on a thread of the system's, with null when the page could not be taken. */
  fun snapshot(done: (WebViewSnapshot?) -> Unit)
}

interface WebViewPlatform {
  /** A new hidden web view over [window], or null where nikol cannot show web pages. */
  fun create(window: Window): WebViewHandle?

  fun clearData()

  /** When a page last handed a command key to nikol, in milliseconds since 1970; 0 when none has. */
  fun lastHandedKey(): Long

  companion object {
    val current: WebViewPlatform by lazy {
      if (System.getProperty("os.name").orEmpty().startsWith("Mac")) runCatching { MacWebViews() }.getOrElse { NONE } else NONE
    }

    @Volatile internal var anyCreated = false

    val NONE = object : WebViewPlatform {
      override fun create(window: Window): WebViewHandle? = null

      override fun clearData() = Unit

      override fun lastHandedKey(): Long = 0
    }

    /** Whether [event] is a command key a page handed over, without loading the web view library before a page is shown. */
    fun handedByPage(event: KeyEvent): Boolean = anyCreated && event.isMetaDown && handedByPage(event.`when`, current.lastHandedKey())
  }
}

private class MacWebViews : WebViewPlatform {
  private val arena = Arena.global()
  private val library = SymbolLookup.libraryLookup(nativeFile("libnikol-webview.dylib").toPath(), arena)
  private val create = library.function("nikol_webview_create", ADDRESS, ADDRESS, JAVA_INT)
  private val load = library.function("nikol_webview_load", null, ADDRESS, ADDRESS)
  private val reload = library.function("nikol_webview_reload", null, ADDRESS)
  private val setFrame = library.function("nikol_webview_set_frame", null, ADDRESS, JAVA_DOUBLE, JAVA_DOUBLE, JAVA_DOUBLE, JAVA_DOUBLE)
  private val setHidden = library.function("nikol_webview_set_hidden", null, ADDRESS, JAVA_INT)
  private val setColorScheme = library.function("nikol_webview_set_color_scheme", null, ADDRESS, JAVA_INT)
  private val snapshot = library.function("nikol_webview_snapshot", null, ADDRESS, JAVA_LONG, ADDRESS)
  private val clearData = library.function("nikol_webview_clear_data", null)
  private val close = library.function("nikol_webview_close", null, ADDRESS)
  private val lastForwardedKey = library.function("nikol_webview_last_forwarded_key", JAVA_LONG)

  // Off unless asked for, since Web Inspector can read and change a page a lens shows, including what the user typed into it.
  private val inspectable = System.getProperty("nikol.webview.inspectable") == "true"

  private val pending = ConcurrentHashMap<Long, (WebViewSnapshot?) -> Unit>()
  private val tokens = AtomicLong()
  private val snapshotDone = linker.upcallStub(
    MethodHandles.lookup().bind(this, "snapshotDone", MethodType.methodType(Void.TYPE, Long::class.java, MemorySegment::class.java, Int::class.java, Int::class.java)),
    FunctionDescriptor.ofVoid(JAVA_LONG, ADDRESS, JAVA_INT, JAVA_INT),
    arena,
  )

  @Suppress("unused")
  private fun snapshotDone(token: Long, pixels: MemorySegment, width: Int, height: Int) {
    val done = pending.remove(token) ?: return
    // An exception that leaves an upcall ends the whole process.
    val snapshot = try {
      if (pixels == MemorySegment.NULL || width <= 0 || height <= 0) null else WebViewSnapshot(width, height, pixels.reinterpret(width.toLong() * height * 4).toArray(JAVA_BYTE))
    } catch (_: Throwable) {
      null
    }
    val _ = runCatching { done(snapshot) }
  }

  override fun create(window: Window): WebViewHandle? {
    val host = awtViewOf(window) ?: return null
    val handle = create.invokeExact(MemorySegment.ofAddress(host), if (inspectable) 1 else 0) as MemorySegment
    WebViewPlatform.anyCreated = true
    return Handle(handle)
  }

  override fun clearData() {
    clearData.invokeExact() as Unit
  }

  override fun lastHandedKey(): Long = lastForwardedKey.invokeExact() as Long

  // Not locked: Compose calls every method of a handle on the AWT event thread, so close cannot run between the check of closed and a native call.
  private inner class Handle(private val handle: MemorySegment) : WebViewHandle {
    @Volatile private var closed = false
    private val ownTokens = ConcurrentHashMap.newKeySet<Long>()

    override fun load(url: String) {
      if (closed || !isWebUrl(url)) return
      Arena.ofConfined().use { scratch -> load.invokeExact(handle, scratch.allocateFrom(url.trim())) as Unit }
    }

    override fun reload() {
      if (!closed) reload.invokeExact(handle) as Unit
    }

    override fun place(x: Double, y: Double, width: Double, height: Double) {
      if (!closed) setFrame.invokeExact(handle, x, y, width, height) as Unit
    }

    override fun setHidden(hidden: Boolean) {
      if (!closed) setHidden.invokeExact(handle, if (hidden) 1 else 0) as Unit
    }

    override fun setColorScheme(scheme: ColorScheme?) {
      val code = when (scheme) {
        null -> 0
        ColorScheme.LIGHT -> 1
        ColorScheme.DARK -> 2
      }
      if (!closed) setColorScheme.invokeExact(handle, code) as Unit
    }

    override fun snapshot(done: (WebViewSnapshot?) -> Unit) {
      if (closed) return done(null)
      val token = tokens.incrementAndGet()
      ownTokens += token
      pending[token] = { taken ->
        ownTokens -= token
        done(taken)
      }
      snapshot.invokeExact(handle, token, snapshotDone) as Unit
    }

    override fun close() {
      if (closed) return
      closed = true
      ownTokens.toList().forEach { token -> pending.remove(token)?.let { val _ = runCatching { it(null) } } }
      close.invokeExact(handle) as Unit
    }
  }
}

// Reflection rather than the types themselves: they sit in packages of java.desktop that only --add-exports opens, which the compiler does not see.
private fun awtViewOf(window: Window): Long? = runCatching {
  val accessor = Class.forName("sun.awt.AWTAccessor").getMethod("getComponentAccessor").invoke(null)
  val peer = Class.forName("sun.awt.AWTAccessor\$ComponentAccessor").getMethod("getPeer", java.awt.Component::class.java).invoke(accessor, window)
  val platformWindow = Class.forName("sun.lwawt.LWWindowPeer").getMethod("getPlatformWindow").invoke(peer)
  val contentView = Class.forName("sun.lwawt.macosx.CPlatformWindow").getMethod("getContentView").invoke(platformWindow)
  Class.forName("sun.lwawt.macosx.CPlatformView").getMethod("getAWTView").invoke(contentView) as Long
}.getOrNull()?.takeIf { it != 0L }
