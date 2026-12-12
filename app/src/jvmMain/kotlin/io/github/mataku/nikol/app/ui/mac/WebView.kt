package io.github.mataku.nikol.app.ui.mac

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.lens.runtime.ColorScheme
import io.github.mataku.nikol.ui.core.mac.LocalMacColors
import io.github.mataku.nikol.app.webview.WebViewHandle
import io.github.mataku.nikol.app.webview.WebViewOverlay
import io.github.mataku.nikol.app.webview.WebViewPlatform
import io.github.mataku.nikol.app.webview.WebViewSnapshot
import io.github.mataku.nikol.app.webview.urlToLoad
import io.github.mataku.nikol.app.webview.webViewHidden
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import java.awt.Window
import javax.swing.JFrame
import javax.swing.SwingUtilities
import kotlin.coroutines.resume

private sealed interface WebViewSlot {
  data object Pending : WebViewSlot

  data object Unsupported : WebViewSlot

  class Shown(val handle: WebViewHandle) : WebViewSlot
}

/**
 * A web page at [url], laid over the window as a native view that takes the place this composable is given.
 * [covered] says one of nikol's popups is open, which the native view would hide; [overlay] chooses how the page gives way.
 * [colorScheme] is what the page's `prefers-color-scheme` answers; null follows the window.
 */
@Composable
fun MacWebView(window: Window, url: String, colorScheme: ColorScheme?, covered: Boolean, overlay: WebViewOverlay, modifier: Modifier = Modifier) {
  var slot by remember(window) { mutableStateOf<WebViewSlot>(WebViewSlot.Pending) }
  // Made in an effect rather than in remember: a composition that is dropped before it applies runs no onDispose, and would leave the page and its WebKit process behind.
  DisposableEffect(window) {
    val handle = WebViewPlatform.current.create(window)
    slot = handle?.let(WebViewSlot::Shown) ?: WebViewSlot.Unsupported
    onDispose { handle?.close() }
  }
  when (val shown = slot) {
    WebViewSlot.Pending -> Box(modifier)
    WebViewSlot.Unsupported -> Box(modifier, contentAlignment = Alignment.Center) {
      BasicText("Web pages cannot be shown here", style = TextStyle(color = LocalMacColors.current.mutedText, fontSize = 13.sp))
    }
    is WebViewSlot.Shown -> PlacedWebView(window, shown.handle, url, colorScheme, covered, overlay, modifier)
  }
}

@Composable
private fun PlacedWebView(window: Window, handle: WebViewHandle, url: String, colorScheme: ColorScheme?, covered: Boolean, overlay: WebViewOverlay, modifier: Modifier) {
  LaunchedEffect(handle, colorScheme) { handle.setColorScheme(colorScheme) }
  val given = remember(handle) { arrayOfNulls<String>(1) }
  LaunchedEffect(handle, url) {
    urlToLoad(given[0], url)?.let(handle::load)
    given[0] = url
  }

  var placed by remember(handle) { mutableStateOf(false) }
  var snapshot by remember(handle) { mutableStateOf<Bitmap?>(null) }
  val wantsSnapshot = covered && overlay == WebViewOverlay.SNAPSHOT
  LaunchedEffect(handle, wantsSnapshot) {
    snapshot = null
    if (!wantsSnapshot) return@LaunchedEffect
    val taken = suspendCancellableCoroutine<WebViewSnapshot?> { continuation -> handle.snapshot { continuation.resume(it) } } ?: return@LaunchedEffect
    snapshot = withContext(Dispatchers.Default) { taken.toBitmap() }
  }
  val hidden = webViewHidden(placed, covered, overlay, snapshot != null)
  LaunchedEffect(handle, hidden) { handle.setHidden(hidden) }

  val density = LocalDensity.current.density
  val lastBounds = remember(handle) { arrayOfNulls<Rect>(1) }
  Box(
    modifier.onGloballyPositioned { coordinates ->
      val bounds = coordinates.boundsInWindow()
      if (bounds == lastBounds[0]) return@onGloballyPositioned
      lastBounds[0] = bounds
      val (left, top) = contentOrigin(window)
      handle.place(left + bounds.left / density, top + bounds.top / density, bounds.width / density.toDouble(), bounds.height / density.toDouble())
      placed = true
    },
  ) {
    snapshot?.let { bitmap ->
      // Closed as soon as it leaves the window: a page's picture is tens of megabytes outside the heap, which the collector does not count.
      DisposableEffect(bitmap) { onDispose { bitmap.close() } }
      val image = remember(bitmap) { bitmap.asComposeImageBitmap() }
      Image(image, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
    }
  }
}

// Compose lays out from the top left of the frame's content pane, while the native view is placed from the top left of AWT's view, which starts at the window's insets.
private fun contentOrigin(window: Window): Pair<Double, Double> {
  val content = (window as? JFrame)?.contentPane ?: return 0.0 to 0.0
  val point = SwingUtilities.convertPoint(content, 0, 0, window)
  val insets = window.insets
  return (point.x - insets.left).toDouble() to (point.y - insets.top).toDouble()
}

private fun WebViewSnapshot.toBitmap(): Bitmap = Bitmap().apply {
  allocPixels(ImageInfo(width, height, ColorType.RGBA_8888, ColorAlphaType.PREMUL))
  installPixels(pixels)
}
