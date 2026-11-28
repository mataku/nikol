import assert from "node:assert/strict";
import { test } from "node:test";

const { createHome, parseEntries, step } = await import("./main.js");

const element = (type) => (first, options) => ({ type, first, ...options });
function fakeNikol() {
  const runs = [];
  let closed = 0;
  const ui = Object.fromEntries(["column", "row", "text", "dot", "scroll", "spinner", "divider"].map((type) => [type, element(type)]));
  ui.button = (id, children, options) => ({ type: "button", id, children, ...options });
  return { runs, ui, closed: () => closed, exec: (id, program, args) => runs.push({ id, program, args }), popup: { close: () => closed++ } };
}

test("entries are read from ls with folders marked", () => {
  assert.deepEqual(parseEntries("Documents/\n.zshrc\n\n"), [{ name: "Documents", folder: true }, { name: ".zshrc", folder: false }]);
});

test("the cursor wraps at both ends", () => {
  assert.equal(step(["a", "b"], "b", 1), "a");
  assert.equal(step(["a", "b"], "a", -1), "b");
  assert.equal(step([], "a", 1), null);
});

test("enter opens the selected entry and closes the popup once open has ended", () => {
  const nikol = fakeNikol();
  const home = createHome(nikol);
  home.start();
  assert.deepEqual(nikol.runs[0], { id: "list", program: "ls", args: ["-1Ap"] });
  home.event("exec", { id: "list", code: 0, stdout: "Documents/\nnotes.txt\n", stderr: "", error: null });
  home.event("key", { key: "down" });
  home.event("key", { key: "enter" });
  assert.deepEqual(nikol.runs.at(-1), { id: "open", program: "open", args: ["notes.txt"] });
  assert.equal(nikol.closed(), 0);
  home.event("exec", { id: "open", code: 0, stdout: "", stderr: "", error: null });
  assert.equal(nikol.closed(), 1);
});

test("an open that fails keeps the popup and shows why", () => {
  const nikol = fakeNikol();
  const home = createHome(nikol);
  home.start();
  home.event("exec", { id: "list", code: 0, stdout: "gone.txt\n", stderr: "", error: null });
  home.event("key", { key: "enter" });
  home.event("exec", { id: "open", code: 1, stdout: "", stderr: "The file does not exist.\n", error: null });
  assert.equal(nikol.closed(), 0);
  assert.equal(home.model.error, "The file does not exist.");
});

test("a failed ls shows its error", () => {
  const home = createHome(fakeNikol());
  home.start();
  home.event("exec", { id: "list", code: null, stdout: "", stderr: "", error: "not-found" });
  assert.equal(home.model.error, "not-found");
});
