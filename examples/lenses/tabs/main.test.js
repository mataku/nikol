import assert from "node:assert/strict";
import { test } from "node:test";

const { createTabs, itemsOf } = await import("./main.js");

const STATE = {
  workspaces: [
    { id: 1, name: "nikol", tabs: [{ id: 3, name: "Claude Code", place: "nikol", branch: "develop" }, { id: 4, name: "fish", place: null, branch: null }] },
    { id: 2, name: "dotfiles", tabs: [{ id: 9, name: "nvim", place: "nikol/.claude/worktrees/fix", branch: null }] },
  ],
};

test("each tab becomes an item named after it, found by its workspace and its place too", () => {
  assert.deepEqual(itemsOf(STATE), [
    { id: 3, title: "Claude Code", note: "nikol · develop", detail: "nikol", keywords: ["nikol", "nikol"] },
    { id: 4, title: "fish", note: null, detail: "nikol", keywords: ["nikol", ""] },
    { id: 9, title: "nvim", note: "nikol/.claude/worktrees/fix", detail: "dotfiles", keywords: ["dotfiles", "nikol/.claude/worktrees/fix"] },
  ]);
  assert.deepEqual(itemsOf({}), []);
});

test("the tab the list gives is selected and the popup closes", () => {
  const calls = [];
  const list = { items: [], event: (name) => (name === "key" ? { id: 9 } : null), view: () => "list" };
  const nikol = { chooser: () => list, run: (name, args) => calls.push([name, args]), popup: { close: () => calls.push(["close"]) }, ui: { column: (children) => children } };
  const lens = createTabs(nikol);
  assert.deepEqual(lens.render(STATE), ["list"]);
  assert.equal(list.items.length, 3);
  list.items = [];
  lens.render(STATE);
  assert.equal(list.items.length, 0, "the same state does not set the items again");
  lens.render({ ...STATE });
  assert.equal(list.items.length, 3);
  lens.event("change", {});
  assert.deepEqual(calls, []);
  lens.event("key", { key: "enter" });
  assert.deepEqual(calls, [["tab.select", { id: 9 }], ["close"]]);
});
