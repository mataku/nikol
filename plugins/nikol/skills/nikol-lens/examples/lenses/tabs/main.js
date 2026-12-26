// Every open tab in a popup, across workspaces: type to filter by the tab's or the workspace's name, Enter goes to the selected tab.
// It is a short use of nikol.chooser; copy it to choose from a list of your own.

export function itemsOf(state) {
  return (state.workspaces ?? []).flatMap((workspace) =>
    workspace.tabs.map((tab) => ({
      id: tab.id,
      title: tab.name,
      note: tab.place === null ? null : tab.branch === null ? tab.place : `${tab.place} · ${tab.branch}`,
      detail: workspace.name,
      keywords: [workspace.name, tab.place ?? ""],
    })),
  );
}

export function createTabs(nikol) {
  const list = nikol.chooser({ placeholder: "Go to tab…", empty: "No tabs" });
  let listed = null;
  return {
    event(name, payload) {
      const tab = list.event(name, payload);
      if (tab === null) return;
      nikol.run("tab.select", { id: tab.id });
      nikol.popup.close();
    },
    render(state) {
      // Only for a new state: render also runs after each letter typed, with the state it had, and setting the items ranks them all again.
      if (state !== listed) list.items = itemsOf(state);
      listed = state;
      return nikol.ui.column([list.view()], { padding: 8 });
    },
  };
}

if (globalThis.nikol?.chooser) globalThis.nikol.register(createTabs(globalThis.nikol));
