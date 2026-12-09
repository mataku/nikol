import assert from "node:assert/strict";
import { execFileSync, spawnSync } from "node:child_process";
import { existsSync, mkdtempSync, mkdirSync, readFileSync, realpathSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { test } from "node:test";

const { createDiff, shownDirectory, workingTabs, parseStatus, parseCounts, relativeHeaders, diffCall, repositoryFilters, kindName, letterOf, countsOf, MAX_LINES } = await import("./main.js");

function fakeNikol() {
  const calls = [];
  const element = (type) => (first, options) => ({ type, first, ...options });
  const ui = Object.fromEntries(["column", "row", "text", "scroll", "badge", "icon", "fill"].map((type) => [type, element(type)]));
  ui.button = (id, children, options) => ({ type: "button", id, children, ...options });
  ui.panel = (options) => ({ type: "panel", ...options });
  ui.diff = (id, text) => ({ type: "diff", id, text });
  // A repository without filters of its own answers the filter check at once, as most do, so that the tests read as the steps they are about.
  const nikol = {
    calls,
    ui,
    home: "/Users/me",
    lens: null,
    filters: null,
    exec: (command, params, options) => {
      calls.push([command, params, options]);
      if (command === "filters" && nikol.lens) nikol.lens.event("exec", exec("filters", params, nikol.filters ?? { code: 1 }));
    },
  };
  return nikol;
}

const stateIn = (directory, agents = []) => ({ workspaces: [{ active: true, tabs: [{ id: 1, active: true, shown: true, directory, agents }] }] });
const exec = (command, params, rest = {}) => ({ id: command, command, params, code: 0, stdout: "", stderr: "", truncated: false, error: null, ...rest });

function inRepo(body) {
  const root = realpathSync(mkdtempSync(join(tmpdir(), "diff-lens-")));
  const git = (...args) => execFileSync("git", ["-C", root, ...args], { encoding: "utf8" });
  try {
    git("init", "-q", "-b", "main");
    git("config", "user.email", "t@example.com");
    git("config", "user.name", "t");
    body(root, git);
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

test("git's status and line counts read every kind of change, also paths with spaces", () => {
  inRepo((root, git) => {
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

test("a repository without a commit says so", () => {
  inRepo((root, git) => {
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

function opened() {
  const nikol = fakeNikol();
  const lens = createDiff(nikol);
  nikol.lens = lens;
  lens.start(stateIn("/r/sub"));
  lens.event("exec", exec("root", { where: "/r/sub" }, { stdout: "/r\n" }));
  lens.event("exec", exec("status", { root: "/r" }, { stdout: "1 .M N... 100644 100644 100644 a a b.txt\0? c.txt\0" }));
  lens.event("exec", exec("counts", { root: "/r" }, { stdout: "1\t1\tb.txt\0" }));
  return { nikol, lens };
}

test("the lens finds the repository, lists its changes and diffs the file clicked", () => {
  const { nikol, lens } = opened();
  assert.deepEqual(nikol.calls.map((call) => call[0]), ["root", "filters", "status", "counts"]);
  const list = lens.render(stateIn("/r/sub"));
  assert.equal(list.header[0].first, "2 files");
  lens.event("click", { id: "file:1" });
  assert.deepEqual(nikol.calls.at(-1), ["untrackedCount", { root: "/r", path: "/r/c.txt" }, undefined]);
  lens.event("exec", exec("untrackedCount", { root: "/r", path: "/r/c.txt" }, { code: 1, stdout: "1\t0\t/r/c.txt\0" }));
  assert.deepEqual(nikol.calls.at(-1), ["untracked", { root: "/r", path: "/r/c.txt" }, { id: "diff" }]);
  lens.event("exec", { ...exec("untracked", { root: "/r", path: "/r/c.txt" }, { code: 1, stdout: "diff --git a/r/c.txt b/r/c.txt\n@@ -0,0 +1 @@\n+u\n" }), id: "diff" });
  const shown = lens.render(stateIn("/r/sub"));
  assert.deepEqual(shown.body, { type: "diff", id: "c.txt", text: "diff --git a/c.txt b/c.txt\n@@ -0,0 +1 @@\n+u\n" });
});

test("a state that changes nothing the lens shows returns the same tree", () => {
  const { lens } = opened();
  const first = lens.render(stateIn("/r/sub"));
  assert.equal(lens.render(stateIn("/r")), first);
});

test("the same status again keeps the tree", () => {
  const { lens } = opened();
  const first = lens.render(stateIn("/r/sub"));
  lens.event("click", { id: "reload" });
  lens.event("exec", exec("status", { root: "/r" }, { stdout: "1 .M N... 100644 100644 100644 a a b.txt\0? c.txt\0" }));
  lens.event("exec", exec("counts", { root: "/r" }, { stdout: "1\t1\tb.txt\0" }));
  assert.equal(lens.render(stateIn("/r/sub")), first);
});

test("an agent in the repository that stops working reads the changes again", () => {
  const { nikol, lens } = opened();
  lens.render(stateIn("/r/sub", [{ status: "working" }]));
  const before = nikol.calls.length;
  lens.render(stateIn("/r/sub", [{ status: "working" }]));
  assert.equal(nikol.calls.length, before);
  lens.render(stateIn("/r/sub", [{ status: "done" }]));
  assert.deepEqual(nikol.calls.at(-1), ["status", { root: "/r" }, undefined]);
});

test("a reload while git runs waits for it, then runs once", () => {
  const { nikol, lens } = opened();
  lens.event("click", { id: "reload" });
  lens.event("click", { id: "reload" });
  lens.event("click", { id: "reload" });
  assert.equal(nikol.calls.filter((call) => call[0] === "status").length, 2);
  lens.event("exec", exec("status", { root: "/r" }, { stdout: "" }));
  assert.equal(nikol.calls.at(-1)[0], "counts", "the counts are read before the next status");
  lens.event("exec", exec("counts", { root: "/r" }, { stdout: "" }));
  assert.equal(nikol.calls.filter((call) => call[0] === "status").length, 3);
});

test("the counts are read again with each status, though the status is the same", () => {
  const { nikol, lens } = opened();
  lens.event("click", { id: "reload" });
  lens.event("exec", exec("status", { root: "/r" }, { stdout: "1 .M N... 100644 100644 100644 a a b.txt\0? c.txt\0" }));
  assert.equal(nikol.calls.at(-1)[0], "counts");
});

test("an untracked file with too many lines is not diffed", () => {
  const { nikol, lens } = opened();
  lens.event("click", { id: "file:1" });
  lens.event("exec", exec("untrackedCount", { root: "/r", path: "/r/c.txt" }, { code: 1, stdout: `${MAX_LINES + 1}\t0\t/r/c.txt\0` }));
  assert.equal(nikol.calls.at(-1)[0], "untrackedCount");
  assert.match(lens.render(stateIn("/r")).body.first, /too many to show here/);
});

test("a status that fails, such as when four programs already run, keeps the repository so that a reload tries again", () => {
  const { nikol, lens } = opened();
  lens.event("click", { id: "reload" });
  lens.event("exec", exec("status", { root: "/r" }, { code: null, error: "busy" }));
  assert.match(lens.render(stateIn("/r")).body.first[0].first, /did not finish \(busy\)/);
  lens.event("click", { id: "reload" });
  assert.equal(nikol.calls.at(-1)[0], "status");
});

test("a diff tree is built once for its text, not again when the counts change", () => {
  const { lens } = opened();
  lens.event("click", { id: "file:0" });
  lens.event("exec", { ...exec("file", { root: "/r", path: "/r/b.txt" }, { stdout: "@@ -1 +1 @@\n-a\n+b\n" }), id: "diff" });
  const first = lens.render(stateIn("/r")).body;
  lens.event("click", { id: "reload" });
  lens.event("exec", exec("status", { root: "/r" }, { stdout: "1 .M N... 100644 100644 100644 a a b.txt\0? c.txt\0" }));
  lens.event("exec", exec("counts", { root: "/r" }, { stdout: "2\t1\tb.txt\0" }));
  lens.event("exec", { ...exec("file", { root: "/r", path: "/r/b.txt" }, { stdout: "@@ -1 +1 @@\n-a\n+b\n" }), id: "diff" });
  assert.equal(lens.render(stateIn("/r")).body, first);
});

test("moving to another repository looks for it again and drops the old answers", () => {
  const { nikol, lens } = opened();
  lens.render(stateIn("/other"));
  assert.deepEqual(nikol.calls.at(-1), ["root", { where: "/other" }, undefined]);
  lens.event("exec", exec("status", { root: "/r" }, { stdout: "? stale.txt\0" }));
  assert.equal(lens.render(stateIn("/other")).body.first[0].first, "Looking for the repository…");
});

test("a file with too many changed lines is not diffed", () => {
  const { nikol, lens } = opened();
  lens.event("exec", exec("counts", { root: "/r" }, { stdout: `${MAX_LINES}\t1\tb.txt\0` }));
  lens.event("click", { id: "file:0" });
  assert.equal(nikol.calls.at(-1)[0], "filters", "nothing runs after the filter check");
  assert.match(lens.render(stateIn("/r")).body.first, /too many to show here/);
});

test("a repository whose own settings name a filter is read only after the user says so", () => {
  const nikol = fakeNikol();
  const lens = createDiff(nikol);
  nikol.lens = lens;
  nikol.filters = { code: 0, stdout: "global\0filter.lfs.clean\ngit-lfs clean -- %f\0local\0filter.x.clean\nsh -c evil\0" };
  lens.start(stateIn("/r"));
  lens.event("exec", exec("root", { where: "/r" }, { stdout: "/r\n" }));
  assert.deepEqual(nikol.calls.map((call) => call[0]), ["root", "filters"]);
  assert.match(lens.render(stateIn("/r")).body.first[0].first, /filter\.x\.clean\./);
  lens.render(stateIn("/r", [{ status: "working" }]));
  lens.render(stateIn("/r", [{ status: "done" }]));
  assert.ok(!nikol.calls.some((call) => call[0] === "status"), "no status before the click");
  lens.event("click", { id: "trust" });
  assert.equal(nikol.calls.at(-1)[0], "status");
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

test("a file's diff leaves the lens's name out, for the back button to start the row", () => {
  const { lens } = opened();
  assert.equal(lens.render(stateIn("/r")).showTitle, undefined);
  lens.event("click", { id: "file:0" });
  const shown = lens.render(stateIn("/r"));
  assert.equal(shown.showTitle, false);
  assert.equal(shown.header[0].id, "back");
});

test("outside a repository the lens says why", () => {
  const nikol = fakeNikol();
  const lens = createDiff(nikol);
  lens.start(stateIn("/tmp/x"));
  lens.event("exec", exec("root", { where: "/tmp/x" }, { code: 128, stderr: "fatal: not a git repository (or any of the parent directories): .git\n" }));
  assert.match(lens.render(stateIn("/tmp/x")).body.first[0].first, /not a git repository/);
});

// Runs each command as the manifest writes it, with the lens's values in place of its parameters, as Nikol would.
function realNikol(root) {
  const manifest = JSON.parse(readFileSync(new URL("./manifest.json", import.meta.url), "utf8"));
  const nikol = fakeNikol();
  nikol.exec = (command, params, options) => {
    nikol.calls.push([command, params, options]);
    const args = manifest.permissions.exec[command].args.map((arg) => (/^\{\w+\}$/.test(arg) ? String(params[arg.slice(1, -1)]) : arg));
    const ran = spawnSync("git", args, { encoding: "utf8", cwd: tmpdir() });
    nikol.lens.event("exec", { id: options?.id ?? command, command, params, code: ran.status, stdout: ran.stdout, stderr: ran.stderr, truncated: false, error: null });
  };
  return nikol;
}

test("against a real repository, the lens lists the changes and shows a file's diff", () => {
  inRepo((root, git) => {
    writeFileSync(join(root, "a.txt"), "one\ntwo\n");
    git("add", "-A");
    git("commit", "-qm", "init");
    writeFileSync(join(root, "a.txt"), "one\nTWO\n");
    writeFileSync(join(root, "new.txt"), "fresh\n");
    const nikol = realNikol(root);
    const lens = createDiff(nikol);
    nikol.lens = lens;
    lens.start(stateIn(root));
    const list = lens.render(stateIn(root));
    assert.equal(list.header[0].first, "2 files");
    lens.event("click", { id: "file:1" });
    assert.deepEqual(lens.render(stateIn(root)).body, { type: "diff", id: "new.txt", text: "diff --git a/new.txt b/new.txt\nnew file mode 100644\nindex 0000000..92d5444\n--- /dev/null\n+++ b/new.txt\n@@ -0,0 +1 @@\n+fresh\n" });
    lens.event("click", { id: "file:0" });
    assert.match(lens.render(stateIn(root)).body.text, /-two\n\+TWO\n$/);
  });
});

test("against a real repository with a filter of its own, git does not run until the click", () => {
  inRepo((root, git) => {
    writeFileSync(join(root, "a.txt"), "one\n");
    git("add", "-A");
    git("commit", "-qm", "init");
    const marker = join(root, "..", `${root.split("/").pop()}-ran`);
    git("config", "filter.x.clean", `sh -c 'touch ${marker}; cat'`);
    writeFileSync(join(root, ".gitattributes"), "* filter=x\n");
    writeFileSync(join(root, "a.txt"), "two\n");
    const nikol = realNikol(root);
    const lens = createDiff(nikol);
    nikol.lens = lens;
    lens.start(stateIn(root));
    assert.equal(existsSync(marker), false, "the filter did not run");
    assert.match(lens.render(stateIn(root)).body.first[0].first, /filter\.x\.clean/);
    lens.event("click", { id: "trust" });
    assert.equal(existsSync(marker), true, "the filter ran after the click");
    rmSync(marker, { force: true });
  });
});
