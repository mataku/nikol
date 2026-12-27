import assert from "node:assert/strict";
import { test } from "node:test";

import { load } from "../nikol-node.js";

const MAIN = new URL("./main.js", import.meta.url);
const { itemsOf } = (await load(MAIN)).module;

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

test("typing filters the tabs, and Return goes to the selected one and closes the popup", async () => {
  const { calls, render, event } = await load(MAIN, { place: "popup" });
  const rows = (tree) => tree.children[0].children.find((part) => part.type === "scroll").children;
  assert.equal(rows(render(STATE)).length, 3);
  assert.equal(rows(event("change", { id: "chooser:query", text: "nvim" })).length, 1);
  assert.deepEqual(calls, []);
  event("key", { key: "enter" });
  assert.deepEqual(calls, [["run", "tab.select", { id: 9 }], ["run", "lens.popup.close", {}]]);
});

test("a click on a row goes to its tab", async () => {
  const { calls, render, event } = await load(MAIN, { place: "popup" });
  const row = render(STATE).children[0].children.find((part) => part.type === "scroll").children[1];
  event("click", { id: row.id });
  assert.deepEqual(calls, [["run", "tab.select", { id: 4 }], ["run", "lens.popup.close", {}]]);
});
