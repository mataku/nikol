import assert from "node:assert/strict";
import { test } from "node:test";

import { load, find } from "../nikol-node.js";

const MAIN = new URL("./main.js", import.meta.url);
const { branchOf, gitFolderOf, shortcutsOf } = (await load(MAIN)).module;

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

const stateIn = (directory) => ({
  workspaces: [{ id: 1, name: "nikol", active: true, tabs: [{ id: 1, name: "fish", active: true, directory }] }],
  keys: [
    { command: "app.settings.open", description: "Settings", key: "⌘," },
    { command: "tab.create", description: "New tab", key: "⌘T" },
  ],
});
const texts = (tree) => (tree.type === "text" ? [tree.text] : (tree.children ?? []).flatMap(texts));

test("a click on a shortcut runs its command", async () => {
  const { calls, logs, start, event } = await load(MAIN, { place: "footer", files });
  const tree = start(stateIn("/home/notes"));
  assert.deepEqual(texts(tree), ["⌘T", "New tab", "⌘,", "Settings"]);
  assert.equal(find(tree, "tab.create", "button").tooltip, "New tab");
  event("click", { id: "app.settings.open" });
  event("click", { id: "tab.create" });
  assert.deepEqual(calls, [["run", "app.settings.open", {}], ["run", "tab.create", {}]]);
  assert.deepEqual(logs, []);
});

test("the branch of the shown tab's folder is shown and read again when its git folder changes", async () => {
  const changing = { ...files };
  const { calls, start, event } = await load(MAIN, { place: "footer", files: changing });
  assert.deepEqual(texts(start(stateIn("/home/src/nikol/src/main"))).slice(0, 1), ["develop"]);
  assert.deepEqual(calls, [["watchFolder", "/home/src/nikol/.git"]]);
  changing["/home/src/nikol/.git/HEAD"] = "ref: refs/heads/feature/footer\n";
  assert.deepEqual(texts(event("folder", { path: "/home/src/nikol/.git" })).slice(0, 1), ["feature/footer"]);
});

test("a state with the same folder and keys is not drawn again and reads no file", async () => {
  const { calls, start, render } = await load(MAIN, { place: "footer", files });
  const state = stateIn("/home/src/nikol/src/main");
  const drawn = start(state);
  const renamed = { ...state, workspaces: [{ ...state.workspaces[0], name: "other", tabs: [{ ...state.workspaces[0].tabs[0], name: "vim" }] }] };
  assert.equal(render(renamed), drawn);
  assert.equal(calls.length, 1);
});

test("a tab that moves to another repository shows its branch and watches its git folder", async () => {
  const { calls, start, render } = await load(MAIN, { place: "footer", files: { ...files, "/home/src/nikol/.git/worktrees/x/HEAD": "ref: refs/heads/fix\n" } });
  const drawn = start(stateIn("/home/src/nikol/src/main"));
  const moved = render(stateIn("/home/src/nikol/.claude/worktrees/x/docs"));
  assert.notEqual(moved, drawn);
  assert.deepEqual(texts(moved).slice(0, 1), ["fix"]);
  assert.deepEqual(calls, [["watchFolder", "/home/src/nikol/.git"], ["unwatchFolder", "/home/src/nikol/.git"], ["watchFolder", "/home/src/nikol/.git/worktrees/x"]]);
});

test("a key set anew is drawn", async () => {
  const { start, render } = await load(MAIN, { place: "footer", files });
  const state = stateIn("/home/notes");
  start(state);
  const rebound = render({ ...state, keys: [{ command: "tab.create", description: "New tab", key: "⌃T" }] });
  assert.deepEqual(texts(rebound), ["⌃T", "New tab"]);
});
