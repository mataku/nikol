import assert from "node:assert/strict";
import { test } from "node:test";

import { load, find } from "../nikol-node.js";

const MAIN = new URL("./main.js", import.meta.url);
const { agentLines, nestedLines, menuOf, workspaceLook, workspaceMove, reorderGroup, orderItems, sectionsOf, workspaceMenu, moveOf } = (await load(MAIN)).module;

const agent = (name, status, children = []) => ({ app: "claude-code", name, status, unread: false, message: "", since: 1000, children });
const tab = (id, name, agents = [], extra = {}) => ({ id, name, directory: `/src/${name}`, active: false, agents, session: null, shown: false, startedBy: null, idleWorkers: 0, app: null, ...extra });
const state = {
  workspaces: [
    {
      id: 1,
      name: "nikol",
      active: true,
      tabs: [
        tab(1, "Claude Code", [agent("Fix the build", "working", [agent("Explore", "working")])], { idleWorkers: 1, shown: true }),
        tab(2, "fish"),
        tab(3, "Codex", [agent("Review", "done")], { startedBy: 1, shown: true }),
        tab(4, "Codex", [], { startedBy: 1, app: "codex" }),
      ],
    },
    { id: 2, name: "dotfiles", active: false, tabs: [tab(5, "fish")] },
    { id: 3, name: "api", active: false, tabs: [tab(6, "Claude Code", [agent("Asks", "blocked")])] },
  ],
};

const agents = (lines) => lines.map((line) => (line.group ? `# ${line.group.name}` : `${"  ".repeat(line.depth)}${line.name}`));

test("workspaces without agents are left out, and the one whose agent waits on you comes first", () => {
  assert.deepEqual(agents(agentLines(state)), ["# api", "Asks", "# nikol", "Fix the build", "  Explore", "  Review", "  Codex"]);
});

// A worker that stops before its first report, at a trust or permission prompt, is the one the user most needs to reach.
test("a worker without a report gets a line named after its tab, with its agent's icon", () => {
  const line = agentLines(state).at(-1);
  assert.equal(line.name, "Codex");
  assert.equal(line.app, "codex");
});

const ranked = (workspaceOrder) => ({
  workspaceOrder,
  workspaces: [
    {
      id: 1,
      name: "nikol",
      active: true,
      tabs: [
        tab(1, "Claude Code", [agent("Never typed in", "idle")], { updateRank: 0 }),
        tab(2, "Claude Code", [agent("Older", "blocked")], { updateRank: 1 }),
        tab(3, "Claude Code", [agent("Never typed in either", "idle")], { updateRank: 0 }),
        tab(4, "Claude Code", [agent("Newest", "working", [agent("Explore", "working")])], { updateRank: 2 }),
        tab(5, "Codex", [agent("Review", "done")], { startedBy: 4, updateRank: 0 }),
      ],
    },
  ],
});

test("in the recent order a workspace's agents go by which was updated last, each with its subagents and workers", () => {
  assert.deepEqual(agents(agentLines(ranked("recent"))), ["# nikol", "Newest", "  Explore", "  Review", "Older", "Never typed in", "Never typed in either"]);
});

test("in the recent order the panes of a split tab stay together, where the one updated last puts them", () => {
  const pane = (id, name, group, updateRank) => tab(id, "Claude Code", [agent(name, "idle")], { group, updateRank });
  const tabs = [pane(1, "Other", 1, 2), pane(2, "Left", 2, 1), pane(3, "Right", 2, 3)];
  assert.deepEqual(agents(agentLines({ workspaceOrder: "recent", workspaces: [{ id: 1, name: "nikol", active: true, tabs }] })), ["# nikol", "Left", "Right", "Other"]);
});

test("in the manual order a workspace's agents keep the order of the tab bar", () => {
  assert.deepEqual(agents(agentLines(ranked("manual"))), ["# nikol", "Never typed in", "Older", "Never typed in either", "Newest", "  Explore", "  Review"]);
});

test("a worker closes on its own, and an agent with workers that are done can close those", () => {
  const menus = agentLines(state).filter((line) => !line.group).map((line) => menuOf(line).map((item) => item.id));
  assert.deepEqual(menus, [[], ["closeIdle"], [], ["close"], ["close"]]);
});

// Shown lines one under another are filled as one, so the tab on screen reads as one block with its subagents and workers.
test("a shown line joins the shown lines next to it, and a group heading breaks the join", () => {
  const joins = agentLines(state).filter((line) => !line.group).map((line) => [line.name, line.joinAbove, line.joinBelow]);
  assert.deepEqual(joins, [
    ["Asks", false, false],
    ["Fix the build", false, true],
    ["Explore", true, true],
    ["Review", true, false],
    ["Codex", false, false],
  ]);
});

test("a line stopped for a minute or more shows since when, and a working one does not", () => {
  const since = agentLines(state).filter((line) => !line.group).map((line) => line.since);
  assert.deepEqual(since, [1000, null, null, 1000, null]);
});

test("nested, every workspace is followed by its own agents", () => {
  const lines = nestedLines(state, agentLines(state)).map((line) => (line.workspace ? `# ${line.workspace.name}` : line.name));
  assert.deepEqual(lines, ["# nikol", "Fix the build", "Explore", "Review", "Codex", "# dotfiles", "# api", "Asks"]);
});

test("nested, every workspace name is bold, and the ones not active are faded rather than filled", () => {
  assert.deepEqual(workspaceLook({ active: true }, true), { bold: true, opacity: 1, selected: false });
  assert.deepEqual(workspaceLook({ active: false }, true), { bold: true, opacity: 0.5, selected: false });
});

test("a workspace dragged into another place moves before the one it now sits before, or to the end", () => {
  assert.deepEqual(workspaceMove({ id: "workspace:3", before: "workspace:1" }), { id: 3, before: 1 });
  assert.deepEqual(workspaceMove({ id: "workspace:3", before: null }), { id: 3, before: null });
});

test("split, the active workspace is filled and no name is bold or faded", () => {
  assert.deepEqual(workspaceLook({ active: true }, false), { bold: false, opacity: 1, selected: true });
  assert.deepEqual(workspaceLook({ active: false }, false), { bold: false, opacity: 1, selected: false });
});

test("workspaces are dragged only in the manual order", () => {
  assert.equal(reorderGroup({ workspaceOrder: "manual" }), "workspaces");
  assert.equal(reorderGroup({ workspaceOrder: "recent" }), undefined);
});

test("the heading's menu offers both orders and checks the one in use", () => {
  const checked = (state) => orderItems(state).filter((item) => item.checked).map((item) => item.id);
  assert.deepEqual(orderItems({ workspaceOrder: "recent" }).map((item) => item.id), ["manual", "recent"]);
  assert.deepEqual(checked({ workspaceOrder: "manual" }), ["manual"]);
  assert.deepEqual(checked({ workspaceOrder: "recent" }), ["recent"]);
  assert.deepEqual(checked({}), ["manual"]);
});

const ruby = "a".repeat(32);
const withProject = { ...state, workspaces: [{ id: 9, name: "Ruby 4.1", active: false, project: ruby, tabs: [tab(9, "Claude Code")] }, ...state.workspaces] };
const names = (state) => sectionsOf(state).map((section) => [section.id, section.workspaces.map((workspace) => workspace.name)]);

test("a project's workspace is listed under Projects alone, in the order of the sections", () => {
  assert.deepEqual(names(withProject), [["projects", ["Ruby 4.1"]], ["workspaces", ["nikol", "dotfiles", "api"]]]);
  assert.deepEqual(names({ ...withProject, sidebar: { sections: ["workspaces", "projects"] } }).map(([id]) => id), ["workspaces", "projects"]);
});

test("a project is edited rather than renamed", () => {
  assert.deepEqual(workspaceMenu(withProject.workspaces[0]).map((item) => item.id), [`edit:${ruby}`, "close"]);
  assert.deepEqual(workspaceMenu(state.workspaces[0]).map((item) => item.id), ["rename", "close"]);
});

test("a section and a workspace each move with their own command", () => {
  assert.deepEqual(moveOf({ id: "section:projects", before: null }), ["sidebar.section.move", { id: "projects", before: null }]);
  assert.deepEqual(moveOf({ id: "section:workspaces", before: "section:projects" }), ["sidebar.section.move", { id: "workspaces", before: "projects" }]);
  assert.deepEqual(moveOf({ id: "workspace:3", before: "workspace:1" }), ["workspace.move", { id: 3, before: 1 }]);
});

test("a workspace is dragged only among those of its section", () => {
  assert.equal(reorderGroup({ workspaceOrder: "manual" }, "projects"), "projects");
});

const shown = (layout, from = withProject) => ({ ...from, workspaceOrder: "manual", sidebar: { layout, sections: ["projects", "workspaces"] } });
const sidebar = () => load(MAIN, { place: "sidebar" });

function partsOf(tree, into = []) {
  if (tree === null || typeof tree !== "object") return into;
  if (Array.isArray(tree)) {
    for (const one of tree) partsOf(one, into);
    return into;
  }
  into.push(tree);
  return partsOf(tree.children, into);
}
// The agents' buttons end in the number of their line, which shifts with the list.
const agentButton = (tree, tab) => partsOf(tree).find((part) => part.type === "button" && part.id.startsWith(`tab:${tab}:`));

test("the heading's buttons open the list of projects, a new project's form and a new workspace", async () => {
  const { calls, start, event } = await sidebar();
  start(shown("split"));
  event("click", { id: "projects.list" });
  event("click", { id: "project.create" });
  event("click", { id: "workspace.create" });
  assert.deepEqual(calls, [["run", "lens.popup.toggle", { id: "projects" }], ["run", "project.form.open", {}], ["run", "workspace.create", {}]]);
});

test("a click on a workspace, or on its name above its agents, goes to it, and one on an agent goes to its tab", async () => {
  const { calls, start, event } = await sidebar();
  const tree = start(shown("split"));
  event("click", { id: "workspace:2" });
  event("click", { id: "group:3" });
  event("click", { id: agentButton(tree, 3).id });
  assert.deepEqual(calls, [["run", "workspace.select", { id: 2 }], ["run", "workspace.select", { id: 3 }], ["run", "tab.select", { id: 3 }]]);
});

test("a subagent's line goes to the tab of the agent that runs it", async () => {
  const { calls, start, event } = await sidebar();
  const explore = partsOf(start(shown("nested"))).filter((part) => part.type === "button" && part.id.startsWith("tab:1:"))[1];
  event("click", { id: explore.id });
  assert.deepEqual(calls, [["run", "tab.select", { id: 1 }]]);
});

test("the heading's menu sets the order chosen", async () => {
  const { calls, start, event } = await sidebar();
  start(shown("split"));
  event("menu", { id: "workspace.order", item: "recent" });
  assert.deepEqual(calls, [["run", "settings.workspaceOrder.set", { order: "recent" }]]);
});

test("Rename puts a field in the workspace's row, and Return renames it", async () => {
  const { calls, start, event } = await sidebar();
  start(shown("split"));
  const field = find(event("menu", { id: "workspace:2", item: "rename" }), "rename:2", "textField");
  assert.equal(field.value, "dotfiles");
  assert.equal(find(event("submit", { id: "rename:2", text: "config" }), "rename:2", "textField"), null);
  assert.deepEqual(calls, [["run", "workspace.rename", { id: 2, name: "config" }]]);
});

test("Escape gives a rename up", async () => {
  const { calls, start, event } = await sidebar();
  start(shown("split"));
  event("menu", { id: "workspace:2", item: "rename" });
  assert.equal(find(event("cancel", { id: "rename:2" }), "rename:2", "textField"), null);
  assert.deepEqual(calls, []);
});

test("a workspace's menu closes it, and a project's opens its form", async () => {
  const { calls, start, event } = await sidebar();
  start(shown("split"));
  event("menu", { id: "workspace:9", item: `edit:${ruby}` });
  event("menu", { id: "workspace:9", item: "close" });
  event("menu", { id: "workspace:2", item: "close" });
  assert.deepEqual(calls, [["run", "project.form.open", { id: ruby }], ["run", "workspace.close", { id: 9 }], ["run", "workspace.close", { id: 2 }]]);
});

test("a worker's menu closes its tab, and its agent's closes the workers that are done", async () => {
  const { calls, start, event } = await sidebar();
  const tree = start(shown("split"));
  event("menu", { id: agentButton(tree, 3).id, item: "close" });
  event("menu", { id: agentButton(tree, 1).id, item: "closeIdle" });
  assert.deepEqual(calls, [["run", "tab.close", { id: 3 }], ["run", "agent.run.closeIdle", { id: 1 }]]);
});

test("dragging a workspace or a section moves it", async () => {
  const { calls, start, event } = await sidebar();
  start(shown("nested"));
  event("reorder", { id: "workspace:3", before: "workspace:1" });
  event("reorder", { id: "workspace:2", before: null });
  event("reorder", { id: "section:workspaces", before: "section:projects" });
  assert.deepEqual(calls, [
    ["run", "workspace.move", { id: 3, before: 1 }],
    ["run", "workspace.move", { id: 2, before: null }],
    ["run", "sidebar.section.move", { id: "workspaces", before: "projects" }],
  ]);
});

test("every part the user can click, choose from or drag has a function, in both layouts", async () => {
  for (const layout of ["split", "nested"]) {
    const { logs, start, event } = await sidebar();
    const parts = partsOf(start(shown(layout)));
    for (const part of parts) {
      if (part.type === "button") event("click", { id: part.id });
      if (part.type === "column" && part.id !== undefined) event("reorder", { id: part.id, before: null });
      for (const item of part.menu ?? part.items ?? []) if (item.id !== "rename") event("menu", { id: part.id, item: item.id });
    }
    assert.ok(parts.some((part) => part.type === "menuButton"));
    assert.deepEqual(logs, []);
  }
});

test("a layout this lens does not know draws the agents under their workspaces, as Nikol does without a choice", async () => {
  const { start } = await sidebar();
  const ids = (layout) => partsOf(start(shown(layout))).filter((part) => part.type === "button").map((part) => part.id);
  assert.deepEqual(ids("tree"), ids("nested"));
  assert.notDeepEqual(ids("tree"), ids("split"));
});

test("the projects' section shows only while a project is open or not done yet", () => {
  const ids = (projects, workspaces = []) => sectionsOf({ workspaces, projects, sidebar: { sections: ["projects", "workspaces"] } }).map((section) => section.id);
  assert.deepEqual(ids([]), ["workspaces"]);
  assert.deepEqual(ids([{ id: "a", done: true }]), ["workspaces"]);
  assert.deepEqual(ids([{ id: "a", done: true }, { id: "b", done: false }]), ["projects", "workspaces"]);
  assert.deepEqual(ids([{ id: "a", done: true }], [{ id: 1, name: "Ruby 4.1", project: "a", tabs: [] }]), ["projects", "workspaces"]);
});
