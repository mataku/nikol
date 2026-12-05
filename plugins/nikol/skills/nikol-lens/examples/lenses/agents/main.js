// Workspaces and their tabs as a tree, with the state of the coding agent in each tab.
// It needs nothing but nikol's state, and clicking a tab selects it.

const COLORS = { working: "status.inProgress", blocked: "status.blocked", done: "status.done", error: "status.error" };

export function tabNote(tab) {
  const agent = tab.agents[0];
  if (!agent) return tab.directory;
  return agent.name === "" ? agent.status : `${agent.status}: ${agent.name}`;
}

// One row per workspace and per tab. A tab is a child of its workspace: rails[0] says whether the workspace line runs on
// through the row, up and down join a row to its siblings, and branch joins the first tab to its workspace.
export function rowsOf(state) {
  const workspaces = state.workspaces || [];
  return workspaces.flatMap((workspace, w) => {
    const lastWorkspace = w === workspaces.length - 1;
    const header = { id: null, title: workspace.name, note: "", color: workspace.active ? "fg" : "dim", filled: workspace.active, rails: [], branch: false, up: w > 0, down: !lastWorkspace };
    const tabs = workspace.tabs.map((tab, t) => {
      const agent = tab.agents[0];
      return {
        id: `tab:${tab.id}`,
        title: tab.name,
        note: tabNote(tab),
        color: agent ? COLORS[agent.status] || "status.pending" : "status.pending",
        filled: tab.active,
        rails: [!lastWorkspace],
        branch: t === 0,
        up: t > 0,
        down: t < workspace.tabs.length - 1,
      };
    });
    return [header, ...tabs];
  });
}

function rowView(row) {
  const item = nikol.ui.item(row.title, {
    note: row.note,
    dot: row.color,
    size: row.rails.length === 0 ? 10 : 7,
    filled: row.filled,
    rails: row.rails,
    branch: row.branch,
    up: row.up,
    down: row.down,
    titleColor: row.rails.length === 0 ? "fg" : "dim",
  });
  return row.id === null ? item : nikol.ui.button(row.id, [item]);
}

nikol.register({
  event(name, payload) {
    if (name === "click" && payload.id.startsWith("tab:")) nikol.run("tab.select", { id: Number(payload.id.slice(4)) });
  },
  render(state) {
    const rows = rowsOf(state);
    return rows.length === 0 ? null : nikol.ui.scroll(rows.map(rowView));
  },
});
