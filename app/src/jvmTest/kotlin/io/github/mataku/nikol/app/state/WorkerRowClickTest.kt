package io.github.mataku.nikol.app.state

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.mataku.nikol.app.delegation.RunId
import io.github.mataku.nikol.app.ui.BundledSidebar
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
    val worker = store.state.value.runs.getValue(RunId(1)).tab
    val workspace = store.state.value.workspaces.single()
    BundledSidebar(store.state.value, store::run).use { sidebar ->
      setContent { sidebar.View() }
      onNodeWithText(store.state.value.tabName(workspace, workspace.tabs.single { it.id == worker })).performClick()
      waitForIdle()
    }
    assertEquals(worker, store.state.value.shownWorker)
  }
}
