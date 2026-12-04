import assert from "node:assert/strict";
import { test } from "node:test";

globalThis.nikol = { register: () => {}, ui: {} };
const { groupsOf, menuOf } = await import("./main.js");

const agent = (name, status, children = []) => ({ app: "claude-code", name, status, unread: false, message: "", since: 1000, children });
const tab = (id, name, agents = [], extra = {}) => ({ id, name, directory: `/src/${name}`, active: false, agents, session: null, shown: false, startedBy: null, idleWorkers: 0, ...extra });
const state = {
  workspaces: [
    {
      id: 1,
      name: "nikol",
      active: true,
      tabs: [
        tab(1, "Claude Code", [agent("Fix the build", "working", [agent("Explore", "working")])], { idleWorkers: 1 }),
        tab(2, "fish"),
        tab(3, "Codex", [agent("Review", "done")], { startedBy: 1 }),
        tab(4, "worker", [], { startedBy: 1 }),
      ],
    },
    { id: 2, name: "dotfiles", active: false, tabs: [tab(5, "fish")] },
    { id: 3, name: "api", active: false, tabs: [tab(6, "Claude Code", [agent("Asks", "blocked")])] },
  ],
};

const names = (group) => group.lines.map((line) => [line.agent.name, line.depth]);

test("workspaces without agents are left out, and the one whose agent waits on you comes first", () => {
  assert.deepEqual(groupsOf(state).map((group) => group.workspace.name), ["api", "nikol"]);
});

test("an agent is followed by its subagents and then the workers it started, one step further in", () => {
  assert.deepEqual(names(groupsOf(state)[1]), [
    ["Fix the build", 0],
    ["Explore", 1],
    ["Review", 1],
    ["worker", 1],
  ]);
});

test("a worker closes on its own, and an agent with workers that are done can close those", () => {
  const lines = groupsOf(state)[1].lines;
  assert.deepEqual(lines.map((line) => menuOf(line).map((item) => item.id)), [["closeIdle"], [], ["close"], ["close"]]);
});
