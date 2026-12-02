package io.github.mataku.nikol.chrome

import io.github.mataku.nikol.state.AppState
import io.github.mataku.nikol.state.TabId
import io.github.mataku.nikol.state.TabLabel
import io.github.mataku.nikol.state.barItems
import io.github.mataku.nikol.state.orchestratorSummary
import io.github.mataku.nikol.state.tabLabel

data class TabBarModel(val tabs: List<BarTab>, val newTabMenu: NewTabMenuModel?)

/** [id] is the pane a tab shows its name for and selects; [key] stays with the tab while its focus moves. */
data class BarTab(val id: TabId, val label: TabLabel, val active: Boolean, val separated: Boolean, val panes: Int = 1, val key: TabId = id)

data class NewTabMenuModel(val orchestratorSummary: String)

fun AppState.tabBarModel(): TabBarModel? {
  val workspace = currentWorkspace ?: return null
  val items = barItems(workspace)
  val tabs = workspace.tabs.associateBy { it.id }
  val active = items.indexOfFirst { workspace.activeTab in it.panes }
  return TabBarModel(
    tabs = items.mapIndexed { index, item ->
      val label = tabs[item.focused]?.let { tabLabel(workspace, it) } ?: TabLabel.Program("")
      BarTab(item.focused, label, index == active, index > 0 && index - 1 != active && index != active, item.panes.size, item.panes.first())
    },
    newTabMenu = if (overlays.showingNewTabMenu) NewTabMenuModel(overlays.orchestratorSummary ?: orchestratorSummary(null)) else null,
  )
}
