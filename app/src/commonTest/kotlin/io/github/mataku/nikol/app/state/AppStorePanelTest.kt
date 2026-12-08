package io.github.mataku.nikol.app.state

import kotlin.test.Test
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
}
