import assert from "node:assert/strict";
import { test } from "node:test";

const { createBranch, shownTab } = await import("./main.js");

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

function fakeNikol() {
  const calls = [];
  const element = (type) => (first, options) => ({ type, first, ...options });
  const ui = { column: element("column"), text: element("text"), divider: element("divider"), textField: (id, value, options) => ({ type: "textField", id, ...options }) };
  return { calls, ui, exec: (command, params) => calls.push(["exec", command, params]), popup: { close: () => calls.push(["close"]) } };
}

const statusOf = (lens) => lens.render(STATE).first[2];

test("the tab that takes input is the active pane of the workspace on screen", () => {
  assert.equal(shownTab(STATE).id, 9);
  assert.equal(shownTab({}), null);
  assert.equal(shownTab({ workspaces: [{ active: true, tabs: [] }] }), null);
});

test("Enter creates the branch typed in the folder of the tab on screen, and the popup closes when git is done", () => {
  const nikol = fakeNikol();
  const lens = createBranch(nikol);
  assert.equal(statusOf(lens).first, "In nikol · develop");
  lens.event("key", { key: "enter" }, STATE);
  assert.deepEqual(nikol.calls, [], "nothing runs without a name");
  lens.event("change", { id: "name", text: " feature/x " }, STATE);
  lens.event("key", { key: "enter" }, STATE);
  lens.event("key", { key: "enter" }, STATE);
  assert.deepEqual(nikol.calls, [["exec", "create", { name: "feature/x", dir: "/Users/me/src/nikol" }]], "a second Enter waits for the first");
  assert.equal(statusOf(lens).first, "Creating…");
  lens.event("exec", { command: "create", code: 0, stdout: "", stderr: "Switched to a new branch 'feature/x'\n", error: null }, STATE);
  assert.deepEqual(nikol.calls.at(-1), ["close"]);
});

test("what git says when it fails stays in the popup", () => {
  const nikol = fakeNikol();
  const lens = createBranch(nikol);
  lens.event("change", { id: "name", text: "main" }, STATE);
  lens.event("key", { key: "enter" }, STATE);
  lens.event("exec", { command: "create", code: 128, stdout: "", stderr: "fatal: a branch named 'main' already exists\n", error: null }, STATE);
  assert.equal(statusOf(lens).first, "fatal: a branch named 'main' already exists");
  assert.equal(nikol.calls.length, 1);
  lens.event("key", { key: "enter" }, STATE);
  lens.event("exec", { command: "create", error: "invalid-params" }, STATE);
  assert.equal(statusOf(lens).first, "Nikol refused that name or the tab's folder; the lens's log says which");
  lens.event("change", { id: "name", text: "other" }, STATE);
  assert.equal(statusOf(lens).first, "In nikol · develop", "typing again takes the failure away");
  lens.event("key", { key: "enter" }, STATE);
  lens.event("exec", { command: "create", error: "no-directory" }, STATE);
  assert.equal(statusOf(lens).first, "The tab's folder is not on this Mac");
});

test("a tab that has not reported its folder runs nothing", () => {
  const nikol = fakeNikol();
  const lens = createBranch(nikol);
  lens.event("change", { id: "name", text: "x" }, STATE);
  lens.event("key", { key: "enter" }, { workspaces: [{ active: true, tabs: [{ active: true, directory: "" }] }] });
  assert.deepEqual(nikol.calls, []);
});
