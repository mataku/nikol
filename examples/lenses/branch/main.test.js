import assert from "node:assert/strict";
import { test } from "node:test";

import { load } from "../nikol-node.js";

const MAIN = new URL("./main.js", import.meta.url);
const { shownTab } = (await load(MAIN)).module;

const STATE = {
  workspaces: [
    { id: 1, active: false, tabs: [{ id: 3, active: true, directory: "/Users/me/src/other", place: "other", branch: "main" }] },
    {
      id: 2,
      active: true,
      tabs: [
        { id: 7, active: false, directory: "/Users/me", place: "me", branch: null },
        { id: 9, active: true, directory: "/Users/me/src/nikol", place: "nikol", branch: "develop" },
      ],
    },
  ],
};

const statusOf = (tree) => tree.children[2];
const create = (params) => ["exec", { id: "create", command: "create", timeout: null, params }];

test("the tab that takes input is the active pane of the workspace on screen", () => {
  assert.equal(shownTab(STATE).id, 9);
  assert.equal(shownTab({}), null);
  assert.equal(shownTab({ workspaces: [{ active: true, tabs: [] }] }), null);
});

test("Enter creates the branch typed in the folder of the tab on screen, and the popup closes when git is done", async () => {
  const { calls, logs, render, event } = await load(MAIN, { place: "popup" });
  assert.deepEqual(statusOf(render(STATE)), { type: "text", text: "In nikol · develop", style: "dim" });
  event("key", { key: "enter" });
  assert.deepEqual(calls, [], "nothing runs without a name");
  event("change", { id: "name", text: " feature/x " });
  event("key", { key: "enter" });
  const waiting = event("key", { key: "enter" });
  assert.deepEqual(calls, [create({ name: "feature/x", dir: "/Users/me/src/nikol" })], "a second Enter waits for the first");
  assert.equal(statusOf(waiting).text, "Creating…");
  event("exec", { command: "create", code: 0, stdout: "", stderr: "Switched to a new branch 'feature/x'\n", error: null });
  assert.deepEqual(calls.at(-1), ["run", "lens.popup.close", {}]);
  assert.deepEqual(logs, []);
});

test("what git says when it fails stays in the popup", async () => {
  const { calls, render, event } = await load(MAIN, { place: "popup" });
  render(STATE);
  event("change", { id: "name", text: "main" });
  event("key", { key: "enter" });
  const failed = event("exec", { command: "create", code: 128, stdout: "", stderr: "fatal: a branch named 'main' already exists\n", error: null });
  assert.deepEqual(statusOf(failed), { type: "text", text: "fatal: a branch named 'main' already exists", color: "status.blocked" });
  assert.equal(calls.length, 1);
  event("key", { key: "enter" });
  const refused = event("exec", { command: "create", error: "invalid-params" });
  assert.equal(statusOf(refused).text, "Nikol refused that name or the tab's folder; the lens's log says which");
  const typed = event("change", { id: "name", text: "other" });
  assert.equal(statusOf(typed).text, "In nikol · develop", "typing again takes the failure away");
  event("key", { key: "enter" });
  const gone = event("exec", { command: "create", error: "no-directory" });
  assert.equal(statusOf(gone).text, "The tab's folder is not on this Mac");
});

test("a tab that has not reported its folder runs nothing", async () => {
  const { calls, render, event } = await load(MAIN, { place: "popup" });
  render(STATE);
  event("change", { id: "name", text: "x" });
  render({ workspaces: [{ active: true, tabs: [{ active: true, directory: "" }] }] });
  const said = event("key", { key: "enter" });
  assert.deepEqual(calls, []);
  assert.equal(statusOf(said).text, "The tab on screen has not said which folder it is in");
});
