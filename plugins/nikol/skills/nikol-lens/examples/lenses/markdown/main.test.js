import assert from "node:assert/strict";
import { test } from "node:test";

import { find, load } from "../nikol-node.js";

const MAIN = new URL("./main.js", import.meta.url);
const { shownDirectory, parseFiles, filterFiles, stepCursor, typedOf, labelOf, rootNote } = (await load(MAIN)).module;

const ran = (command, params) => ["exec", { id: command, command, timeout: null, params }];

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

test("the popup looks in home when no tab knows its directory", async () => {
  const { calls, start } = await load(MAIN, { place: "popup" });
  start({ workspaces: [] });
  assert.deepEqual(calls[0], ran("root", { where: "/Users/me" }));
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

const SHOWN = [["run", "lens.side.show", { props: { file: "/Users/me/src/nikol/docs/lenses/README.md" } }], ["run", "lens.popup.close", {}]];

async function listing() {
  const lens = await load(MAIN, { place: "popup" });
  lens.start(state);
  lens.event("exec", { id: "root", command: "root", code: 0, stdout: "/Users/me/src/nikol\n" });
  lens.event("exec", { id: "list", command: "list", code: 0, stdout: "README.md\0docs/lenses/README.md\0" });
  return lens;
}

test("the popup lists the repository's files and shows the chosen one in the side", async () => {
  const { calls, event } = await listing();
  assert.deepEqual(calls, [ran("root", { where: "/Users/me/src/nikol/docs" }), ran("list", { root: "/Users/me/src/nikol" })]);
  for (const key of ["l", "e", "n"]) event("key", { key });
  event("key", { key: "enter" });
  assert.deepEqual(calls.slice(-2), SHOWN);
});

test("a click on a file shows it in the side", async () => {
  const { calls, logs, render, event } = await listing();
  assert.deepEqual(find(render(), "file:1").children[0].children[0], { type: "text", text: "docs/lenses/README.md", maxLines: 1 });
  event("click", { id: "file:1" });
  assert.deepEqual(calls.slice(-2), SHOWN);
  assert.deepEqual(logs, []);
});

test("the side shows the file it is opened with and keeps it for next time", async () => {
  const files = { "/Users/me/a.md": "# A" };
  const { calls, data, start, event } = await load(MAIN, { place: "side", files });
  start(state);
  const tree = event("open", { props: { file: "/Users/me/a.md" } });
  assert.deepEqual(tree.body, { type: "markdown", id: "/Users/me/a.md", text: "# A" });
  assert.deepEqual(calls.at(-1), ["watchFolder", "/Users/me"]);
  const again = await load(MAIN, { place: "side", files, data });
  assert.equal(again.start(state).body.id, "/Users/me/a.md");
});

test("the side ignores props that are not an absolute path", async () => {
  const { start, event } = await load(MAIN, { place: "side" });
  start(state);
  assert.equal(event("open", { props: { file: "../etc/passwd" } }).type, "text");
});

test("a file that goes away keeps its last text and says so in the header", async () => {
  const files = { "/Users/me/a.md": "# A" };
  const { start, event } = await load(MAIN, { place: "side", files });
  start(state);
  event("open", { props: { file: "/Users/me/a.md" } });
  delete files["/Users/me/a.md"];
  const tree = event("folder", { path: "/Users/me" });
  assert.equal(tree.body.text, "# A");
  assert.equal(tree.header.at(-1).text, "The file is not there.");
  files["/Users/me/a.md"] = "# B";
  assert.equal(event("folder", { path: "/Users/me" }).header.length, 1);
});

test("rootNote gives git's reason with the folder it looked in", () => {
  assert.equal(rootNote({ code: 128, stderr: "fatal: not a git repository (or any of the parent directories): .git\n", error: null }, "~/tmp"), "~/tmp: fatal: not a git repository (or any of the parent directories): .git");
  assert.equal(rootNote({ code: 1, stderr: "", error: null }, "~/tmp"), "~/tmp is not inside a git repository");
  assert.equal(rootNote({ code: null, stderr: "", error: "not-found" }, "~/tmp"), "git was not found in PATH");
  assert.equal(rootNote({ code: null, stderr: "", error: "timeout" }, "~/tmp"), "git did not finish (timeout)");
});

test("a new state alone is not drawn again in the popup, which reads the folder only when it opens", async () => {
  const { calls, render } = await listing();
  const drawn = render();
  assert.equal(render({ workspaces: [{ active: true, tabs: [{ active: true, shown: true, directory: "/elsewhere" }] }] }), drawn);
  assert.equal(calls.length, 2);
});

test("a new state alone is not drawn again in the side", async () => {
  const { start, render, event } = await load(MAIN, { place: "side", files: { "/Users/me/a.md": "# A" } });
  start(state);
  const drawn = event("open", { props: { file: "/Users/me/a.md" } });
  assert.equal(render({ workspaces: [] }), drawn);
});

test("a key the popup does not use keeps the same view", async () => {
  const { render, event } = await listing();
  const drawn = render();
  assert.deepEqual(event("key", { key: "a", cmd: true }), drawn);
});
