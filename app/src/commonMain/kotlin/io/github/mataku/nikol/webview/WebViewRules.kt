package io.github.mataku.nikol.webview

import io.github.mataku.nikol.state.Overlays

private val WEB_URL = Regex("^https?://[^\\s/?#]+.*", RegexOption.IGNORE_CASE)

/** Whether a web view may load [url]: only `http` and `https`, so that a page never reaches local files or another app. */
fun isWebUrl(url: String): Boolean = WEB_URL.matches(url.trim())

/**
 * The address to load when a mod's tree gives [url] after [previous], or null to stay on the page shown.
 * A link followed inside the page must survive the mod returning the same [url] on its next render.
 */
fun urlToLoad(previous: String?, url: String): String? = url.trim().takeIf { it != previous?.trim() && isWebUrl(it) }

/** How a web view, which covers whatever Compose draws in its place, gives way to nikol's popups. */
enum class WebViewOverlay {
  /** The page is replaced by a still picture of it while a popup is open. */
  SNAPSHOT,

  /** The page is hidden while a popup is open. */
  HIDE,

  /** Compose's popups are windows of their own above the page, which stays as it is. */
  WINDOW,

  /** Nothing gives way, to see what covering looks like. */
  NONE,
  ;

  companion object {
    fun of(name: String?): WebViewOverlay = entries.firstOrNull { it.name.equals(name?.trim(), ignoreCase = true) } ?: SNAPSHOT
  }
}

// AWT stamps a key event with the wall clock as the system hands it over, a few milliseconds after a page gave it up.
private const val HANDED_KEY_MILLIS = 100L

/** Whether a key event AWT stamped at [eventMillis] is the one a web page handed to nikol at [handedMillis]. */
fun handedByPage(eventMillis: Long, handedMillis: Long): Boolean = eventMillis - handedMillis in 0..HANDED_KEY_MILLIS

/** Whether one of nikol's popups that can sit over a side or right panel is open. */
fun Overlays.coverWebViews(): Boolean = showingShortcuts || showingNewTabMenu || popupMod != null

/**
 * Whether the native page is taken off the window: before nikol has placed it, and while a popup is open in a mode that gives way.
 * With [WebViewOverlay.SNAPSHOT] it stays until its picture is ready, so that the place never shows empty.
 */
fun webViewHidden(placed: Boolean, covered: Boolean, overlay: WebViewOverlay, hasSnapshot: Boolean): Boolean = !placed || when (overlay) {
  WebViewOverlay.HIDE -> covered
  WebViewOverlay.SNAPSHOT -> covered && hasSnapshot
  WebViewOverlay.WINDOW, WebViewOverlay.NONE -> false
}
