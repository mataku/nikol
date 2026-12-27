import assert from "node:assert/strict";
import { test } from "node:test";

import { load, find } from "../nikol-node.js";

const MAIN = new URL("./main.js", import.meta.url);
const { rowsOf, tabNote } = (await load(MAIN)).module;

const tab = (id, name, agents = [], active = false) => ({ id, name, directory: `/src/${name}`, active, agents, session: null });
const state = {
  workspaces: [
    { id: 1, name: "nikol", active: true, tabs: [tab(1, "Claude Code", [{ app: "claude-code", name: "Fix the build", status: "working" }], true), tab(2, "fish")] },
    { id: 2, name: "dotfiles", active: false, tabs: [tab(3, "fish")] },
  ],
};

test("a tab's note is its agent's state, or its folder without one", () => {
  assert.equal(tabNote(state.workspaces[0].tabs[0]), "working: Fix the build");
  assert.equal(tabNote(state.workspaces[0].tabs[1]), "/src/fish");
});

test("workspaces and tabs become a tree whose lines meet", () => {
  assert.deepEqual(
    rowsOf(state).map((r) => [r.title, r.rails, r.branch, r.up, r.down]),
    [
      ["nikol", [], false, false, true],
      ["Claude Code", [true], true, false, true],
      ["fish", [true], false, true, false],
      ["dotfiles", [], false, true, false],
      ["fish", [false], true, false, false],
    ],
  );
});

test("a tab's dot takes its agent's color, and a tab without an agent is pending", () => {
  assert.deepEqual(rowsOf(state).map((r) => r.color), ["fg", "status.inProgress", "status.pending", "dim", "status.pending"]);
});

test("a click on a tab goes to it, and a workspace's row is not a button", async () => {
  const { calls, logs, start, event } = await load(MAIN);
  const tree = start(state);
  assert.deepEqual(tree.children.map((row) => row.type), ["item", "button", "button", "item", "button"]);
  assert.equal(find(tree, "tab:3", "button").children[0].title, "fish");
  event("click", { id: "tab:3" });
  event("click", { id: "tab:1" });
  assert.deepEqual(calls, [["run", "tab.select", { id: 3 }], ["run", "tab.select", { id: 1 }]]);
  assert.deepEqual(logs, []);
});

test("without a workspace nothing is drawn", async () => {
  const { start } = await load(MAIN);
  assert.equal(start({ workspaces: [] }), null);
});
