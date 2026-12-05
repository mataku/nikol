import assert from "node:assert/strict";
import { test } from "node:test";

globalThis.nikol = { register: () => {}, ui: {} };
const { branchOf, gitFolderOf, shortcutsOf } = await import("./main.js");

test("HEAD names the branch, or the commit when none is checked out", () => {
  assert.equal(branchOf("ref: refs/heads/feature/header-footer\n"), "feature/header-footer");
  assert.equal(branchOf("6ce60aa0d5f4c1c7c3e4b1a2f9e8d7c6b5a4f3e2\n"), "6ce60aa");
  assert.equal(branchOf(null), null);
  assert.equal(branchOf("garbage"), null);
});

const files = {
  "/home/src/nikol/.git/HEAD": "ref: refs/heads/develop\n",
  "/home/src/nikol/.claude/worktrees/x/.git": "gitdir: /home/src/nikol/.git/worktrees/x\n",
  "/home/src/rel/.git": "gitdir: ../real/.git/worktrees/rel\n",
};
const read = (path) => files[path] ?? null;

test("the git folder is found from a folder inside the repository", () => {
  assert.equal(gitFolderOf("/home/src/nikol/src/main", read), "/home/src/nikol/.git");
  assert.equal(gitFolderOf("/home/src/nikol/", read), "/home/src/nikol/.git");
});

test("a git worktree's .git file points at its own git folder", () => {
  assert.equal(gitFolderOf("/home/src/nikol/.claude/worktrees/x/docs", read), "/home/src/nikol/.git/worktrees/x");
  assert.equal(gitFolderOf("/home/src/rel", read), "/home/src/rel/../real/.git/worktrees/rel");
});

test("outside a repository there is no git folder", () => {
  assert.equal(gitFolderOf("/home/notes", read), null);
  assert.equal(gitFolderOf("", read), null);
});

test("shortcuts come in their order with the keys set now, and one without a key is left out", () => {
  const keys = [
    { command: "app.settings.open", description: "Settings", key: "⌘," },
    { command: "tab.create", description: "New tab", key: null },
    { command: "workspace.next", description: "Next workspace", key: "⌥⌘]" },
    { command: "app.shortcuts.toggle", description: "Show shortcuts", key: "⌘K" },
  ];
  assert.deepEqual(shortcutsOf(keys), [
    { command: "app.shortcuts.toggle", key: "⌘K", label: "Shortcuts" },
    { command: "workspace.next", key: "⌥⌘]", label: "Next workspace" },
    { command: "app.settings.open", key: "⌘,", label: "Settings" },
  ]);
  assert.deepEqual(shortcutsOf(undefined), []);
});
