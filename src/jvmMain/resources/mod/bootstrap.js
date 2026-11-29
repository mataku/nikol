globalThis.nikol = (() => {
  const host = (name, arg) => (arg === undefined ? globalThis.nikol_host[name]() : globalThis.nikol_host[name](arg));
  const print = (...values) => globalThis.nikol_host.log(values.map(String).join(" "));
  globalThis.console = { log: print, info: print, warn: print, error: print, debug: print };
  let mod = null;
  let lastState = {};
  let lastTree;

  // Plain literals rather than Object.assign: the engine runs slowly enough that a few objects per node show up in render times.
  const withOptions = (node, options) => {
    if (options) for (const key in options) node[key] = options[key];
    return node;
  };
  const ui = {
    column: (children, options) => withOptions({ type: "column", children: children || [] }, options),
    row: (children, options) => withOptions({ type: "row", children: children || [] }, options),
    text: (text, options) => withOptions({ type: "text", text: String(text) }, options),
    dot: (color, options) => withOptions({ type: "dot", color: String(color) }, options),
    progress: (segments, options) => withOptions({ type: "progress", segments: segments || [] }, options),
    rail: (rails, options) => withOptions({ type: "rail", rails: rails || [] }, options),
    scroll: (children, options) => withOptions({ type: "scroll", children: children || [] }, options),
    button: (id, children, options) => withOptions({ type: "button", id: String(id), children: children || [] }, options),
    item: (title, options) => withOptions({ type: "item", title: String(title) }, options),
    spacer: (size) => ({ type: "spacer", size: Number(size) || 0 }),
    fill: () => ({ type: "fill" }),
    icon: (name, options) => withOptions({ type: "icon", name: String(name) }, options),
    spinner: (options) => withOptions({ type: "spinner" }, options),
    divider: () => ({ type: "divider" }),
    terminal: (id) => ({ type: "terminal", id: String(id) }),
  };

  return {
    ui,
    register(definition) {
      mod = definition;
    },
    readTextFile: (path) => host("readTextFile", String(path)),
    listFolder: (path) => {
      const listed = host("listFolder", String(path));
      return listed === null ? null : JSON.parse(listed);
    },
    watchFolder: (path) => host("watchFolder", String(path)),
    timer: { after: (millis, id) => host("timerAfter", JSON.stringify({ millis: Number(millis), id: String(id) })) },
    run: (name, args) => host("run", JSON.stringify({ name: String(name), args: args || {} })),
    exec: Object.assign(
      (id, program, args, options) =>
        host(
          "exec",
          JSON.stringify(
            withOptions(
              { id: String(id), program: String(program), args: (args || []).map(String), timeout: options && options.timeout !== undefined ? Number(options.timeout) : null },
              options && options.input ? { input: true } : null,
            ),
          ),
        ),
      {
        stop: (id) => host("stopExec", String(id)),
        write: (id, text) => host("writeExec", JSON.stringify({ id: String(id), text: String(text) })),
      },
    ),
    popup: { close: () => host("run", JSON.stringify({ name: "mod.popup.close", args: {} })) },
    data: {
      read: (path) => host("readData", String(path)),
      write: (path, text) => host("writeData", JSON.stringify({ path: String(path), text: String(text) })),
    },
    clipboard: { write: (text) => host("run", JSON.stringify({ name: "clipboard.write", args: { text: String(text) } })) },
    button: { badge: (on) => host("run", JSON.stringify({ name: "mod.button.badge", args: { on: Boolean(on) } })) },
    dock: {
      badge: (count) => {
        const shown = Number.isInteger(count) && count > 0 ? Math.min(count, 99999) : 0;
        host("run", JSON.stringify({ name: "mod.dock.badge", args: { count: shown } }));
      },
    },
    __dispatch(raw) {
      try {
        if (mod === null) throw new Error("the mod did not call nikol.register");
        const message = JSON.parse(raw);
        if ("state" in message) lastState = message.state;
        if (message.start && mod.start) mod.start(lastState);
        if (message.event && mod.event) mod.event(message.event.name, message.event.payload || {}, lastState);
        const rendered = mod.render ? mod.render(lastState) : null;
        const tree = rendered === undefined ? null : rendered;
        // A mod that returns the tree it returned last time skips the copy to nikol and nikol's reading of it.
        if (tree === lastTree) return '{"same":true}';
        lastTree = tree;
        return JSON.stringify({ tree });
      } catch (e) {
        return JSON.stringify({ error: e && e.stack ? String(e) + "\n" + e.stack : String(e) });
      }
    },
  };
})();
