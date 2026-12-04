// The coding agents in your workspaces, grouped by workspace as nikol's sidebar groups them, with the workers each one started under it.
// It needs nothing but nikol's state. A click selects the agent's tab; a right click closes a worker, or the workers of an agent that are done.

// The order nikol's sidebar sorts by: the agent that most needs you first.
const URGENCY = { blocked: 0, error: 1, done: 2, working: 3, idle: 4 };
const MARKS = { blocked: "status.blocked", error: "status.error", done: "status.done" };

// The agent and the subagents under it as lines, the subagents one step further in.
function agentLines(tab, agent, depth) {
  return [{ tab, agent, depth }, ...(agent.children || []).flatMap((child) => agentLines(tab, child, depth + 1))];
}

// A worker that has not reported yet still gets a line, named after its tab, so that one waiting at a prompt can be reached.
function tabLines(tab, depth) {
  const agents = tab.agents.length > 0 ? tab.agents : [{ app: "", name: tab.name, status: "idle", unread: false, message: "", since: null, children: [] }];
  const lines = agents.flatMap((agent) => agentLines(tab, agent, depth));
  return lines.map((line, i) => ({ ...line, head: i === 0 }));
}

function urgency(lines) {
  let most = URGENCY.idle;
  for (const line of lines) most = Math.min(most, URGENCY[line.agent.status] ?? URGENCY.idle);
  return most;
}

// One group per workspace that runs an agent: its agents, each followed by the workers it started.
export function groupsOf(state) {
  const groups = (state.workspaces || []).map((workspace) => {
    const workersOf = new Map();
    for (const tab of workspace.tabs) {
      if (tab.startedBy === null || tab.startedBy === undefined) continue;
      if (!workersOf.has(tab.startedBy)) workersOf.set(tab.startedBy, []);
      workersOf.get(tab.startedBy).push(tab);
    }
    const lines = workspace.tabs
      .filter((tab) => tab.startedBy === null || tab.startedBy === undefined)
      .filter((tab) => tab.agents.length > 0 || workersOf.has(tab.id))
      .flatMap((tab) => [...tabLines(tab, 0), ...(workersOf.get(tab.id) || []).flatMap((worker) => tabLines(worker, 1))]);
    return { workspace, lines, urgency: lines.length > 0 ? urgency(lines) : 0 };
  });
  return groups.filter((group) => group.lines.length > 0).sort((a, b) => a.urgency - b.urgency);
}

// A worker can be closed on its own; an agent that started workers can close those that are done.
export function menuOf(line) {
  if (!line.head) return [];
  if (line.tab.startedBy !== null && line.tab.startedBy !== undefined) return [{ id: "close", label: "Close" }];
  return line.tab.idleWorkers > 0 ? [{ id: "closeIdle", label: "Close Idle Workers" }] : [];
}

function markView(agent) {
  if (agent.status === "working") return nikol.ui.spinner({ size: 12, track: "status.pending" });
  const color = MARKS[agent.status];
  return color ? nikol.ui.dot(color, { size: 8 }) : nikol.ui.spacer(12);
}

function lineView(line, index) {
  const { tab, agent, depth } = line;
  const text = [nikol.ui.text(agent.name || tab.name, { maxLines: 1, color: tab.shown ? "fg" : "dim" })];
  if (agent.message) text.push(nikol.ui.text(agent.message, { style: "dim", maxLines: 1 }));
  const row = nikol.ui.row(
    [
      nikol.ui.spacer(depth * 22),
      nikol.ui.agentIcon(agent.app),
      nikol.ui.column(text),
      ...(agent.status === "working" || agent.since === null ? [] : [nikol.ui.age(agent.since)]),
      markView(agent),
    ],
    { gap: 8, paddingX: 12, paddingY: 8, align: "center" },
  );
  return nikol.ui.button(`tab:${tab.id}:${index}`, [row], { selected: tab.shown, menu: menuOf(line) });
}

function groupView(group) {
  return [
    nikol.ui.button(`workspace:${group.workspace.id}`, [nikol.ui.row([nikol.ui.text(group.workspace.name, { style: "dim", maxLines: 1 })], { paddingX: 12, paddingY: 4 })]),
    ...group.lines.map(lineView),
  ];
}

const idOf = (key, prefix) => Number(key.slice(prefix.length).split(":")[0]);

nikol.register({
  event(name, payload) {
    if (name === "click" && payload.id.startsWith("tab:")) nikol.run("tab.select", { id: idOf(payload.id, "tab:") });
    if (name === "click" && payload.id.startsWith("workspace:")) nikol.run("workspace.select", { id: idOf(payload.id, "workspace:") });
    if (name === "menu" && payload.item === "close") nikol.run("tab.close", { id: idOf(payload.id, "tab:") });
    if (name === "menu" && payload.item === "closeIdle") nikol.run("agent.run.closeIdle", { id: idOf(payload.id, "tab:") });
  },
  render(state) {
    const groups = groupsOf(state);
    return groups.length === 0 ? null : nikol.ui.panel({ paddingX: 4, body: nikol.ui.scroll(groups.flatMap(groupView)) });
  },
});
