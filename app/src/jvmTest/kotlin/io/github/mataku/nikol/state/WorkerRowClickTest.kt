package io.github.mataku.nikol.state

import io.github.mataku.nikol.chrome.sidebarModel
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.mataku.nikol.delegation.RunId
import io.github.mataku.nikol.terminal.Theme
import io.github.mataku.nikol.ui.Sidebar
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class WorkerRowClickTest {
  @Test
  fun clickingAWorkersRowInTheSidebarShowsIt() = runComposeUiTest {
    val host = FakeHost()
    val store = AppStore(host, FakeClipboard(), clock = { 0L }) { it() }
    store.run(Command.CreateWorkspace())
    val caller = store.state.value.active!!
    store.run(Command.StartRun(RunId(1), caller, "codex", reportsStatus = true, folder = "/runs/1", directory = "/src", script = "/start/1.sh"))
    setContent {
      val state by store.state.collectAsState()
      Sidebar(state.sidebarModel(), Theme.DEFAULT, store::run, Modifier.fillMaxSize())
    }
    onNodeWithText("Codex").performClick()
    waitForIdle()
    assertEquals(store.state.value.runs.getValue(RunId(1)).tab, store.state.value.shownWorker)
  }
}
