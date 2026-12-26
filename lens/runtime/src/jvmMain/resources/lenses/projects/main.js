// nikol's own list of projects, open or not: Enter or a click opens one, in its workspace when it has one.
// nikol runs this lens when the lenses folder has no folder named "projects"; to change it, click Export beside it in Settings, under Appearance, or copy this folder there yourself.

const HINTS = ["↑↓  select", "⏎  open", "e  edit", "d  done", "n  new"];

/** The projects by part, those in progress first; a part with none is left out. */
export function partsOf(projects) {
  const parts = [
    { title: "In Progress", projects: projects.filter((project) => !project.done) },
    { title: "Done", projects: projects.filter((project) => project.done) },
  ];
  return parts.filter((part) => part.projects.length > 0);
}

/** The project [by] places from [cursor], round the ends, or the first when [cursor] is none of them. */
export function step(ids, cursor, by) {
  if (ids.length === 0) return null;
  const at = ids.indexOf(cursor);
  return ids[at < 0 ? 0 : (at + by + ids.length) % ids.length];
}

// Every project ever made stays in the list, and a tree holds only so many parts.
const MAX_ROWS = 100;

/** The most rows the list draws, around the selected one, with how many it leaves out. */
export function shownAround(projects, id) {
  const at = Math.max(0, projects.findIndex((project) => project.id === id));
  const start = Math.max(0, Math.min(at - MAX_ROWS / 2, projects.length - MAX_ROWS));
  const shown = projects.slice(start, start + MAX_ROWS);
  return { shown, hidden: projects.length - shown.length };
}

export function createProjects(nikol) {
  const { ui } = nikol;
  let cursor = null;

  const inOrder = (state) => partsOf(state.projects ?? []).flatMap((part) => part.projects);
  // A project can go from the list or move within it while the popup is open, so the cursor is checked against what is there now.
  const selected = (state) => inOrder(state).find((project) => project.id === cursor) ?? inOrder(state)[0] ?? null;

  // The popup would stay over the project it opened when that is the one on screen already.
  const leave = (name, args) => {
    nikol.run(name, args);
    nikol.popup.close();
  };

  function rowView(project, isSelected) {
    const text = [ui.text(project.title, { fontSize: 13, maxLines: 1, opacity: project.done ? 0.6 : 1 })];
    if (project.description) text.push(ui.text(project.description, { style: "note", fontSize: 11, maxLines: 1, opacity: 0.6 }));
    const action = (id, label) => ui.button(`${id}:${project.id}`, [ui.row([ui.text(label, { style: "dim", fontSize: 12, grow: false })], { paddingX: 8, paddingY: 4 })]);
    return ui.button(
      `open:${project.id}`,
      [
        ui.row([ui.column(text), ...(project.workspace === null ? [] : [ui.badge("Open")]), action("edit", "Edit…"), action("done", project.done ? "Mark Not Done" : "Mark Done")], {
          gap: 8,
          paddingX: 12,
          paddingY: 8,
          align: "center",
        }),
      ],
      { selected: isSelected },
    );
  }

  function view(state) {
    const current = selected(state);
    const { shown, hidden } = shownAround(inOrder(state), current?.id);
    const rows = partsOf(shown).flatMap((part) => [
      ui.row([ui.text(part.title, { style: "label", fontSize: 12, maxLines: 1 })], { paddingX: 12, paddingY: 8 }),
      ...part.projects.map((project) => rowView(project, project.id === current?.id)),
    ]);
    if (hidden > 0) rows.push(ui.row([ui.text(`${hidden} more, reached with ↑ and ↓`, { style: "dim", fontSize: 12 })], { paddingX: 12, paddingY: 8 }));
    // The list itself is the popup's child, as only that shrinks to leave room for the hints below it.
    const body = rows.length > 0 ? ui.scroll([ui.column(rows, { padding: 4 })], { reveal: `open:${current.id}` }) : ui.row([ui.text("No projects yet", { style: "dim", fontSize: 12 })], { padding: 12 });
    const header = ui.row([ui.text("Projects", { style: "heading", fontSize: 14, maxLines: 1 }), ui.button("new", [ui.icon("plus", { size: 24, opacity: 0.8 })], { tooltip: "New project" })], {
      paddingX: 12,
      paddingY: 8,
      align: "center",
    });
    const hints = ui.row(
      HINTS.map((hint) => ui.text(hint, { style: "dim", fontSize: 12, grow: false })),
      { gap: 16, paddingX: 12, paddingY: 8 },
    );
    return ui.column([header, ui.divider(), body, ui.divider(), hints]);
  }

  function act(name, project) {
    if (name === "new") leave("project.form.open", {});
    if (!project) return;
    if (name === "open") leave("project.open", { id: project.id });
    if (name === "edit") leave("project.form.open", { id: project.id });
    if (name === "done") nikol.run("project.done.set", { id: project.id, done: !project.done });
  }

  const KEYS = { enter: "open", e: "edit", d: "done", n: "new" };

  return {
    event(name, payload, state) {
      if (name === "click") {
        const [action, id] = payload.id.split(":");
        if (id) cursor = id;
        act(action, inOrder(state).find((project) => project.id === id));
      }
      if (name === "key" && !payload.cmd && !payload.ctrl && !payload.alt) {
        const ids = inOrder(state).map((project) => project.id);
        if (payload.key === "down") cursor = step(ids, selected(state)?.id, 1);
        else if (payload.key === "up") cursor = step(ids, selected(state)?.id, -1);
        else if (KEYS[payload.key]) {
          cursor = selected(state)?.id ?? null;
          act(KEYS[payload.key], selected(state));
        }
      }
    },
    render: view,
  };
}

if (globalThis.nikol?.popup) globalThis.nikol.register(createProjects(globalThis.nikol));
