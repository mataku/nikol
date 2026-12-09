// The uncommitted changes of the repository the shown tab is in: the files that differ from HEAD, with the lines added and removed,
// and a click shows a file's diff. It reads the changes again when shown, when an agent in the repository stops working, when the shown tab
// moves to another repository, and from the reload button; a save in an editor shows after a reload.

// Past this many changed lines a diff takes a large part of a lens's call time to hand over, so the lens points to the terminal instead.
export const MAX_LINES = 10_000;
const MAX_ROWS = 500;

// The tab taking input first, then any tab on screen, so that a pane whose shell has not reported its directory yet does not leave the view empty.
export function shownDirectory(state) {
  const tabs = state?.workspaces?.find((it) => it.active)?.tabs ?? [];
  return tabs.find((tab) => tab.active && tab.shown && tab.directory)?.directory ?? tabs.find((tab) => tab.shown && tab.directory)?.directory ?? null;
}

const inside = (directory, root) => directory === root || directory.startsWith(`${root}/`);

/** The ids of the tabs in [root] whose agent is working, so that one that stops can read the changes again. */
export function workingTabs(state, root) {
  const working = new Set();
  for (const workspace of state?.workspaces ?? []) {
    for (const tab of workspace.tabs ?? []) {
      if (tab.directory && inside(tab.directory, root) && (tab.agents ?? []).some((agent) => agent.status === "working")) working.add(tab.id);
    }
  }
  return working;
}

/**
 * The files of `git status --porcelain=v2 -z --branch`, and whether HEAD has no commit yet.
 * A cut output may end in a partial entry, which is dropped.
 */
export function parseStatus(printed, truncated = false) {
  const parts = printed.split("\0");
  if (truncated || parts[parts.length - 1] !== "") parts.pop();
  const files = [];
  let unborn = false;
  for (let index = 0; index < parts.length; index++) {
    const part = parts[index];
    if (part.startsWith("# branch.oid ")) unborn = part === "# branch.oid (initial)";
    if (part.startsWith("? ")) files.push({ path: part.slice(2), kind: "untracked" });
    const fields = part.split(" ");
    if (part.startsWith("1 ")) files.push({ path: fields.slice(8).join(" "), kind: kindOf(fields[1]) });
    if (part.startsWith("u ")) files.push({ path: fields.slice(10).join(" "), kind: "conflict" });
    if (part.startsWith("2 ")) {
      const from = parts[++index];
      if (from === undefined) break;
      files.push({ path: fields.slice(9).join(" "), kind: "renamed", from });
    }
  }
  files.sort((a, b) => (a.path < b.path ? -1 : a.path > b.path ? 1 : 0));
  return { files, unborn };
}

function kindOf(xy) {
  if (xy.includes("D")) return "deleted";
  if (xy[0] === "A") return "added";
  return "modified";
}

/** Lines added and removed by path, from `git diff --numstat -z`; a binary file has none. A rename is counted under its new path. */
export function parseCounts(printed) {
  const counts = new Map();
  const parts = printed.split("\0");
  for (let index = 0; index < parts.length; index++) {
    const match = /^(-|\d+)\t(-|\d+)\t(.*)$/s.exec(parts[index]);
    if (!match) continue;
    let path = match[3];
    if (path === "") {
      index += 2;
      path = parts[index];
      if (path === undefined) break;
    }
    counts.set(path, match[1] === "-" ? null : { added: Number(match[1]), removed: Number(match[2]) });
  }
  return counts;
}

/** Git's `a/` and `b/` headers for a file compared with `--no-index`, which name it by its absolute path, written from the repository's root as the other diffs are. */
export function relativeHeaders(text, root) {
  const end = text.indexOf("\n@@");
  const head = end < 0 ? text : text.slice(0, end);
  return head.replaceAll(`a${root}/`, "a/").replaceAll(`b${root}/`, "b/") + (end < 0 ? "" : text.slice(end));
}

// Why the repository was not found, with git's own words when it gave any.
export function rootNote(result, where) {
  if (result.error === "not-found") return "git was not found in PATH";
  if (result.error) return `git did not finish (${result.error})`;
  const said = result.stderr.trim().split("\n")[0];
  return said ? `${where}: ${said}` : `${where} is not inside a git repository`;
}

export const labelOf = (path, home) => (path.startsWith(`${home}/`) ? `~${path.slice(home.length)}` : path);

const KINDS = { modified: "Modified", added: "Added", deleted: "Deleted", renamed: "Renamed", untracked: "Untracked: not added to git yet", conflict: "Conflict" };
// N for an untracked file rather than git's ?, which reads only to those who know git status --short; U stays git's mark for a conflict.
const LETTERS = { modified: "M", added: "A", deleted: "D", renamed: "R", untracked: "N", conflict: "U" };

/** A file's kind in words, shown under the mouse beside its letter. */
export function kindName(file) {
  return file.kind === "renamed" ? `Renamed from ${file.from}` : KINDS[file.kind];
}

export const letterOf = (file) => LETTERS[file.kind];

export const countsOf = (count) => (count ? `+${count.added} −${count.removed}` : "");

/**
 * The filters, from `git config --show-scope -z --get-regexp`, that the repository's own settings name, such as `filter.x.clean`:
 * git runs them on the working tree's files for a status or a diff, and the repository may be one an OSC 7 from any program's output pointed the tab at.
 * The user's own, global or system, are left out, as git-lfs is.
 */
export function repositoryFilters(printed) {
  const names = [];
  const parts = printed.split("\0");
  for (let index = 0; index + 1 < parts.length; index += 2) {
    const scope = parts[index];
    const name = parts[index + 1].split("\n")[0];
    if ((scope === "local" || scope === "worktree") && !names.includes(name)) names.push(name);
  }
  return names;
}

/** The command that diffs [file], and its parameters. */
export function diffCall(file, root, unborn) {
  const path = `${root}/${file.path}`;
  if (file.kind === "untracked") return ["untracked", { root, path }];
  if (unborn) return ["unborn", { root, path }];
  if (file.kind === "renamed") return ["renamed", { root, path, from: `${root}/${file.from}` }];
  return ["file", { root, path }];
}

export function createDiff(nikol) {
  const { ui } = nikol;
  const model = {
    where: null,
    root: null,
    note: "Looking for the repository…",
    error: null,
    files: [],
    unborn: false,
    counts: new Map(),
    // Untracked files are not in git's line counts, so the shown one is counted on its own before its diff is read.
    untrackedCounts: new Map(),
    listCut: false,
    shown: null,
    text: null,
    diff: null,
    working: new Set(),
    // The filters of the repository's own settings that keep the lens from reading it until the user says so, and whether they did.
    filters: [],
    trusted: false,
  };
  // One read at a time, in order: the status, the line counts, then the shown file's count and diff. A read asked for meanwhile runs after it.
  let step = null;
  let afterFilters = "status";
  let refreshAgain = false;
  let shownAgain = false;
  let tree = null;
  let lastStatus = null;
  let lastCounts = null;

  const current = () => (model.shown === null ? null : model.files.find((it) => it.path === model.shown) ?? null);

  const countOf = (file) => (file.kind === "untracked" ? model.untrackedCounts.get(file.path) : model.counts.get(file.path));

  const changedLines = (file) => {
    const count = countOf(file);
    return count ? count.added + count.removed : 0;
  };

  function list() {
    if (model.root === null || model.files.length === 0) return [ui.text(model.root === null ? model.note : "No uncommitted changes", { style: "dim" })];
    const rows = model.files.slice(0, MAX_ROWS).map((file, index) => {
      return ui.button(
        `file:${index}`,
        [ui.row([ui.badge(letterOf(file)), ui.text(file.path, { maxLines: 1 }), ui.text(countsOf(countOf(file)), { style: "dim", grow: false })], { gap: 8, padding: 4, align: "center" })],
        { tooltip: kindName(file) },
      );
    });
    const more = model.files.length > MAX_ROWS || model.listCut ? [ui.text("The list is longer than Nikol shows, so only its start is here.", { style: "dim" })] : [];
    return [ui.scroll([...rows, ...more])];
  }

  function fileBody(file) {
    if (changedLines(file) > MAX_LINES) {
      return ui.text(`${changedLines(file).toLocaleString("en-US")} lines changed, too many to show here. Run git diff in a terminal to read them.`, { style: "dim" });
    }
    return model.diff ?? ui.text("Reading the diff…", { style: "dim" });
  }

  const reload = () => ui.button("reload", [ui.icon("reload")], { tooltip: "Read the changes again" });
  const errorRow = () => (model.error ? [ui.text(model.error, { style: "dim", color: "status.error" })] : []);

  function blockedView() {
    return ui.panel({
      header: [ui.fill(), reload()],
      body: ui.column(
        [
          ui.text(`This repository's own settings run programs when git reads its files: ${model.filters.join(", ")}.`, { style: "dim" }),
          ui.text("Read its changes only if you trust where it came from.", { style: "dim" }),
          ui.button("trust", [ui.text("Read the Changes", { grow: false })], { tooltip: "Run git status and git diff here" }),
        ],
        { gap: 8, align: "start" },
      ),
    });
  }

  function view() {
    if (model.filters.length > 0 && !model.trusted) return blockedView();
    const file = current();
    if (file) {
      const body = fileBody(file);
      return ui.panel({
        // The back button takes the name's place, as in a detail view of a list.
        showTitle: false,
        header: [
          ui.button("back", [ui.text("‹", { grow: false })], { tooltip: "All changed files" }),
          ui.text(file.path, { style: "dim", maxLines: 1 }),
          ui.fill(),
          ui.button("previous", [ui.text("↑", { grow: false })], { tooltip: "Previous file" }),
          ui.button("next", [ui.text("↓", { grow: false })], { tooltip: "Next file" }),
          reload(),
        ],
        body: model.error ? ui.column([...errorRow(), body], { gap: 8 }) : body,
      });
    }
    const count = model.root === null ? "" : `${model.files.length} ${model.files.length === 1 ? "file" : "files"}`;
    return ui.panel({
      header: [ui.text(count, { style: "dim", grow: false }), ui.fill(), reload()],
      body: ui.column([...errorRow(), ...list()], { gap: 4 }),
      paddingX: 8,
    });
  }

  function show() {
    tree = view();
  }

  function refresh() {
    if (model.root === null) return;
    if (step !== null) {
      refreshAgain = true;
      return;
    }
    checkFilters("status");
  }

  // The filters are looked at before every read, also of one file, since a program run in the repository can add one after it was last read.
  function checkFilters(then) {
    step = "filters";
    afterFilters = then;
    nikol.exec("filters", { root: model.root });
  }

  function readShown() {
    if (step !== null) {
      shownAgain = true;
      return;
    }
    checkFilters("shown");
  }

  function readShownNow() {
    const file = current();
    if (!file) return done();
    if (file.kind === "untracked" && !model.untrackedCounts.has(file.path)) {
      step = "count";
      nikol.exec("untrackedCount", { root: model.root, path: `${model.root}/${file.path}` });
      return;
    }
    if (changedLines(file) > MAX_LINES) {
      show();
      return done();
    }
    step = "diff";
    const [command, params] = diffCall(file, model.root, model.unborn);
    nikol.exec(command, params, { id: "diff" });
  }

  function done() {
    step = null;
    if (refreshAgain) {
      refreshAgain = false;
      shownAgain = false;
      refresh();
    } else if (shownAgain) {
      shownAgain = false;
      checkFilters("shown");
    }
  }

  function failed(result, what) {
    model.error = result.error ? `git ${what} did not finish (${result.error})` : `git ${what} failed: ${result.stderr.trim().split("\n")[0]}`;
    show();
    done();
  }

  function look(where) {
    Object.assign(model, { where, root: null, error: null, files: [], counts: new Map(), untrackedCounts: new Map(), shown: null, text: null, diff: null, filters: [], trusted: false });
    step = null;
    refreshAgain = false;
    shownAgain = false;
    lastStatus = null;
    lastCounts = null;
    if (where === null) {
      model.note = "This tab has not reported its folder yet";
    } else {
      model.note = "Looking for the repository…";
      nikol.exec("root", { where });
    }
    show();
  }

  function filtersRead(result) {
    // git config ends with 1 when no setting matches.
    if (result.code !== 0 && result.code !== 1) return failed(result, "config");
    model.filters = result.code === 0 ? repositoryFilters(result.stdout) : [];
    if (model.filters.length > 0 && !model.trusted) {
      Object.assign(model, { files: [], counts: new Map(), untrackedCounts: new Map(), shown: null, text: null, diff: null });
      lastStatus = null;
      lastCounts = null;
      show();
      refreshAgain = false;
      shownAgain = false;
      step = null;
      return;
    }
    if (afterFilters === "shown") {
      step = null;
      readShownNow();
      return;
    }
    step = "status";
    nikol.exec("status", { root: model.root });
  }

  function statusRead(result) {
    if (result.code !== 0) return failed(result, "status");
    let changed = model.error !== null || model.untrackedCounts.size > 0;
    model.error = null;
    model.untrackedCounts = new Map();
    if (result.stdout !== lastStatus) {
      changed = true;
      lastStatus = result.stdout;
      const status = parseStatus(result.stdout, result.truncated);
      model.files = status.files;
      model.unborn = status.unborn;
      model.listCut = result.truncated;
      if (model.shown !== null && current() === null) {
        model.shown = null;
        model.text = null;
        model.diff = null;
      }
    }
    if (changed) show();
    // The counts are read again even when the status is the same: a file already changed keeps its status line however its content changes.
    step = "counts";
    nikol.exec(model.unborn ? "countsUnborn" : "counts", { root: model.root });
  }

  function countsRead(result) {
    if (result.code !== 0) return failed(result, "diff --numstat");
    if (result.stdout !== lastCounts) {
      lastCounts = result.stdout;
      model.counts = parseCounts(result.stdout);
      show();
    }
    step = null;
    if (model.shown !== null) readShownNow();
    else done();
  }

  function countRead(result) {
    const file = current();
    // --no-index ends with 1 when the files differ, as they always do against /dev/null.
    if (result.code !== 0 && result.code !== 1) return failed(result, "diff --numstat");
    if (file && result.params?.path === `${model.root}/${file.path}`) {
      model.untrackedCounts.set(file.path, [...parseCounts(result.stdout).values()][0] ?? null);
      show();
    }
    step = null;
    readShownNow();
  }

  function diffRead(result) {
    const file = current();
    const ok = result.code === 0 || (result.command === "untracked" && result.code === 1);
    if (file && result.params?.path === `${model.root}/${file.path}`) {
      const text = ok ? (result.command === "untracked" ? relativeHeaders(result.stdout, model.root) : result.stdout) : `git diff failed: ${result.error ?? result.stderr.trim().split("\n")[0]}`;
      if (text !== model.text || model.diff === null) {
        model.text = text;
        // Built once per text: the bootstrap measures a long text's escaped length, which a rebuild for each other change would repeat.
        model.diff = ui.diff(file.path, text);
        show();
      }
    }
    done();
  }

  function finished(result) {
    if (result.command === "root") {
      if (result.params?.where !== model.where) return;
      if (result.code !== 0) {
        model.note = rootNote(result, labelOf(model.where, nikol.home));
      } else {
        model.root = result.stdout.trim();
        refresh();
      }
      show();
      return;
    }
    // A program for the repository looked at before: the reads for this one started without waiting for it.
    if (result.params?.root !== model.root) return;
    if (result.command === "filters") filtersRead(result);
    else if (result.command === "status") statusRead(result);
    else if (result.command === "counts" || result.command === "countsUnborn") countsRead(result);
    else if (result.command === "untrackedCount") countRead(result);
    else if (result.id === "diff") diffRead(result);
  }

  function open(index) {
    const file = model.files[index];
    if (!file) return;
    model.shown = file.path;
    model.text = null;
    model.diff = null;
    show();
    readShown();
  }

  function move(by) {
    const at = model.files.findIndex((it) => it.path === model.shown);
    if (at < 0 || model.files.length === 0) return;
    open((at + by + model.files.length) % model.files.length);
  }

  function follow(state) {
    const where = shownDirectory(state);
    if (where !== model.where && !(where !== null && model.root !== null && inside(where, model.root))) {
      look(where);
      return;
    }
    if (model.root === null) return;
    const working = workingTabs(state, model.root);
    const stopped = [...model.working].some((id) => !working.has(id));
    model.working = working;
    if (stopped) refresh();
  }

  return {
    start(state) {
      look(shownDirectory(state));
    },
    event(name, payload) {
      if (name === "exec") finished(payload);
      if (name !== "click") return;
      if (payload.id === "reload") refresh();
      if (payload.id === "trust") {
        model.trusted = true;
        show();
        refresh();
      }
      if (payload.id === "back") {
        model.shown = null;
        model.text = null;
        model.diff = null;
        show();
      }
      if (payload.id === "previous") move(-1);
      if (payload.id === "next") move(1);
      if (payload.id.startsWith("file:")) open(Number(payload.id.slice(5)));
    },
    render(state) {
      follow(state);
      return tree;
    },
  };
}

if (globalThis.nikol?.exec) globalThis.nikol.register(createDiff(globalThis.nikol));
