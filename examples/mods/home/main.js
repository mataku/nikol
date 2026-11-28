const MAX_ENTRIES = 300;

export function parseEntries(printed) {
  return printed
    .split("\n")
    .filter((line) => line !== "" && line !== "./" && line !== "../")
    .slice(0, MAX_ENTRIES)
    .map((line) => ({ name: line.replace(/\/$/, ""), folder: line.endsWith("/") }));
}

export function step(names, cursor, by) {
  if (names.length === 0) return null;
  const at = names.indexOf(cursor);
  return names[at < 0 ? 0 : (at + by + names.length) % names.length];
}

export function createHome(nikol) {
  const { ui } = nikol;
  const model = { entries: [], cursor: null, error: null, loading: false };
  let tree = null;

  const names = () => model.entries.map((entry) => entry.name);

  function list() {
    model.loading = true;
    nikol.exec("list", "ls", ["-1Ap"]);
  }

  function open(name) {
    if (name !== null) nikol.exec("open", "open", [name]);
  }

  function view() {
    const rows = model.entries.map((entry) =>
      ui.button(
        `entry:${entry.name}`,
        [
          ui.row([ui.dot(entry.folder ? "status.done" : "dim", { size: 7, filled: entry.folder }), ui.text(entry.name, { maxLines: 1 })], {
            height: 28,
            gap: 8,
            padding: 4,
          }),
        ],
        { selected: entry.name === model.cursor },
      ),
    );
    const status = model.loading ? ui.spinner({ size: 12, color: "dim" }) : ui.text(`${model.entries.length} entries`, { style: "dim", grow: false });
    return ui.column(
      [
        ui.row([ui.text("Home", { style: "heading" }), status], { height: 32, gap: 8, padding: 8 }),
        ui.divider(),
        model.error === null ? ui.scroll(rows, { reveal: model.cursor === null ? undefined : `entry:${model.cursor}` }) : ui.text(model.error, { color: "status.blocked" }),
        ui.divider(),
        ui.row(["↑↓  select", "⏎  open", "r  reload", "esc  close"].map((hint) => ui.text(hint, { style: "dim", grow: false })), { height: 28, gap: 16, padding: 8 }),
      ],
      { padding: 4 },
    );
  }

  return {
    model,
    start() {
      list();
      tree = view();
    },
    event(name, payload) {
      // Closing stops the mod's programs, so the popup closes only once `open` has ended.
      if (name === "exec" && payload.id === "open") {
        if (payload.code === 0) return nikol.popup.close();
        model.error = payload.error ?? (payload.stderr.trim() || `open exited with code ${payload.code}`);
      }
      if (name === "exec" && payload.id === "list") {
        model.loading = false;
        model.error = payload.error ?? (payload.code === 0 ? null : payload.stderr.trim() || `ls exited with code ${payload.code}`);
        model.entries = model.error === null ? parseEntries(payload.stdout) : [];
        if (!names().includes(model.cursor)) model.cursor = names()[0] ?? null;
      }
      if (name === "key") {
        if (payload.key === "down") model.cursor = step(names(), model.cursor, 1);
        if (payload.key === "up") model.cursor = step(names(), model.cursor, -1);
        if (payload.key === "enter") open(model.cursor);
        if (payload.key === "r" && !model.loading) list();
      }
      if (name === "click" && payload.id.startsWith("entry:")) {
        const picked = payload.id.slice("entry:".length);
        if (picked === model.cursor) open(picked);
        else model.cursor = picked;
      }
      tree = view();
    },
    render() {
      return tree;
    },
  };
}

// nikol runs this file with the API on the global `nikol`; node's tests import the functions above without it.
if (globalThis.nikol?.exec) globalThis.nikol.register(createHome(globalThis.nikol));
