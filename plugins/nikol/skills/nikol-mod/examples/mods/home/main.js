const MAX_ENTRIES = 300;

export function entriesOf(listed) {
  return listed
    .map(({ name, folder }) => ({ name, folder }))
    .sort((a, b) => a.name.localeCompare(b.name))
    .slice(0, MAX_ENTRIES);
}

export function step(names, cursor, by) {
  if (names.length === 0) return null;
  const at = names.indexOf(cursor);
  return names[at < 0 ? 0 : (at + by + names.length) % names.length];
}

export function createHome(nikol) {
  const { ui } = nikol;
  const model = { entries: [], cursor: null, error: null };
  let tree = null;

  const names = () => model.entries.map((entry) => entry.name);

  function list() {
    const listed = nikol.listFolder("~");
    model.error = listed === null ? "Cannot read the home folder" : null;
    model.entries = listed === null ? [] : entriesOf(listed);
    if (!names().includes(model.cursor)) model.cursor = names()[0] ?? null;
  }

  function open(name) {
    if (name !== null) nikol.exec("open", "open", [`${nikol.home}/${name}`]);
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
    const status = ui.text(`${model.entries.length} entries`, { style: "dim", grow: false });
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
      if (name === "key") {
        if (payload.key === "down") model.cursor = step(names(), model.cursor, 1);
        if (payload.key === "up") model.cursor = step(names(), model.cursor, -1);
        if (payload.key === "enter") open(model.cursor);
        if (payload.key === "r") list();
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
