package io.github.mataku.nikol.chrome

import io.github.mataku.nikol.state.AppState
import io.github.mataku.nikol.state.TabId
import io.github.mataku.nikol.state.TabLabel
import io.github.mataku.nikol.state.barTabs
import io.github.mataku.nikol.state.orchestratorSummary
import io.github.mataku.nikol.state.tabLabel

data class TabBarModel(val tabs: List<BarTab>, val newTabMenu: NewTabMenuModel?)

data class BarTab(val id: TabId, val label: TabLabel, val active: Boolean, val separated: Boolean)

data class NewTabMenuModel(val orchestratorSummary: String)

fun AppState.tabBarModel(): TabBarModel? {
  val workspace = currentWorkspace ?: return null
  val tabs = barTabs(workspace)
  return TabBarModel(
    tabs = tabs.mapIndexed { index, tab ->
      val previous = tabs.getOrNull(index - 1)
      BarTab(tab.id, tabLabel(workspace, tab), tab.id == workspace.activeTab, previous != null && previous.id != workspace.activeTab && tab.id != workspace.activeTab)
    },
    newTabMenu = if (overlays.showingNewTabMenu) NewTabMenuModel(overlays.orchestratorSummary ?: orchestratorSummary(null)) else null,
  )
}
