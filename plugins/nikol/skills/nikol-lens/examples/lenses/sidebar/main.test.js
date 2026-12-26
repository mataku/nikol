import assert from "node:assert/strict";
import { test } from "node:test";

globalThis.nikol = { register: () => {}, ui: {} };
const { agentLines, nestedLines, menuOf, workspaceLook, workspaceMove, reorderGroup, orderItems, sectionsOf, workspaceMenu, moveOf } = await import("./main.js");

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
