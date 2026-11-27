import assert from "node:assert/strict";
import { test } from "node:test";

globalThis.nikol = { register: () => {}, ui: {} };
const { rowsOf, tabNote } = await import("./main.js");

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
