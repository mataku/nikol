import assert from "node:assert/strict";
import { test } from "node:test";

const { createMarkdown, shownDirectory, parseFiles, filterFiles, stepCursor, typedOf, labelOf, rootNote } = await import("./main.js");

const element = (type) => (first, options) => ({ type, first, ...options });
function fakeNikol(place, files = {}) {
  const calls = [];
  const ui = Object.fromEntries(["column", "row", "text", "scroll", "divider", "fill"].map((type) => [type, element(type)]));
  ui.button = (id, children, options) => ({ type: "button", id, children, ...options });
  ui.panel = (options) => ({ type: "panel", ...options });
  ui.markdown = (id, text) => ({ type: "markdown", id, text });
  const data = {};
  return {
    calls,
    ui,
    place,
    home: "/Users/me",
    exec: (id, program, args) => calls.push(["exec", id, program, args]),
    side: { show: (props) => calls.push(["side.show", props]) },
    popup: { close: () => calls.push(["popup.close"]) },
    run: (name, args) => calls.push(["run", name, args]),
    readTextFile: (path) => files[path] ?? null,
    watchFolder: (path) => calls.push(["watch", path]),
    data: { read: (path) => data[path] ?? null, write: (path, text) => { data[path] = text; return true; } },
  };
}

const state = {
  workspaces: [
    { active: false, tabs: [{ active: true, shown: false, directory: "/elsewhere" }] },
    { active: true, tabs: [{ active: false, shown: true, directory: "/Users/me/other" }, { active: true, shown: true, directory: "/Users/me/src/nikol/docs" }] },
  ],
};

test("the directory is the active pane's of the active workspace", () => {
  assert.equal(shownDirectory(state), "/Users/me/src/nikol/docs");
  assert.equal(shownDirectory({ workspaces: [] }), null);
});

test("a pane on screen stands in while the active one has no directory yet", () => {
  const waiting = { workspaces: [{ active: true, tabs: [{ active: false, shown: true, directory: "/Users/me/other" }, { active: true, shown: true, directory: null }] }] };
  assert.equal(shownDirectory(waiting), "/Users/me/other");
});

test("the popup looks in home when no tab knows its directory", () => {
  const nikol = fakeNikol("popup");
  createMarkdown(nikol).start({ workspaces: [] });
  assert.ok(nikol.calls[0][3].includes("/Users/me"));
});

test("git's list keeps Markdown files, shallow ones first", () => {
  assert.deepEqual(parseFiles("docs/b.md\0README.md\0src/a.kt\0a/b/c.markdown\0README.md\0"), ["README.md", "docs/b.md", "a/b/c.markdown"]);
});

test("every typed word must appear in the path", () => {
  assert.deepEqual(filterFiles(["docs/lenses/README.md", "README.md", "notes/lenses.md"], "lenses read"), ["docs/lenses/README.md"]);
  assert.deepEqual(filterFiles(["a.md"], ""), ["a.md"]);
});

test("the cursor wraps around", () => {
  assert.equal(stepCursor(0, -1, 3), 2);
  assert.equal(stepCursor(2, 1, 3), 0);
  assert.equal(stepCursor(5, 1, 0), 0);
});

test("only plain characters are typed", () => {
  assert.equal(typedOf({ key: "a" }), "a");
  assert.equal(typedOf({ key: "space" }), " ");
  assert.equal(typedOf({ key: "a", cmd: true }), null);
  assert.equal(typedOf({ key: "down" }), null);
});

test("a path under home is shown from ~", () => {
  assert.equal(labelOf("/Users/me/src/a.md", "/Users/me"), "~/src/a.md");
  assert.equal(labelOf("/tmp/a.md", "/Users/me"), "/tmp/a.md");
});

test("the popup lists the repository's files and shows the chosen one in the side", () => {
  const nikol = fakeNikol("popup");
  const lens = createMarkdown(nikol);
  lens.start(state);
  assert.deepEqual(nikol.calls[0].slice(0, 3), ["exec", "root", "git"]);
  assert.ok(nikol.calls[0][3].includes("/Users/me/src/nikol/docs"));
  lens.event("exec", { id: "root", code: 0, stdout: "/Users/me/src/nikol\n" });
  lens.event("exec", { id: "list", code: 0, stdout: "README.md\0docs/lenses/README.md\0" });
  for (const key of ["m", "o", "d"]) lens.event("key", { key });
  lens.event("key", { key: "enter" });
  assert.deepEqual(nikol.calls.slice(-2), [["side.show", { file: "/Users/me/src/nikol/docs/lenses/README.md" }], ["popup.close"]]);
});

test("the side shows the file it is opened with and keeps it for next time", () => {
  const nikol = fakeNikol("side", { "/Users/me/a.md": "# A" });
  const lens = createMarkdown(nikol);
  lens.start(state);
  lens.event("open", { props: { file: "/Users/me/a.md" } });
  const tree = lens.render();
  assert.deepEqual(tree.body, { type: "markdown", id: "/Users/me/a.md", text: "# A" });
  assert.deepEqual(nikol.calls.at(-1), ["watch", "/Users/me"]);
  const again = createMarkdown(nikol);
  again.start(state);
  assert.equal(again.render().body.id, "/Users/me/a.md");
});

test("the side ignores props that are not an absolute path", () => {
  const nikol = fakeNikol("side");
  const lens = createMarkdown(nikol);
  lens.start(state);
  lens.event("open", { props: { file: "../etc/passwd" } });
  assert.equal(lens.render().type, "text");
});

test("a file that goes away keeps its last text and says so in the header", () => {
  const files = { "/Users/me/a.md": "# A" };
  const nikol = fakeNikol("side", files);
  const lens = createMarkdown(nikol);
  lens.start(state);
  lens.event("open", { props: { file: "/Users/me/a.md" } });
  delete files["/Users/me/a.md"];
  lens.event("folder", { path: "/Users/me" });
  const tree = lens.render();
  assert.equal(tree.body.text, "# A");
  assert.equal(tree.header.at(-1).first, "The file is not there.");
  files["/Users/me/a.md"] = "# B";
  lens.event("folder", { path: "/Users/me" });
  assert.equal(lens.render().header.length, 1);
});

test("rootNote gives git's reason with the folder it looked in", () => {
  assert.equal(rootNote({ code: 128, stderr: "fatal: not a git repository (or any of the parent directories): .git\n", error: null }, "~/tmp"), "~/tmp: fatal: not a git repository (or any of the parent directories): .git");
  assert.equal(rootNote({ code: 1, stderr: "", error: null }, "~/tmp"), "~/tmp is not inside a git repository");
  assert.equal(rootNote({ code: null, stderr: "", error: "not-found" }, "~/tmp"), "git was not found in PATH");
  assert.equal(rootNote({ code: null, stderr: "", error: "timeout" }, "~/tmp"), "git did not finish (timeout)");
});
