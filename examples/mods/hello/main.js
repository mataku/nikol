// Shows what a mod can reach: the state nikol hands it, commands, clicks and timers.
// Each workspace folds: its header shows a bar of its tabs' agents, and a click on it shows or hides the tabs.
const COLORS = { working: "status.inProgress", blocked: "status.blocked", done: "status.done", error: "status.error" };
var ticks = 0;
var clicks = 0;
// Workspace ids the user folded or opened; a workspace not in it is open while it is the active one.
var folds = new Map();

nikol.register({
  start() {
    nikol.timer.after(1000, "tick");
  },
  event(name, payload, state) {
    if (name === "timer") {
      ticks++;
      nikol.timer.after(1000, "tick");
    }
    if (name === "click" && payload.id === "count") clicks++;
    if (name === "click" && payload.id.startsWith("workspace:")) {
      const id = Number(payload.id.slice(10));
      folds.set(id, !isOpen((state.workspaces || []).find((w) => w.id === id)));
    }
    if (name === "click" && payload.id.startsWith("tab:")) nikol.run("tab.select", { id: Number(payload.id.slice(4)) });
  },
  render(state) {
    const { ui } = nikol;
    const workspaces = state.workspaces || [];
    return ui.column(
      [
        ui.text(`Seconds since load: ${ticks}`),
        ui.button("count", [ui.text(`Clicked ${clicks} times (click me)`, { color: "status.done" })]),
        ui.spacer(8),
        ...workspaces.flatMap((workspace) => {
          const open = isOpen(workspace);
          const agents = workspace.tabs.map((tab) => tab.agents[0]).filter(Boolean);
          return [
            ui.disclosure(`workspace:${workspace.id}`, open, [
              ui.text(workspace.name, { style: "heading", maxLines: 1 }),
              ui.column([ui.progress(workspace.tabs.map((tab) => ({ color: COLORS[tab.agents[0]?.status] || "status.pending", share: 1 })))], { paddingY: 4 }),
              ui.text(`${workspace.tabs.length} tabs, ${agents.length} agents`, { style: "dim", maxLines: 1 }),
            ]),
            ...(open ? workspace.tabs.map(tabView) : []),
          ];
        }),
      ],
      { gap: 8 },
    );
  },
});

function isOpen(workspace) {
  return workspace ? (folds.get(workspace.id) ?? workspace.active) : false;
}

function tabView(tab) {
  const { ui } = nikol;
  return ui.button(`tab:${tab.id}`, [
    ui.row([ui.dot(tab.active ? "status.inProgress" : "status.pending", { filled: tab.active }), ui.text(`${tab.name}  ${tab.directory}`, { maxLines: 1 })], { gap: 8 }),
    ...tab.agents.map((agent) => ui.text(`  ${agent.app}: ${agent.status}  ${agent.name}`, { style: "dim", maxLines: 1 })),
  ]);
}
