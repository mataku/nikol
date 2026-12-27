/// <reference path="../nikol.d.ts" />
// @ts-check
// Shows what a lens can reach: the state Nikol hands it, commands, clicks and timers.
// Each workspace folds: its header shows a bar of its tabs' agents, and a click on it shows or hides the tabs.
// The Parts tab shows the other components a lens can draw with, each holding its value in a variable here.
const COLORS = { working: "status.inProgress", blocked: "status.blocked", done: "status.done", error: "status.error" };
var ticks = 0;
var clicks = 0;
// Workspace ids the user folded or opened; a workspace not in it is open while it is the active one.
var folds = new Map();
var page = "workspaces";
var checked = false;
var level = 40;
var sort = "name";

nikol.register({
  start() {
    nikol.timer.after(1000, "tick");
  },
  // What comes from no part; a click goes to the onClick of the part clicked.
  event(name) {
    if (name === "timer") {
      ticks++;
      nikol.timer.after(1000, "tick");
    }
  },
  render(state) {
    const { ui } = nikol;
    const workspaces = state.workspaces || [];
    const tabs = ui.tabs(
      "page",
      page,
      [
        { id: "workspaces", label: "Workspaces" },
        { id: "parts", label: "Parts" },
      ],
      { onSelect: (payload) => (page = payload.item) },
    );
    if (page === "parts") return ui.column([tabs, ...partsView(workspaces)], { gap: 12 });
    return ui.column(
      [
        tabs,
        ui.text(`Seconds since load: ${ticks}`),
        ui.button("count", [ui.text(`Clicked ${clicks} times (click me)`, { color: "status.done" })], { onClick: () => clicks++ }),
        ui.spacer(8),
        ...workspaces.flatMap((workspace) => {
          const open = isOpen(workspace);
          const agents = workspace.tabs.map((tab) => tab.agents[0]).filter(Boolean);
          return [
            ui.disclosure(
              `workspace:${workspace.id}`,
              open,
              [
                ui.text(workspace.name, { style: "heading", maxLines: 1 }),
                ui.column([ui.progress(workspace.tabs.map((tab) => ({ color: COLORS[tab.agents[0]?.status] || "status.pending", share: 1 })))], { paddingY: 4 }),
                ui.text(`${workspace.tabs.length} tabs, ${agents.length} agents`, { style: "dim", maxLines: 1 }),
              ],
              // The state as it is at the click, which may be newer than the one this was drawn from.
              { onClick: (_, now) => folds.set(workspace.id, !isOpen((now.workspaces || []).find((w) => w.id === workspace.id))) },
            ),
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
  return ui.button(
    `tab:${tab.id}`,
    [
      ui.row([ui.dot(tab.active ? "status.inProgress" : "status.pending", { filled: tab.active }), ui.text(`${tab.name}  ${tab.directory}`, { maxLines: 1 })], { gap: 8 }),
      ...tab.agents.map((agent) => ui.text(`  ${agent.app}: ${agent.status}  ${agent.name}`, { style: "dim", maxLines: 1 })),
    ],
    { onClick: () => nikol.run("tab.select", { id: tab.id }) },
  );
}

function partsView(workspaces) {
  const { ui } = nikol;
  const names = workspaces.map((workspace) => workspace.name);
  return [
    ui.card(
      [
        ui.row([ui.circularProgress(level / 100, { size: 24, color: "status.done" }), ui.text(`${level}% of the way`, { grow: false })], { gap: 8, align: "center" }),
        ui.slider("level", level, { min: 0, max: 100, step: 5, onChange: (payload) => (level = payload.value) }),
        ui.checkbox("check", checked, "A checkbox the lens flips", { onClick: () => (checked = !checked) }),
      ],
      { gap: 8 },
    ),
    ui.scroll(
      names.map((name) => ui.badge(name, { color: "status.inProgress", filled: true })),
      { orientation: "horizontal", gap: 4 },
    ),
    ui.row([ui.text("Sort by", { grow: false }), ui.select("sort", sort, [{ id: "name", label: "Name" }, { id: "age", label: "Age" }], { onSelect: (payload) => (sort = payload.item) })], { gap: 8, align: "center" }),
    ui.column([ui.link("Nikol's lens guide", "https://github.com/mataku/nikol/blob/develop/docs/lenses/README.md")], { align: "end" }),
  ];
}
