package io.github.mataku.nikol.mod

/** The global through which the bootstrap reaches the host's functions. */
const val MOD_HOST_GLOBAL = "nikol_host"

/** The host functions [MOD_BOOTSTRAP] calls, each taking at most one string. */
val MOD_HOST_FUNCTIONS: List<String> =
  listOf("message", "log", "home", "place", "readTextFile", "listFolder", "watchFolder", "timerAfter", "exec", "writeExec", "stopExec", "readData", "writeData", "run")

const val NIKOL_MODULE = "nikol"

/** The longest text a `ui.markdown` keeps; the bootstrap cuts it before the reply, whose limit counts the text again with its JSON escapes. */
const val MAX_MARKDOWN_CHARS = 512 * 1024

/** The most stack a mod's JavaScript may use, below the stack of the thread that runs it. */
const val MOD_JS_STACK_BYTES = 4L * 1024 * 1024

/** The file name a mod's main file is evaluated under, against which its imports resolve. */
const val MOD_MAIN_NAME = "main.js"

/** The source of the `nikol` module, which hands out the global the bootstrap made. */
const val NIKOL_EXPORTS = """
  const nikol = globalThis.nikol;
  export const { ui, register, home, place, readTextFile, listFolder, watchFolder, timer, run, popup, side, button, dock, exec, data, clipboard, notice } = nikol;
  export default nikol;
"""

private const val REFUSED = "refused:"

/** Whether [name], as [modModuleName] gave it, is one a mod may not import. */
fun isRefusedModule(name: String): Boolean = name.startsWith(REFUSED)

// Imports resolve inside the mod's folder only; a name that leaves it is marked, so that loading it fails with the name in the message.
fun modModuleName(baseName: String, requested: String): String {
  if (requested == NIKOL_MODULE) return NIKOL_MODULE
  if (!requested.startsWith("./") && !requested.startsWith("../")) return "$REFUSED$requested"
  val parts = baseName.split('/').dropLast(1).toMutableList()
  for (part in requested.split('/')) {
    when (part) {
      "", "." -> Unit
      ".." -> if (parts.isEmpty()) return "$REFUSED$requested" else parts.removeAt(parts.lastIndex)
      else -> parts += part
    }
  }
  return parts.joinToString("/")
}

// A Kotlin string rather than a resource file: Kotlin/Native, which the nikol command is built with, has no resources.
/** Evaluated before a mod's main file, it makes the `nikol` global the mod calls. */
const val MOD_BOOTSTRAP = """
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
      agentIcon: (app) => ({ type: "agentIcon", app: String(app) }),
      age: (since, options) => withOptions({ type: "age", since: Number(since) }, options),
      divider: () => ({ type: "divider" }),
      panel: (options) =>
        withOptions(
          { type: "panel", header: (options && options.header) || [], body: options && options.body !== undefined ? options.body : null },
          options ? Object.fromEntries(["paddingX", "paddingLeft", "paddingRight"].filter((key) => options[key] !== undefined).map((key) => [key, options[key]])) : null,
        ),
      switch: (id, on) => ({ type: "switch", id: String(id), on: Boolean(on) }),
      disclosure: (id, open, children) => ({ type: "disclosure", id: String(id), open: Boolean(open), children: children || [] }),
      textField: (id, value, options) => ({ ...options, type: "textField", id: String(id), value: String(value ?? "") }),
      tabs: (id, selected, items) => ({ type: "tabs", id: String(id), selected: selected == null ? null : String(selected), items: items || [] }),
      select: (id, selected, items) => ({ type: "select", id: String(id), selected: selected == null ? null : String(selected), items: items || [] }),
      checkbox: (id, checked, label) => ({ type: "checkbox", id: String(id), checked: Boolean(checked), label: label == null ? "" : String(label) }),
      badge: (text, options) => withOptions({ type: "badge", text: String(text) }, options),
      card: (children, options) => withOptions({ type: "card", children: children || [] }, options),
      circularProgress: (value, options) => withOptions({ type: "circularProgress", value: Number(value) || 0 }, options),
      slider: (id, value, options) => withOptions({ type: "slider", id: String(id), value: Number(value) || 0 }, options),
      link: (text, url) => ({ type: "link", text: String(text), url: String(url) }),
      terminal: (id) => ({ type: "terminal", id: String(id) }),
      webview: (id, options) => withOptions({ type: "webview", id: String(id) }, options),
      markdown: (id, text) => {
        const whole = String(text);
        return whole.length > $MAX_MARKDOWN_CHARS
          ? { type: "markdown", id: String(id), text: whole.slice(0, $MAX_MARKDOWN_CHARS), cut: true }
          : { type: "markdown", id: String(id), text: whole };
      },
    };

    return {
      ui,
      register(definition) {
        mod = definition;
      },
      home: host("home"),
      place: host("place"),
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
      side: { show: (props) => host("run", JSON.stringify({ name: "mod.side.show", args: { props: props === undefined ? {} : props } })) },
      data: {
        read: (path) => host("readData", String(path)),
        write: (path, text) => host("writeData", JSON.stringify({ path: String(path), text: String(text) })),
      },
      clipboard: { write: (text) => host("run", JSON.stringify({ name: "clipboard.write", args: { text: String(text) } })) },
      notice: { show: (text) => host("run", JSON.stringify({ name: "mod.notice.show", args: { text: String(text) } })) },
      button: { badge: (on) => host("run", JSON.stringify({ name: "mod.button.badge", args: { on: Boolean(on) } })) },
      dock: {
        badge: (count) => {
          const shown = Number.isInteger(count) && count > 0 ? Math.min(count, 99999) : 0;
          host("run", JSON.stringify({ name: "mod.dock.badge", args: { count: shown } }));
        },
      },
      __registered: () => mod !== null,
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
"""
