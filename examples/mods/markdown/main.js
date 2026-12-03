// A Markdown file beside the terminal. Opened as a popup, it lists the Markdown files of the repository the shown tab is in;
// type to filter, and Enter shows the chosen file in the mod's side, which follows the file as it is saved.
// The popup's key is set in Settings > Keyboard; the side's button in the tab bar shows and hides the side.

const MARKDOWN = /\.(md|markdown)$/i;
const MAX_ROWS = 200;
// git reads the repository's config, and core.fsmonitor there names a program it would run.
const GIT_READ = ["--no-optional-locks", "-c", "core.fsmonitor=false"];

// The tab taking input first, then any tab on screen, so that a pane whose shell has not reported its directory yet does not leave the list empty.
export function shownDirectory(state) {
  const tabs = state?.workspaces?.find((it) => it.active)?.tabs ?? [];
  return tabs.find((tab) => tab.active && tab.shown && tab.directory)?.directory ?? tabs.find((tab) => tab.shown && tab.directory)?.directory ?? null;
}

export function parseFiles(printed) {
  const depth = (path) => path.split("/").length;
  const files = [...new Set(printed.split("\0").filter((path) => MARKDOWN.test(path)))];
  return files.sort((a, b) => depth(a) - depth(b) || (a < b ? -1 : a > b ? 1 : 0));
}

export function filterFiles(files, typed) {
  const words = typed.toLowerCase().split(/\s+/).filter(Boolean);
  return files.filter((file) => words.every((word) => file.toLowerCase().includes(word)));
}

export const stepCursor = (at, by, count) => (count === 0 ? 0 : (Math.min(at, count - 1) + by + count) % count);

export const folderOf = (file) => file.slice(0, file.lastIndexOf("/")) || "/";

export const labelOf = (file, home) => (file.startsWith(`${home}/`) ? `~${file.slice(home.length)}` : file);

// Why the repository was not found, with git's own words when it gave any.
export function rootNote(result, where) {
  if (result.error === "not-found") return "git was not found in PATH";
  if (result.error) return `git did not finish (${result.error})`;
  const said = result.stderr.trim().split("\n")[0];
  return said ? `${where}: ${said}` : `${where} is not inside a git repository`;
}

// A key the popup types: one character, without a modifier that would make it a shortcut.
export function typedOf(key) {
  if (key.cmd || key.ctrl || key.alt) return null;
  if (key.key === "space") return " ";
  return key.key.length === 1 ? key.key : null;
}

function createPicker(nikol) {
  const { ui } = nikol;
  const model = { root: null, where: null, files: [], typed: "", at: 0, note: "Looking for Markdown files…" };
  let tree = null;

  const matches = () => filterFiles(model.files, model.typed).slice(0, MAX_ROWS);

  function choose(file) {
    if (!file || !model.root) return;
    nikol.side.show({ file: `${model.root}/${file}` });
    nikol.popup.close();
  }

  function view() {
    const rows = matches();
    const list = rows.length === 0
      ? [ui.text(model.note ?? "No file matches", { style: "dim" })]
      : rows.map((file, index) => ui.button(`file:${index}`, [ui.row([ui.text(file, { maxLines: 1 })], { height: 26, padding: 4 })], { selected: index === model.at }));
    return ui.column(
      [
        ui.row([ui.text(`› ${model.typed}`, { maxLines: 1 }), ui.text(model.root ? labelOf(model.root, nikol.home) : "", { style: "dim", grow: false, maxLines: 1 })], { height: 30, gap: 8, padding: 4 }),
        ui.divider(),
        ui.scroll(list, { gap: 1, reveal: rows.length > 0 ? `file:${Math.min(model.at, rows.length - 1)}` : undefined }),
        ui.divider(),
        ui.row(["type  filter", "↑↓  select", "⏎  show", "esc  close"].map((hint) => ui.text(hint, { style: "dim", grow: false })), { height: 26, gap: 16, padding: 4 }),
      ],
      { padding: 4, gap: 4 },
    );
  }

  function listed(result) {
    if (result.id === "root") {
      if (result.code !== 0) {
        model.note = rootNote(result, labelOf(model.where, nikol.home));
        return;
      }
      model.root = result.stdout.trim();
      nikol.exec("list", "git", ["-C", model.root, ...GIT_READ, "ls-files", "-z", "-co", "--exclude-standard", "--", "*.md", "*.markdown"]);
    } else if (result.id === "list") {
      model.files = result.code === 0 ? parseFiles(result.stdout) : [];
      model.note = model.files.length === 0 ? "No Markdown files in this repository" : null;
    }
  }

  return {
    start(state) {
      model.where = shownDirectory(state) ?? nikol.home;
      nikol.exec("root", "git", ["-C", model.where, ...GIT_READ, "rev-parse", "--show-toplevel"]);
      tree = view();
    },
    event(name, payload) {
      if (name === "exec") listed(payload);
      if (name === "key") {
        const count = matches().length;
        const typed = typedOf(payload);
        if (payload.key === "down") model.at = stepCursor(model.at, 1, count);
        else if (payload.key === "up") model.at = stepCursor(model.at, -1, count);
        else if (payload.key === "enter") return choose(matches()[Math.min(model.at, count - 1)]);
        else if (payload.key === "backspace") model.typed = model.typed.slice(0, -1);
        else if (typed !== null) model.typed += typed;
        else return;
        if (payload.key === "backspace" || typed !== null) model.at = 0;
      }
      if (name === "click" && payload.id.startsWith("file:")) return choose(matches()[Number(payload.id.slice(5))]);
      tree = view();
    },
    render() {
      return tree;
    },
  };
}

function createViewer(nikol) {
  const { ui } = nikol;
  const model = { file: null, text: null, error: null };
  let tree = null;

  function view() {
    if (model.file === null) return ui.text("No Markdown file to show. Choose one in the popup, with its key from Settings > Keyboard.", { style: "dim" });
    const header = [ui.text(labelOf(model.file, nikol.home), { style: "dim", maxLines: 1 })];
    if (model.text !== null && model.error !== null) header.push(ui.text(model.error, { color: "status.blocked", grow: false, maxLines: 1 }));
    const body = model.text === null ? ui.text(model.error, { color: "status.blocked" }) : ui.markdown(model.file, model.text);
    return ui.panel({ header, body });
  }

  // A file that cannot be read keeps the last text it showed, as when an editor saves by removing the file and writing it again.
  function load() {
    const text = nikol.readTextFile(model.file);
    if (text !== null) {
      model.text = text;
      model.error = null;
    } else {
      model.error = model.text === null ? "nikol cannot read this file: it reads files under your home folder of at most 1 MB." : "The file is not there.";
    }
    tree = view();
  }

  function show(file) {
    if (typeof file !== "string" || !file.startsWith("/")) return;
    model.file = file;
    model.text = null;
    nikol.data.write("last.txt", file);
    // A mod watches at most 8 folders until it is loaded again, so after files in many folders a save may not show until then.
    nikol.watchFolder(folderOf(file));
    load();
  }

  return {
    start() {
      const last = nikol.data.read("last.txt");
      if (last) show(last);
      else tree = view();
    },
    event(name, payload) {
      if (name === "open") show(payload.props?.file);
      // Any watched folder reloads: the path in the event is the folder after links are followed, which need not read as the file's.
      if (name === "folder" && model.file !== null) load();
    },
    render() {
      return tree;
    },
  };
}

export function createMarkdown(nikol) {
  return nikol.place === "popup" ? createPicker(nikol) : createViewer(nikol);
}

if (globalThis.nikol?.exec) globalThis.nikol.register(createMarkdown(globalThis.nikol));
