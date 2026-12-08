package io.github.mataku.nikol.app.state

/** Tabs, workers' included, where an agent waits for the user's answer; a tab counts once however many of its agents wait. */
val AppState.waitingTabCount: Int
  get() = workspaces.sumOf { workspace -> workspace.tabs.count { tab -> terminals[tab.terminal]?.agent?.isBlocked == true } }

/** What nikol adds to the lenses' counts on the Dock badge. */
val AppState.waitingDockCount: Int
  get() = if (settings.dockBadge.waitingAgents) waitingTabCount else 0
