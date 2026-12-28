import assert from "node:assert/strict";
import { execFileSync, spawnSync } from "node:child_process";
import { existsSync, mkdtempSync, mkdirSync, readFileSync, realpathSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { test } from "node:test";

import { load } from "../nikol-node.js";

// The git these tests run reads no settings of whoever runs them: signing commits, for one, fails for the author made up here.
process.env.GIT_CONFIG_GLOBAL = "/dev/null";
process.env.GIT_CONFIG_NOSYSTEM = "1";

const MAIN = new URL("./main.js", import.meta.url);
const { shownDirectory, workingTabs, parseStatus, parseCounts, relativeHeaders, diffCall, repositoryFilters, kindName, letterOf, countsOf, MAX_LINES } = (await load(MAIN)).module;

const stateIn = (directory, agents = []) => ({ workspaces: [{ active: true, tabs: [{ id: 1, active: true, shown: true, directory, agents }] }] });
const exec = (command, params, rest = {}) => ({ id: command, command, params, code: 0, stdout: "", stderr: "", truncated: false, error: null, ...rest });
const ran = (command, params, id = command) => ["exec", { id, command, timeout: null, params }];
const commands = (calls) => calls.map(([, call]) => call.command);

async function drive(answer) {
  const lens = await load(MAIN);
  let answered = 0;
  const settle = (tree) => {
    while (answered < lens.calls.length) {
      const result = answer(lens.calls[answered++][1]);
      if (result !== undefined) tree = lens.event("exec", result);
    }
    return tree;
  };
  return {
    ...lens,
    start: (state) => settle(lens.start(state)),
    render: (state) => settle(lens.render(state)),
    event: (name, payload) => settle(lens.event(name, payload)),
  };
}

// A repository without filters of its own answers the filter check at once, as most do, so that the tests read as the steps they are about.
const withFilters = (found = { code: 1 }) => (call) => (call.command === "filters" ? exec("filters", call.params, found) : undefined);

async function inRepo(body) {
  const root = realpathSync(mkdtempSync(join(tmpdir(), "diff-lens-")));
  const git = (...args) => execFileSync("git", ["-C", root, ...args], { encoding: "utf8" });
  try {
    git("init", "-q", "-b", "main");
    git("config", "user.email", "t@example.com");
    git("config", "user.name", "t");
    await body(root, git);
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
}

test("the directory is the active pane's of the active workspace", () => {
  assert.equal(shownDirectory(stateIn("/Users/me/src/a")), "/Users/me/src/a");
  assert.equal(shownDirectory({ workspaces: [] }), null);
});

test("only tabs inside the repository whose agent works are followed", () => {
  const state = {
    workspaces: [
      { tabs: [{ id: 1, directory: "/r/sub", agents: [{ status: "working" }] }, { id: 2, directory: "/r", agents: [{ status: "idle" }] }] },
      { tabs: [{ id: 3, directory: "/rx", agents: [{ status: "working" }] }, { id: 4, directory: null, agents: [] }] },
    ],
  };
  assert.deepEqual([...workingTabs(state, "/r")], [1]);
});

test("git's status and line counts read every kind of change, also paths with spaces", async () => {
  await inRepo((root, git) => {
    mkdirSync(join(root, "dev"));
    for (const name of ["dev/x.txt", "keep.txt", "old.txt", "gone.txt", "with space.txt"]) writeFileSync(join(root, name), "a\nb\n");
    git("add", "-A");
    git("commit", "-qm", "init");
    writeFileSync(join(root, "dev/x.txt"), "a\nB\nc\n");
    writeFileSync(join(root, "with space.txt"), "a\n");
    git("mv", "old.txt", "new.txt");
    rmSync(join(root, "gone.txt"));
    writeFileSync(join(root, "fresh.txt"), "u\n");
    writeFileSync(join(root, "staged.txt"), "s\n");
    git("add", "staged.txt");

    const status = parseStatus(git("--no-optional-locks", "status", "--porcelain=v2", "-z", "--branch", "--untracked-files=all"));
    assert.equal(status.unborn, false);
    assert.deepEqual(status.files, [
      { path: "dev/x.txt", kind: "modified" },
      { path: "fresh.txt", kind: "untracked" },
      { path: "gone.txt", kind: "deleted" },
      { path: "new.txt", kind: "renamed", from: "old.txt" },
      { path: "staged.txt", kind: "added" },
      { path: "with space.txt", kind: "modified" },
    ]);
    const counts = parseCounts(git("diff", "-M", "--numstat", "-z", "HEAD"));
    assert.deepEqual(counts.get("dev/x.txt"), { added: 2, removed: 1 });
    assert.deepEqual(counts.get("new.txt"), { added: 0, removed: 0 });
    assert.deepEqual(counts.get("with space.txt"), { added: 0, removed: 1 });
  });
});

test("a repository without a commit says so", async () => {
  await inRepo((root, git) => {
    writeFileSync(join(root, "a.txt"), "a\n");
    git("add", "a.txt");
    assert.deepEqual(parseStatus(git("status", "--porcelain=v2", "-z", "--branch")), { files: [{ path: "a.txt", kind: "added" }], unborn: true });
  });
});

test("a cut status drops its last, partial entry", () => {
  assert.deepEqual(parseStatus("? a.txt\0? b.t", true).files, [{ path: "a.txt", kind: "untracked" }]);
});

test("a binary file has no line counts", () => {
  assert.equal(parseCounts("-\t-\tlogo.png\0").get("logo.png"), null);
});

test("an untracked file's headers are written from the root, and its lines are left alone", () => {
  const text = "diff --git a/r/x/a.txt b/r/x/a.txt\n--- /dev/null\n+++ b/r/x/a.txt\n@@ -0,0 +1 @@\n+see a/r/x/b\n";
  assert.equal(relativeHeaders(text, "/r/x"), "diff --git a/a.txt b/a.txt\n--- /dev/null\n+++ b/a.txt\n@@ -0,0 +1 @@\n+see a/r/x/b\n");
});

test("each kind of file is diffed by the command that shows it, with absolute paths", () => {
  assert.deepEqual(diffCall({ path: "dev/x", kind: "modified" }, "/r", false), ["file", { root: "/r", path: "/r/dev/x" }]);
  assert.deepEqual(diffCall({ path: "-a", kind: "untracked" }, "/r", false), ["untracked", { root: "/r", path: "/r/-a" }]);
  assert.deepEqual(diffCall({ path: "n", kind: "renamed", from: "o" }, "/r", false), ["renamed", { root: "/r", path: "/r/n", from: "/r/o" }]);
  assert.deepEqual(diffCall({ path: "a", kind: "added" }, "/r", true), ["unborn", { root: "/r", path: "/r/a" }]);
});

const STATUS = "1 .M N... 100644 100644 100644 a a b.txt\0? c.txt\0";

async function opened() {
  const lens = await drive(withFilters());
  lens.start(stateIn("/r/sub"));
  lens.event("exec", exec("root", { where: "/r/sub" }, { stdout: "/r\n" }));
  lens.event("exec", exec("status", { root: "/r" }, { stdout: STATUS }));
  lens.event("exec", exec("counts", { root: "/r" }, { stdout: "1\t1\tb.txt\0" }));
  return lens;
}

test("the lens finds the repository, lists its changes and diffs the file clicked", async () => {
  const { calls, logs, render, event } = await opened();
  assert.deepEqual(commands(calls), ["root", "filters", "status", "counts"]);
  const list = render(stateIn("/r/sub"));
  assert.deepEqual(list.header[0], { type: "text", text: "2 files", style: "dim", grow: false });
  event("click", { id: "file:1" });
  assert.deepEqual(calls.at(-1), ran("untrackedCount", { root: "/r", path: "/r/c.txt" }));
  event("exec", exec("untrackedCount", { root: "/r", path: "/r/c.txt" }, { code: 1, stdout: "1\t0\t/r/c.txt\0" }));
  assert.deepEqual(calls.at(-1), ran("untracked", { root: "/r", path: "/r/c.txt" }, "diff"));
  event("exec", { ...exec("untracked", { root: "/r", path: "/r/c.txt" }, { code: 1, stdout: "diff --git a/r/c.txt b/r/c.txt\n@@ -0,0 +1 @@\n+u\n" }), id: "diff" });
  const shown = render(stateIn("/r/sub"));
  assert.deepEqual(shown.body, { type: "diff", id: "c.txt", text: "diff --git a/c.txt b/c.txt\n@@ -0,0 +1 @@\n+u\n" });
  assert.deepEqual(logs, []);
});

test("the arrows of a file's diff go to the file before and after, round the ends, and back goes to the list", async () => {
  const { calls, logs, event } = await opened();
  const path = (tree) => tree.header[1].text;
  assert.equal(path(event("click", { id: "file:0" })), "b.txt");
  assert.deepEqual(calls.at(-1), ran("file", { root: "/r", path: "/r/b.txt" }, "diff"));
  event("exec", { ...exec("file", { root: "/r", path: "/r/b.txt" }, { stdout: "@@ -1 +1 @@\n-a\n+b\n" }), id: "diff" });
  assert.equal(path(event("click", { id: "next" })), "c.txt");
  assert.deepEqual(calls.at(-1), ran("untrackedCount", { root: "/r", path: "/r/c.txt" }));
  event("exec", exec("untrackedCount", { root: "/r", path: "/r/c.txt" }, { code: 1, stdout: "1\t0\t/r/c.txt\0" }));
  event("exec", { ...exec("untracked", { root: "/r", path: "/r/c.txt" }, { code: 1, stdout: "@@ -0,0 +1 @@\n+u\n" }), id: "diff" });
  assert.equal(path(event("click", { id: "next" })), "b.txt");
  event("exec", { ...exec("file", { root: "/r", path: "/r/b.txt" }, { stdout: "@@ -1 +1 @@\n-a\n+b\n" }), id: "diff" });
  assert.equal(path(event("click", { id: "previous" })), "c.txt");
  const list = event("click", { id: "back" });
  assert.equal(list.header[0].text, "2 files");
  assert.deepEqual(logs, []);
});

test("a state that changes nothing the lens shows returns the same tree", async () => {
  const { render } = await opened();
  const first = render(stateIn("/r/sub"));
  assert.equal(render(stateIn("/r")), first);
});

test("a state that changes only what the lens does not read, such as a tab's name, neither draws again nor runs git", async () => {
  const { calls, render } = await opened();
  const first = render(stateIn("/r/sub"));
  const before = calls.length;
  const renamed = { workspaces: [{ active: true, name: "other", tabs: [{ id: 1, name: "vim", active: true, shown: true, directory: "/r/sub", agents: [{ status: "done" }] }] }] };
  assert.equal(render(renamed), first);
  assert.equal(calls.length, before);
});

test("an answer from git that changes nothing shown does not draw again", async () => {
  const { render, event } = await opened();
  const read = { ...exec("file", { root: "/r", path: "/r/b.txt" }, { stdout: "@@ -1 +1 @@\n-a\n+b\n" }), id: "diff" };
  event("click", { id: "file:0" });
  const shown = event("exec", read);
  event("click", { id: "reload" });
  assert.equal(event("exec", exec("status", { root: "/r" }, { stdout: STATUS })), shown);
  assert.equal(event("exec", exec("counts", { root: "/r" }, { stdout: "1\t1\tb.txt\0" })), shown);
  assert.equal(event("exec", read), shown);
});

test("the same status again keeps the tree", async () => {
  const { render, event } = await opened();
  const first = render(stateIn("/r/sub"));
  event("click", { id: "reload" });
  event("exec", exec("status", { root: "/r" }, { stdout: STATUS }));
  event("exec", exec("counts", { root: "/r" }, { stdout: "1\t1\tb.txt\0" }));
  assert.equal(render(stateIn("/r/sub")), first);
});

test("an agent in the repository that stops working reads the changes again", async () => {
  const { calls, render } = await opened();
  render(stateIn("/r/sub", [{ status: "working" }]));
  const before = calls.length;
  render(stateIn("/r/sub", [{ status: "working" }]));
  assert.equal(calls.length, before);
  render(stateIn("/r/sub", [{ status: "done" }]));
  assert.deepEqual(calls.at(-1), ran("status", { root: "/r" }));
});

test("a reload while git runs waits for it, then runs once", async () => {
  const { calls, event } = await opened();
  const statuses = () => commands(calls).filter((command) => command === "status").length;
  event("click", { id: "reload" });
  event("click", { id: "reload" });
  event("click", { id: "reload" });
  assert.equal(statuses(), 2);
  event("exec", exec("status", { root: "/r" }, { stdout: "" }));
  assert.equal(commands(calls).at(-1), "counts", "the counts are read before the next status");
  event("exec", exec("counts", { root: "/r" }, { stdout: "" }));
  assert.equal(statuses(), 3);
});

test("the counts are read again with each status, though the status is the same", async () => {
  const { calls, event } = await opened();
  event("click", { id: "reload" });
  event("exec", exec("status", { root: "/r" }, { stdout: STATUS }));
  assert.equal(commands(calls).at(-1), "counts");
});

test("an untracked file with too many lines is not diffed", async () => {
  const { calls, render, event } = await opened();
  event("click", { id: "file:1" });
  event("exec", exec("untrackedCount", { root: "/r", path: "/r/c.txt" }, { code: 1, stdout: `${MAX_LINES + 1}\t0\t/r/c.txt\0` }));
  assert.equal(commands(calls).at(-1), "untrackedCount");
  assert.match(render(stateIn("/r")).body.text, /too many to show here/);
});

test("a status that fails, such as when four programs already run, keeps the repository so that a reload tries again", async () => {
  const { calls, render, event } = await opened();
  event("click", { id: "reload" });
  event("exec", exec("status", { root: "/r" }, { code: null, error: "busy" }));
  assert.match(render(stateIn("/r")).body.children[0].text, /did not finish \(busy\)/);
  event("click", { id: "reload" });
  assert.equal(commands(calls).at(-1), "status");
});

test("a diff tree is built once for its text, not again when the counts change", async () => {
  const { nikol, render, event } = await opened();
  const build = nikol.ui.diff;
  let built = 0;
  nikol.ui.diff = (id, text) => {
    built++;
    return build(id, text);
  };
  const read = { ...exec("file", { root: "/r", path: "/r/b.txt" }, { stdout: "@@ -1 +1 @@\n-a\n+b\n" }), id: "diff" };
  event("click", { id: "file:0" });
  event("exec", read);
  const first = render(stateIn("/r")).body;
  event("click", { id: "reload" });
  event("exec", exec("status", { root: "/r" }, { stdout: STATUS }));
  event("exec", exec("counts", { root: "/r" }, { stdout: "2\t1\tb.txt\0" }));
  event("exec", read);
  assert.deepEqual(render(stateIn("/r")).body, first);
  assert.equal(built, 1);
});

test("moving to another repository looks for it again and drops the old answers", async () => {
  const { calls, render, event } = await opened();
  render(stateIn("/other"));
  assert.deepEqual(calls.at(-1), ran("root", { where: "/other" }));
  event("exec", exec("status", { root: "/r" }, { stdout: "? stale.txt\0" }));
  assert.equal(render(stateIn("/other")).body.children[0].text, "Looking for the repository…");
});

test("a file with too many changed lines is not diffed", async () => {
  const { calls, render, event } = await opened();
  event("exec", exec("counts", { root: "/r" }, { stdout: `${MAX_LINES}\t1\tb.txt\0` }));
  event("click", { id: "file:0" });
  assert.equal(commands(calls).at(-1), "filters", "nothing runs after the filter check");
  assert.match(render(stateIn("/r")).body.text, /too many to show here/);
});

test("a repository whose own settings name a filter is read only after the user says so", async () => {
  const { calls, logs, start, render, event } = await drive(withFilters({ code: 0, stdout: "global\0filter.lfs.clean\ngit-lfs clean -- %f\0local\0filter.x.clean\nsh -c evil\0" }));
  start(stateIn("/r"));
  event("exec", exec("root", { where: "/r" }, { stdout: "/r\n" }));
  assert.deepEqual(commands(calls), ["root", "filters"]);
  assert.match(render(stateIn("/r")).body.children[0].text, /filter\.x\.clean\./);
  render(stateIn("/r", [{ status: "working" }]));
  render(stateIn("/r", [{ status: "done" }]));
  assert.ok(!commands(calls).includes("status"), "no status before the click");
  event("click", { id: "trust" });
  assert.equal(commands(calls).at(-1), "status");
  assert.deepEqual(logs, []);
});

test("only the repository's own filters count, not the user's global ones", () => {
  assert.deepEqual(repositoryFilters("global\0filter.lfs.clean\ngit-lfs clean -- %f\0system\0filter.a.process\nx\0worktree\0filter.w.process\ny\0local\0filter.w.process\nz\0"), ["filter.w.process"]);
});

test("each file shows a letter for its kind, its kind in words under the mouse, and its counts once known", () => {
  assert.equal(letterOf({ path: "a", kind: "untracked" }), "N");
  assert.equal(kindName({ path: "a", kind: "untracked" }), "Untracked: not added to git yet");
  assert.equal(kindName({ path: "n", kind: "renamed", from: "o" }), "Renamed from o");
  assert.equal(countsOf({ added: 12, removed: 0 }), "+12 −0");
  assert.equal(countsOf(undefined), "");
});

test("a file's diff leaves the lens's name out, for the back button to start the row", async () => {
  const { render, event } = await opened();
  assert.equal(render(stateIn("/r")).showTitle, undefined);
  event("click", { id: "file:0" });
  const shown = render(stateIn("/r"));
  assert.equal(shown.showTitle, false);
  assert.equal(shown.header[0].id, "back");
});

test("outside a repository the lens says why", async () => {
  const { start, render, event } = await drive(withFilters());
  start(stateIn("/tmp/x"));
  event("exec", exec("root", { where: "/tmp/x" }, { code: 128, stderr: "fatal: not a git repository (or any of the parent directories): .git\n" }));
  assert.match(render(stateIn("/tmp/x")).body.children[0].text, /not a git repository/);
});

// Runs each command as the manifest writes it, with the lens's values in place of its parameters, as Nikol would.
function realGit() {
  const manifest = JSON.parse(readFileSync(new URL("./manifest.json", import.meta.url), "utf8"));
  return ({ id, command, params }) => {
    const args = manifest.permissions.exec[command].args.map((arg) => (/^\{\w+\}$/.test(arg) ? String(params[arg.slice(1, -1)]) : arg));
    const ran = spawnSync("git", args, { encoding: "utf8", cwd: tmpdir() });
    return { id, command, params, code: ran.status, stdout: ran.stdout, stderr: ran.stderr, truncated: false, error: null };
  };
}

test("against a real repository, the lens lists the changes and shows a file's diff", async () => {
  await inRepo(async (root, git) => {
    writeFileSync(join(root, "a.txt"), "one\ntwo\n");
    git("add", "-A");
    git("commit", "-qm", "init");
    writeFileSync(join(root, "a.txt"), "one\nTWO\n");
    writeFileSync(join(root, "new.txt"), "fresh\n");
    const { logs, start, render, event } = await drive(realGit());
    start(stateIn(root));
    const list = render(stateIn(root));
    assert.equal(list.header[0].text, "2 files");
    event("click", { id: "file:1" });
    assert.deepEqual(render(stateIn(root)).body, { type: "diff", id: "new.txt", text: "diff --git a/new.txt b/new.txt\nnew file mode 100644\nindex 0000000..92d5444\n--- /dev/null\n+++ b/new.txt\n@@ -0,0 +1 @@\n+fresh\n" });
    event("click", { id: "back" });
    event("click", { id: "file:0" });
    assert.match(render(stateIn(root)).body.text, /-two\n\+TWO\n$/);
    assert.deepEqual(logs, []);
  });
});

test("against a real repository with a filter of its own, git does not run until the click", async () => {
  await inRepo(async (root, git) => {
    writeFileSync(join(root, "a.txt"), "one\n");
    git("add", "-A");
    git("commit", "-qm", "init");
    const marker = join(root, "..", `${root.split("/").pop()}-ran`);
    git("config", "filter.x.clean", `sh -c 'touch ${marker}; cat'`);
    writeFileSync(join(root, ".gitattributes"), "* filter=x\n");
    writeFileSync(join(root, "a.txt"), "two\n");
    const { start, render, event } = await drive(realGit());
    start(stateIn(root));
    assert.equal(existsSync(marker), false, "the filter did not run");
    assert.match(render(stateIn(root)).body.children[0].text, /filter\.x\.clean/);
    event("click", { id: "trust" });
    assert.equal(existsSync(marker), true, "the filter ran after the click");
    rmSync(marker, { force: true });
  });
});
