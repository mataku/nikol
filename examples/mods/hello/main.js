// Shows what a mod can reach: the state nikol hands it, commands, clicks and timers.
var ticks = 0;
var clicks = 0;

nikol.register({
  start() {
    nikol.timer.after(1000, "tick");
  },
  event(name, payload) {
    if (name === "timer") {
      ticks++;
      nikol.timer.after(1000, "tick");
    }
    if (name === "click" && payload.id === "count") clicks++;
    if (name === "click" && payload.id.startsWith("tab:")) nikol.run("tab.select", { id: Number(payload.id.slice(4)) });
  },
  render(state) {
    const { ui } = nikol;
    const workspace = (state.workspaces || []).find((w) => w.active);
    const tabs = workspace ? workspace.tabs : [];
    return ui.column(
      [
        ui.text(`Seconds since load: ${ticks}`),
        ui.button("count", [ui.text(`Clicked ${clicks} times (click me)`, { color: "status.done" })]),
        ui.spacer(8),
        ui.text(workspace ? `Workspace: ${workspace.name}` : "No workspace", { style: "heading" }),
        ...tabs.map((tab) =>
          ui.button(`tab:${tab.id}`, [
            ui.row([ui.dot(tab.active ? "status.inProgress" : "status.pending", { filled: tab.active }), ui.text(`${tab.name}  ${tab.directory}`, { maxLines: 1 })], { gap: 8 }),
            ...tab.agents.map((agent) => ui.text(`  ${agent.app}: ${agent.status}  ${agent.name}`, { style: "dim", maxLines: 1 })),
          ]),
        ),
      ],
      { gap: 6 },
    );
  },
});
