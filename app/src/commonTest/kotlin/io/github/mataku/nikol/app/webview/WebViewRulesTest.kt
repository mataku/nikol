package io.github.mataku.nikol.app.webview

import io.github.mataku.nikol.app.state.Floating
import io.github.mataku.nikol.app.state.Overlays
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WebViewRulesTest {
  @Test
  fun loadsHttpAndHttpsOnAnyHost() {
    assertTrue(isWebUrl("http://localhost:5173"))
    assertTrue(isWebUrl("https://test.example.com/path?q=1"))
    assertTrue(isWebUrl("HTTP://127.0.0.1"))
    assertTrue(isWebUrl("  http://[::1]:3000/  "))
  }

  @Test
  fun refusesOtherSchemes() {
    assertFalse(isWebUrl("file:///etc/passwd"))
    assertFalse(isWebUrl("javascript:alert(1)"))
    assertFalse(isWebUrl("data:text/html,<p>hi</p>"))
    assertFalse(isWebUrl("vscode://open"))
    assertFalse(isWebUrl("http:/localhost"))
    assertFalse(isWebUrl("http://"))
    assertFalse(isWebUrl(""))
  }

  @Test
  fun loadsOnlyWhenTheLensChangesTheUrl() {
    assertEquals("http://localhost:5173", urlToLoad(null, "http://localhost:5173"))
    assertNull(urlToLoad("http://localhost:5173", "http://localhost:5173"))
    assertNull(urlToLoad("http://localhost:5173", " http://localhost:5173 "))
    assertEquals("http://localhost:3000", urlToLoad("http://localhost:5173", "http://localhost:3000"))
  }

  @Test
  fun neverLoadsARefusedUrl() {
    assertNull(urlToLoad(null, "file:///etc/passwd"))
    assertNull(urlToLoad("http://localhost", "javascript:alert(1)"))
  }

  @Test
  fun readsTheOverlayModeByName() {
    assertEquals(WebViewOverlay.WINDOW, WebViewOverlay.of("window"))
    assertEquals(WebViewOverlay.HIDE, WebViewOverlay.of(" Hide "))
    assertEquals(WebViewOverlay.SNAPSHOT, WebViewOverlay.of(null))
    assertEquals(WebViewOverlay.SNAPSHOT, WebViewOverlay.of("other"))
  }

  @Test
  fun popupsOverThePanelCoverWebViews() {
    assertFalse(Overlays().coverWebViews())
    assertTrue(Overlays(floating = Floating.Shortcuts).coverWebViews())
    assertTrue(Overlays(floating = Floating.NewTabMenu("")).coverWebViews())
    assertTrue(Overlays(floating = Floating.Popup("containers")).coverWebViews())
  }

  @Test
  fun aKeyStampedJustAfterThePageHandedItOverIsThePages() {
    assertTrue(handedByPage(eventMillis = 1_000, handedMillis = 1_000))
    assertTrue(handedByPage(eventMillis = 1_020, handedMillis = 1_000))
    assertFalse(handedByPage(eventMillis = 1_500, handedMillis = 1_000))
    assertFalse(handedByPage(eventMillis = 990, handedMillis = 1_000))
    assertFalse(handedByPage(eventMillis = 1_000, handedMillis = 0))
  }

  @Test
  fun staysOffTheWindowUntilPlaced() {
    assertTrue(webViewHidden(placed = false, covered = false, overlay = WebViewOverlay.NONE, hasSnapshot = false))
    assertFalse(webViewHidden(placed = true, covered = false, overlay = WebViewOverlay.HIDE, hasSnapshot = false))
  }

  @Test
  fun givesWayToPopupsByMode() {
    assertTrue(webViewHidden(placed = true, covered = true, overlay = WebViewOverlay.HIDE, hasSnapshot = false))
    assertFalse(webViewHidden(placed = true, covered = true, overlay = WebViewOverlay.SNAPSHOT, hasSnapshot = false))
    assertTrue(webViewHidden(placed = true, covered = true, overlay = WebViewOverlay.SNAPSHOT, hasSnapshot = true))
    assertFalse(webViewHidden(placed = true, covered = true, overlay = WebViewOverlay.WINDOW, hasSnapshot = false))
    assertFalse(webViewHidden(placed = true, covered = true, overlay = WebViewOverlay.NONE, hasSnapshot = false))
  }
}
