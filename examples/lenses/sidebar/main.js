// nikol's own sidebar: the open projects, the other workspaces, and the coding agents running in them with the workers each one started.
// nikol runs this lens when the lenses folder has no folder named "sidebar"; to change the sidebar, such as its font sizes, click Export beside it in Settings, under Appearance, or copy this folder there yourself.

// The order agents are sorted in: the one that most needs you first.
const URGENCY = { blocked: 0, error: 1, done: 2, working: 3, idle: 4 };
const MARKS = { blocked: "status.blocked", error: "status.error", done: "status.done" };

const AGENT_INDENT = 22;
const GAP = 8;

let renaming = null;

function urgencyOf(agent) {
  let most = URGENCY[agent.status] ?? URGENCY.idle;
  for (const child of agent.children || []) most = Math.min(most, urgencyOf(child));
  return most;
}

function line(tab, agent, depth, menu) {
  return {
    tab: tab.id,
    name: agent.name,
    app: agent.app,
    status: agent.status,
    message: agent.message,
    since: agent.status === "working" ? null : agent.since ?? null,
    depth,
    shown: tab.shown,
    menu,
  };
}

// The agent and the agents it runs, such as subagents, one step further in.
function linesOf(tab, agent, depth, menu, into) {
  into.push(line(tab, agent, depth, menu));
  for (const child of agent.children || []) linesOf(tab, child, depth + 1, [], into);
}

// A tab with no report still gets a line, named after the tab: a worker waiting at a trust or permission prompt is the one the user most needs to reach.
function agentsOf(tab) {
  if (tab.agents.length > 0) return tab.agents;
  return [{ app: tab.app || "", name: tab.name, status: "idle", message: "", since: null, children: [] }];
}

// The order the workspaces are in goes for the agents of each too: as the tab bar has them, or the tab updated last first.
// Not each pane by its own rank: another tab's agent would come between the panes of a split tab, which show on screen together.
function orderedTabs(state, workspace) {
  if (state.workspaceOrder !== "recent") return workspace.tabs;
  const ranks = new Map();
  const itemOf = (tab) => tab.group ?? tab.id;
  for (const tab of workspace.tabs) ranks.set(itemOf(tab), Math.max(ranks.get(itemOf(tab)) ?? 0, tab.updateRank ?? 0));
  return [...workspace.tabs].sort((a, b) => ranks.get(itemOf(b)) - ranks.get(itemOf(a)));
}

// One group per workspace that runs an agent: each agent, then the workers it started, sorted so that the workspace that most needs you comes first.
function groupsOf(state) {
  const groups = [];
  for (const workspace of state.workspaces || []) {
    const workersOf = new Map();
    for (const tab of workspace.tabs) {
      if (tab.startedBy === null) continue;
      if (!workersOf.has(tab.startedBy)) workersOf.set(tab.startedBy, []);
      workersOf.get(tab.startedBy).push(tab);
    }
    const lines = [];
    let urgency = URGENCY.idle;
    for (const tab of orderedTabs(state, workspace)) {
      if (tab.startedBy !== null) continue;
      const workers = workersOf.get(tab.id) || [];
      if (tab.agents.length === 0 && workers.length === 0) continue;
      agentsOf(tab).forEach((agent, i) => {
        urgency = Math.min(urgency, urgencyOf(agent));
        const closeIdle = i === 0 && tab.idleWorkers > 0 ? [{ id: "closeIdle", label: "Close Idle Workers" }] : [];
        linesOf(tab, agent, 0, closeIdle, lines);
        if (i > 0) return;
        for (const worker of workers) {
          for (const workerAgent of agentsOf(worker)) {
            urgency = Math.min(urgency, urgencyOf(workerAgent));
            linesOf(worker, workerAgent, 1, [{ id: "close", label: "Close" }], lines);
          }
        }
      });
    }
    if (lines.length > 0) groups.push({ workspace, lines, urgency });
  }
  return groups.sort((a, b) => a.urgency - b.urgency);
}

/** The lines of the agents list: a heading per workspace, then its agents; a shown line joins the shown lines right above and below it. */
export function agentLines(state) {
  const lines = groupsOf(state).flatMap((group) => [{ group: group.workspace }, ...group.lines]);
  const shownAt = (i) => lines[i] !== undefined && !lines[i].group && lines[i].shown;
  lines.forEach((line, i) => {
    if (line.group) return;
    line.joinAbove = line.shown && shownAt(i - 1);
    line.joinBelow = line.shown && shownAt(i + 1);
  });
  return lines;
}

/** Every workspace, each followed by its own agents' lines, which keep the joins they have in the list of agents. */
export function nestedLines(state, agents) {
  const byWorkspace = new Map();
  let group = null;
  for (const line of agents) {
    if (line.group) {
      group = [];
      byWorkspace.set(line.group.id, group);
    } else {
      group.push(line);
    }
  }
  return (state.workspaces || []).flatMap((workspace) => [{ workspace }, ...(byWorkspace.get(workspace.id) || [])]);
}

export function menuOf(line) {
  return line.menu;
}

const ORDERS = [
  { id: "manual", label: "Manual" },
  { id: "recent", label: "Last updated first" },
];

/** The orders the heading's menu offers, the one in use checked. */
export function orderItems(state) {
  return ORDERS.map((order) => ({ ...order, checked: order.id === (state.workspaceOrder ?? "manual") }));
}

function headingView(title, buttons) {
  return nikol.ui.column([
    nikol.ui.spacer(GAP),
    nikol.ui.row([nikol.ui.spacer(GAP), nikol.ui.text(title, { style: "label", fontSize: 12, maxLines: 1 }), ...buttons], { paddingX: GAP, paddingY: 4, align: "center" }),
  ]);
}

function headingOf(state, section) {
  if (section === "projects") {
    return headingView("Projects", [
      nikol.ui.button("projects.list", [nikol.ui.icon("list.svg", { size: 24, color: "fg", opacity: 0.8 })], { tooltip: "All projects" }),
      nikol.ui.button("project.create", [nikol.ui.icon("plus", { size: 24, opacity: 0.8 })], { tooltip: "New project" }),
    ]);
  }
  return headingView("Workspaces", [
    nikol.ui.menuButton("workspace.order", [nikol.ui.icon("sort", { size: 24, opacity: 0.8 })], { items: orderItems(state), tooltip: "Workspace order" }),
    nikol.ui.button("workspace.create", [nikol.ui.icon("plus", { size: 24, opacity: 0.8 })], { tooltip: "New workspace" }),
  ]);
}

/** The sections from the top, each with its workspaces: a project's shows the project's title, so it is one row and not a project with a workspace under it. */
export function sectionsOf(state) {
  const inProjects = (workspace) => (workspace.project ?? null) !== null;
  return (state.sidebar?.sections ?? ["projects", "workspaces"]).map((id) => ({ id, workspaces: (state.workspaces || []).filter((workspace) => inProjects(workspace) === (id === "projects")) }));
}

/** What a right click on a workspace offers; a project's title is changed in its form. */
export function workspaceMenu(workspace) {
  const first = (workspace.project ?? null) === null ? { id: "rename", label: "Rename" } : { id: `edit:${workspace.project}`, label: "Edit…" };
  return [first, { id: "close", label: "Close" }];
}

/**
 * Nested, every name is bold so that it reads apart from the agents under it, which start at the same edge, and the active one is told by
 * its shade rather than a fill, which would run into the fill of the shown agent's line right below it.
 */
export function workspaceLook(workspace, nested) {
  if (!nested) return { bold: false, opacity: 1, selected: workspace.active };
  return { bold: true, opacity: workspace.active ? 1 : 0.5, selected: false };
}

function workspaceView(workspace, nested) {
  const look = workspaceLook(workspace, nested);
  const name =
    renaming === workspace.id
      ? nikol.ui.textField(`rename:${workspace.id}`, workspace.name, { fontSize: 13 })
      : nikol.ui.text(workspace.name, { fontSize: 13, maxLines: 1, bold: look.bold, opacity: look.opacity });
  return nikol.ui.button(`workspace:${workspace.id}`, [nikol.ui.row([name], { paddingX: 12, paddingY: GAP })], {
    selected: look.selected,
    menu: workspaceMenu(workspace),
  });
}

/** The group the workspaces of a section are dragged in, or undefined in the recent order, which only typing changes. */
export function reorderGroup(state, section = "workspaces") {
  return state.workspaceOrder === "recent" ? undefined : section;
}

/** A workspace's rows, which the user drags as one to put the workspaces in another order. */
function reorderable(state, section, workspace, rows) {
  return nikol.ui.column(rows, { id: `workspace:${workspace.id}`, reorder: reorderGroup(state, section) });
}

/**
 * The sections, each dragged as one by its heading, or by any row in the recent order, where no workspace is dragged; [rowsOf] gives a workspace's rows.
 * With no project open, the workspaces scroll under their heading, which stays; otherwise both sections scroll as one list, since either may hold more than fits.
 */
function sectionsView(state, rowsOf, bottom) {
  const sections = sectionsOf(state);
  const asOne = sections.some((section) => section.id === "projects" && section.workspaces.length > 0);
  const views = sections.map((section) => {
    const options = { id: `section:${section.id}`, reorder: "sections" };
    const heading = headingOf(state, section.id);
    const rows = section.workspaces.map((workspace) => reorderable(state, section.id, workspace, rowsOf(workspace)));
    if (asOne) return nikol.ui.column([heading, nikol.ui.spacer(4), nikol.ui.column(rows, { paddingX: 4 })], options);
    return section.id === "projects" ? nikol.ui.column([heading], options) : nikol.ui.column([heading, listView(rows, 4, 0)], { ...options, grow: 1 });
  });
  return nikol.ui.column([...(asOne ? [nikol.ui.scroll(views, { grow: 1 })] : views), nikol.ui.spacer(bottom)], { grow: 1 });
}

/** The command and its arguments for a "reorder" event: a section or a workspace, before the one it now sits before, or null at the end. */
export function moveOf(payload) {
  const nameOf = (key) => key.slice("section:".length);
  if (!payload.id.startsWith("section:")) return ["workspace.move", workspaceMove(payload)];
  return ["sidebar.section.move", { id: nameOf(payload.id), before: payload.before === null ? null : nameOf(payload.before) }];
}

/** The arguments of workspace.move for a "reorder" event: the workspace dragged, and the one it now sits before, or null at the end. */
export function workspaceMove(payload) {
  return { id: idOf(payload.id), before: payload.before === null ? null : idOf(payload.before) };
}

function groupView(workspace) {
  return nikol.ui.button(`group:${workspace.id}`, [
    nikol.ui.spacer(4),
    nikol.ui.row([nikol.ui.text(workspace.name, { style: "dim", fontSize: 12, color: "fg", opacity: 0.5, maxLines: 1 })], { paddingX: 12, paddingY: 4 }),
  ]);
}

// One slot for every mark, so that the name and the age do not shift when an agent starts or stops working.
function markView(status) {
  if (status === "working") return nikol.ui.spinner({ size: 12, stroke: 0.22, track: "status.pending" });
  const color = MARKS[status];
  return color ? nikol.ui.row([nikol.ui.dot(color, { size: 8 })], { paddingX: 2 }) : nikol.ui.spacer(12);
}

function agentView(line, index) {
  const text = [nikol.ui.text(line.name, { fontSize: 13, maxLines: 1, opacity: line.shown ? 1 : 0.5 })];
  if (line.message) text.push(nikol.ui.text(line.message, { style: "note", fontSize: 11, maxLines: 1, opacity: line.shown ? 0.6 : 0.35 }));
  const start = AGENT_INDENT * line.depth;
  const parts = [
    ...(start > 0 ? [nikol.ui.spacer(start - GAP)] : []),
    nikol.ui.agentIcon(line.app),
    nikol.ui.column(text),
    ...(line.since === null ? [] : [nikol.ui.age(line.since, { fontSize: 11 })]),
    markView(line.status),
  ];
  return nikol.ui.button(`tab:${line.tab}:${index}`, [nikol.ui.row(parts, { gap: GAP, paddingX: 12, paddingY: GAP, align: "center" })], {
    selected: line.shown,
    joinAbove: line.joinAbove,
    joinBelow: line.joinBelow,
    menu: line.menu,
  });
}

// A list with the rows' inset, which takes its share of the height left in the sidebar; the space above and below stays outside what scrolls.
function listView(children, top, bottom) {
  return nikol.ui.column([nikol.ui.spacer(top), nikol.ui.scroll(children, { grow: 1 }), nikol.ui.spacer(bottom)], { paddingX: 4, grow: 1 });
}

function splitView(state, agents) {
  return nikol.ui.column([
    sectionsView(state, (workspace) => [workspaceView(workspace, false)], 4),
    nikol.ui.column(
      [
        nikol.ui.column([nikol.ui.divider()], { paddingX: 12 }),
        nikol.ui.spacer(12),
        nikol.ui.row([nikol.ui.text("Agents", { style: "label", fontSize: 12, maxLines: 1 })], { paddingX: 16, paddingY: 4 }),
        listView(
          agents.map((line, i) => (line.group ? groupView(line.group) : agentView(line, i))),
          0,
          GAP,
        ),
      ],
      { grow: 1 },
    ),
  ]);
}

// Each workspace and its agents in one column, so that its agents move with it when it is dragged.
function nestedView(state, agents) {
  const rows = new Map();
  let group = null;
  nestedLines(state, agents).forEach((line, i) => {
    if (line.workspace) rows.set(line.workspace.id, (group = [workspaceView(line.workspace, true)]));
    else group.push(agentView(line, i));
  });
  return nikol.ui.column([sectionsView(state, (workspace) => rows.get(workspace.id), GAP)]);
}

const idOf = (key) => Number(key.split(":")[1]);

nikol.register({
  event(name, payload) {
    if (name === "click") {
      if (payload.id === "workspace.create") nikol.run("workspace.create");
      else if (payload.id === "project.create") nikol.run("project.form.open");
      else if (payload.id === "projects.list") nikol.run("lens.popup.toggle", { id: "projects" });
      else if (payload.id.startsWith("tab:")) nikol.run("tab.select", { id: idOf(payload.id) });
      else if (payload.id.startsWith("workspace:") || payload.id.startsWith("group:")) nikol.run("workspace.select", { id: idOf(payload.id) });
    }
    if (name === "menu") {
      if (payload.id === "workspace.order") nikol.run("settings.workspaceOrder.set", { order: payload.item });
      if (payload.id.startsWith("workspace:") && payload.item === "rename") renaming = idOf(payload.id);
      if (payload.id.startsWith("workspace:") && payload.item.startsWith("edit:")) nikol.run("project.form.open", { id: payload.item.slice("edit:".length) });
      if (payload.id.startsWith("workspace:") && payload.item === "close") nikol.run("workspace.close", { id: idOf(payload.id) });
      if (payload.id.startsWith("tab:") && payload.item === "close") nikol.run("tab.close", { id: idOf(payload.id) });
      if (payload.id.startsWith("tab:") && payload.item === "closeIdle") nikol.run("agent.run.closeIdle", { id: idOf(payload.id) });
    }
    if (name === "submit" && payload.id === `rename:${renaming}`) {
      nikol.run("workspace.rename", { id: renaming, name: payload.text });
      renaming = null;
    }
    if (name === "cancel") renaming = null;
    if (name === "reorder") nikol.run(...moveOf(payload));
  },
  render(state) {
    const agents = agentLines(state);
    return state.sidebar.layout === "nested" ? nestedView(state, agents) : splitView(state, agents);
  },
});
