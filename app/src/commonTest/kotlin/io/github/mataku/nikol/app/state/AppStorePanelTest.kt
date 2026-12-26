package io.github.mataku.nikol.app.state

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppStorePanelTest {
  private val store = AppStore(FakeHost(), FakeClipboard()) {}

  @Test
  fun theHeaderButtonHidesThePanelAndShowsItAgain() {
    assertFalse(store.state.value.panelHidden)
    store.run(Command.TogglePanel)
    assertTrue(store.state.value.panelHidden)
    store.run(Command.TogglePanel)
    assertFalse(store.state.value.panelHidden)
  }

  @Test
  fun aClickOnTheButtonOfAnOpenPopupClosesIt() {
    var time = 0L
    val store = AppStore(FakeHost(), FakeClipboard(), clock = { time }) { it() }
    fun shown() = store.state.value.overlays.popupLens
    store.run(Command.TogglePopup("projects"))
    store.run(Command.ClosePopupByPress)
    time += 100
    store.run(Command.TogglePopup("projects"))
    assertEquals(null, shown())
    store.run(Command.TogglePopup("projects"))
    assertEquals("projects", shown())
    store.run(Command.ClosePopupByPress)
    store.run(Command.TogglePopup("containers"))
    assertEquals("containers", shown())
  }
}
