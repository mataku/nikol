import assert from "node:assert/strict";
import { test } from "node:test";

const { createHome, entriesOf, step } = await import("./main.js");

const element = (type) => (first, options) => ({ type, first, ...options });
function fakeNikol(listed) {
  const runs = [];
  let closed = 0;
  const ui = Object.fromEntries(["column", "row", "text", "dot", "scroll", "spinner", "divider"].map((type) => [type, element(type)]));
  ui.button = (id, children, options) => ({ type: "button", id, children, ...options });
  return {
    runs,
    ui,
    home: "/Users/me",
    listFolder: (path) => (path === "~" ? listed : null),
    closed: () => closed,
    exec: (id, program, args) => runs.push({ id, program, args }),
    popup: { close: () => closed++ },
  };
}

test("entries are sorted by name and keep whether they are folders", () => {
  assert.deepEqual(
    entriesOf([
      { name: "notes.txt", modified: 2, folder: false },
      { name: "Documents", modified: 1, folder: true },
    ]),
    [
      { name: "Documents", folder: true },
      { name: "notes.txt", folder: false },
    ],
  );
});

test("the cursor wraps at both ends", () => {
  assert.equal(step(["a", "b"], "b", 1), "a");
  assert.equal(step(["a", "b"], "a", -1), "b");
  assert.equal(step([], "a", 1), null);
});

test("enter opens the selected entry by its full path and closes the popup once open has ended", () => {
  const nikol = fakeNikol([
    { name: "Documents", modified: 1, folder: true },
    { name: "notes.txt", modified: 2, folder: false },
  ]);
  const home = createHome(nikol);
  home.start();
  home.event("key", { key: "down" });
  home.event("key", { key: "enter" });
  assert.deepEqual(nikol.runs.at(-1), { id: "open", program: "open", args: ["/Users/me/notes.txt"] });
  assert.equal(nikol.closed(), 0);
  home.event("exec", { id: "open", code: 0, stdout: "", stderr: "", error: null });
  assert.equal(nikol.closed(), 1);
});

test("an entry whose name starts with a dash is opened as a file, not as an option", () => {
  const nikol = fakeNikol([{ name: "-a", modified: 1, folder: false }]);
  const home = createHome(nikol);
  home.start();
  home.event("key", { key: "enter" });
  assert.deepEqual(nikol.runs.at(-1), { id: "open", program: "open", args: ["/Users/me/-a"] });
});

test("an open that fails keeps the popup and shows why", () => {
  const nikol = fakeNikol([{ name: "gone.txt", modified: 1, folder: false }]);
  const home = createHome(nikol);
  home.start();
  home.event("key", { key: "enter" });
  home.event("exec", { id: "open", code: 1, stdout: "", stderr: "The file does not exist.\n", error: null });
  assert.equal(nikol.closed(), 0);
  assert.equal(home.model.error, "The file does not exist.");
});

test("a home folder that cannot be read shows an error", () => {
  const home = createHome(fakeNikol(null));
  home.start();
  assert.equal(home.model.error, "Cannot read the home folder");
});
