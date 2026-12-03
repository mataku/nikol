// Docker containers in a popup, grouped by their Compose project; Enter starts or stops the selected one.
// It runs `docker` from your PATH, so it shows what `docker ps -a` shows.

const DOCKER = "docker";
const ACTIVE_STATES = new Set(["running", "paused", "restarting"]);
const PROJECT_LABEL = /(?:^|,)com\.docker\.compose\.project=([^,]*)/;
const PUBLISHED_PORT = /^(?:.*:)?([\d-]+)->([\d-]+)\/(\w+)$/;
const DAEMON_DOWN = /daemon running|cannot connect to the docker daemon/i;
const CONTROL_CHARACTERS = /[\u0000-\u001f\u007f-\u009f]+/g;
const STANDALONE = "standalone";

// What a program prints is untrusted text, so control characters go before it is shown.
const clean = (value) => (typeof value === "string" ? value.replace(CONTROL_CHARACTERS, " ").trim() : "");

export function formatPorts(printed) {
  if (typeof printed !== "string") return "";
  const shown = new Set();
  for (const part of printed.split(",").map((piece) => piece.trim()).filter(Boolean)) {
    const published = part.match(PUBLISHED_PORT);
    if (published) shown.add(`${published[1]}→${published[2]}`);
  }
  return [...shown].join(", ");
}

export function parseContainers(printed) {
  const containers = [];
  for (const line of printed.split("\n")) {
    let entry;
    try {
      entry = JSON.parse(line);
    } catch {
      continue;
    }
    if (entry === null || typeof entry !== "object" || typeof entry.ID !== "string" || entry.ID === "") continue;
    const state = clean(entry.State);
    const project = typeof entry.Labels === "string" ? entry.Labels.match(PROJECT_LABEL)?.[1] : undefined;
    containers.push({
      id: entry.ID,
      name: clean(entry.Names),
      image: clean(entry.Image),
      status: clean(entry.Status),
      ports: formatPorts(entry.Ports),
      active: ACTIVE_STATES.has(state),
      project: project ? clean(project) : null,
    });
  }
  return containers;
}

const byName = (a, b) => (a < b ? -1 : a > b ? 1 : 0);

export function groupContainers(containers) {
  const groups = new Map();
  for (const container of containers) {
    const title = container.project ?? STANDALONE;
    if (!groups.has(title)) groups.set(title, { title, containers: [] });
    groups.get(title).containers.push(container);
  }
  for (const group of groups.values()) group.containers.sort((a, b) => Number(b.active) - Number(a.active) || byName(a.name, b.name));
  return [...groups.values()].sort((a, b) => Number(a.title === STANDALONE) - Number(b.title === STANDALONE) || byName(a.title, b.title));
}

export function stepCursor(ids, cursor, by) {
  if (ids.length === 0) return null;
  const at = ids.indexOf(cursor);
  return ids[at < 0 ? 0 : (at + by + ids.length) % ids.length];
}

export function failureOf(result) {
  if (result.error === "not-found") return "docker was not found in PATH";
  if (result.error) return clean(result.error);
  if (result.code === 0) return null;
  if (DAEMON_DOWN.test(result.stderr)) return "Docker is not running";
  return clean(result.stderr.split("\n")[0]) || `docker exited with code ${result.code}`;
}

export function createContainers(nikol) {
  const { ui } = nikol;
  const model = { groups: [], cursor: null, failure: null, loading: false, listAgain: false, busy: new Set() };
  let tree = null;

  const ids = () => model.groups.flatMap((group) => group.containers.map((container) => container.id));
  const find = (id) => model.groups.flatMap((group) => group.containers).find((container) => container.id === id);

  // One docker ps at a time: two running together may end in either order, and the older list would replace the newer one.
  function list() {
    if (model.loading) {
      model.listAgain = true;
      return;
    }
    model.loading = true;
    nikol.exec("ps", DOCKER, ["ps", "-a", "--format", "{{json .}}"]);
  }

  function listed(result) {
    model.loading = false;
    if (model.listAgain) {
      model.listAgain = false;
      return list();
    }
    model.failure = failureOf(result);
    model.groups = model.failure === null ? groupContainers(parseContainers(result.stdout)) : [];
    if (!ids().includes(model.cursor)) model.cursor = ids()[0] ?? null;
  }

  function toggle(id) {
    const container = find(id);
    if (!container || model.busy.has(id)) return;
    model.busy.add(id);
    nikol.exec(`act:${id}`, DOCKER, [container.active ? "stop" : "start", "--", id]);
  }

  function rowView(container) {
    const cell = (width, text) => ui.text(text, { width, maxLines: 1, style: "dim" });
    return ui.button(
      `row:${container.id}`,
      [
        ui.row(
          [
            ui.spacer(12),
            ui.dot(container.active ? "status.inProgress" : "status.pending", { size: 7 }),
            ui.text(container.name, { maxLines: 1, color: container.active ? "fg" : "dim" }),
            cell(170, container.image),
            cell(170, model.busy.has(container.id) ? "…" : container.status),
            cell(110, container.ports),
          ],
          { height: 30, gap: 8, padding: 2 },
        ),
      ],
      { selected: container.id === model.cursor },
    );
  }

  function view() {
    const running = model.groups.flatMap((group) => group.containers).filter((container) => container.active).length;
    const total = ids().length;
    const header = ui.row(
      [
        ui.text("Containers", { style: "heading", maxLines: 1 }),
        model.loading ? ui.spinner({ size: 14, color: "dim" }) : ui.text(`${running} running · ${total - running} stopped`, { style: "dim", grow: false }),
      ],
      { height: 36, gap: 8, padding: 6 },
    );
    const rows = model.groups.flatMap((group) => [
      ui.row([ui.text(group.title, { style: "dim", maxLines: 1 })], { height: 28, padding: 2 }),
      ...group.containers.map(rowView),
    ]);
    const body = model.failure !== null ? ui.text(model.failure, { color: "status.blocked" }) : ui.scroll(rows, { gap: 1, reveal: model.cursor === null ? undefined : `row:${model.cursor}` });
    const hints = ui.row(["↑↓  select", "⏎  start / stop", "r  reload", "esc  close"].map((hint) => ui.text(hint, { style: "dim", grow: false })), { height: 28, gap: 16, padding: 6 });
    return ui.column([header, ui.divider(), ui.column([body], { padding: 6 }), ui.divider(), hints], { padding: 4 });
  }

  return {
    model,
    start() {
      list();
      tree = view();
    },
    event(name, payload) {
      if (name === "key" && !["down", "up", "enter", "r"].includes(payload.key)) return;
      if (name === "exec" && payload.id === "ps") listed(payload);
      if (name === "exec" && payload.id.startsWith("act:")) {
        model.busy.delete(payload.id.slice(4));
        const failure = failureOf(payload);
        if (failure !== null) model.failure = failure;
        list();
      }
      if (name === "key") {
        if (payload.key === "down") model.cursor = stepCursor(ids(), model.cursor, 1);
        if (payload.key === "up") model.cursor = stepCursor(ids(), model.cursor, -1);
        if (payload.key === "enter") toggle(model.cursor);
        if (payload.key === "r") list();
      }
      if (name === "click" && payload.id.startsWith("row:")) model.cursor = payload.id.slice(4);
      tree = view();
    },
    render() {
      return tree;
    },
  };
}

if (globalThis.nikol?.exec) globalThis.nikol.register(createContainers(globalThis.nikol));
