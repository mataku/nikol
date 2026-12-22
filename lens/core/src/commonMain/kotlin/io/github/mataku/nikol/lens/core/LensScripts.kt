package io.github.mataku.nikol.lens.core

/** The global through which the bootstrap reaches the host's functions. */
const val LENS_HOST_GLOBAL = "nikol_host"

/** The host functions [LENS_BOOTSTRAP] calls, each taking at most one string. */
val LENS_HOST_FUNCTIONS: List<String> =
  listOf("message", "log", "home", "place", "readTextFile", "listFolder", "watchFolder", "timerAfter", "exec", "writeExec", "stopExec", "readData", "writeData", "run")

const val NIKOL_MODULE = "nikol"

/** The longest text a `ui.markdown` keeps; the bootstrap cuts it before the reply, whose limit counts the text again with its JSON escapes. */
const val MAX_MARKDOWN_CHARS = 512 * 1024

/**
 * The longest text a `ui.diff` keeps, counted with its JSON escapes: the bootstrap cuts it so, since a diff of a file full of tabs or control characters
 * grows past the reply's limit when escaped, and the lens would fail rather than show the start of the diff.
 */
const val MAX_DIFF_CHARS = 512 * 1024

/** The most stack a lens's JavaScript may use, below the stack of the thread that runs it. */
const val LENS_JS_STACK_BYTES = 4L * 1024 * 1024

/** The file name a lens's main file is evaluated under, against which its imports resolve. */
const val LENS_MAIN_NAME = "main.js"

/** The source of the `nikol` module, which hands out the global the bootstrap made. */
const val NIKOL_EXPORTS = """
  const nikol = globalThis.nikol;
  export const { ui, register, home, place, readTextFile, listFolder, watchFolder, timer, run, popup, side, button, dock, exec, data, clipboard, notice } = nikol;
  export default nikol;
"""

private const val REFUSED = "refused:"

/** Whether [name], as [lensModuleName] gave it, is one a lens may not import. */
fun isRefusedModule(name: String): Boolean = name.startsWith(REFUSED)

// Imports resolve inside the lens's folder only; a name that leaves it is marked, so that loading it fails with the name in the message.
fun lensModuleName(baseName: String, requested: String): String {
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
/** Evaluated before a lens's main file, it makes the `nikol` global the lens calls. */
const val LENS_BOOTSTRAP = """
  globalThis.nikol = (() => {
    const host = (name, arg) => (arg === undefined ? globalThis.nikol_host[name]() : globalThis.nikol_host[name](arg));
    const print = (...values) => globalThis.nikol_host.log(values.map(String).join(" "));
    globalThis.console = { log: print, info: print, warn: print, error: print, debug: print };
    let lens = null;
    let lastState = {};
    let lastTree;
    const paramText = (value) => (typeof value === "string" || typeof value === "number" ? String(value) : null);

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
      menuButton: (id, children, options) => withOptions({ type: "menuButton", id: String(id), children: children || [] }, options),
      closeButton: (id, options) => withOptions({ type: "closeButton", id: String(id) }, options),
      item: (title, options) => withOptions({ type: "item", title: String(title) }, options),
      spacer: (size) => ({ type: "spacer", size: Number(size) || 0 }),
      fill: () => ({ type: "fill" }),
      icon: (name, options) => withOptions({ type: "icon", name: String(name) }, options),
      spinner: (options) => withOptions({ type: "spinner" }, options),
      agentIcon: (app) => ({ type: "agentIcon", app: String(app) }),
      age: (since, options) => withOptions({ type: "age", since: Number(since) }, options),
      divider: (options) => withOptions({ type: "divider" }, options),
      headerButton: (id, options) => withOptions({ type: "headerButton", id: String(id) }, options),
      panel: (options) =>
        withOptions(
          { type: "panel", header: (options && options.header) || [], body: options && options.body !== undefined ? options.body : null },
          options ? Object.fromEntries(["paddingX", "paddingLeft", "paddingRight", "showTitle"].filter((key) => options[key] !== undefined).map((key) => [key, options[key]])) : null,
        ),
      switch: (id, on) => ({ type: "switch", id: String(id), on: Boolean(on) }),
      disclosure: (id, open, children, options) => withOptions({ type: "disclosure", id: String(id), open: Boolean(open), children: children || [] }, options),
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
      diff: (id, text) => {
        const whole = String(text);
        if (whole.length <= $MAX_DIFF_CHARS / 6 || JSON.stringify(whole).length <= $MAX_DIFF_CHARS) return { type: "diff", id: String(id), text: whole };
        // Each pass keeps the share of the text that fits, at a line's end; escapes are not spread evenly, so it may take a few.
        let shown = whole.slice(0, $MAX_DIFF_CHARS);
        for (let escaped = JSON.stringify(shown).length; escaped > $MAX_DIFF_CHARS; escaped = JSON.stringify(shown).length) {
          shown = shown.slice(0, Math.floor((shown.length * $MAX_DIFF_CHARS) / escaped) - 1);
        }
        const end = shown.lastIndexOf("\n");
        return { type: "diff", id: String(id), text: end >= 0 ? shown.slice(0, end + 1) : shown, cut: true };
      },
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
        lens = definition;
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
        (command, given, options) =>
          host(
            "exec",
            JSON.stringify(
              withOptions(
                withOptions(
                  {
                    id: String(options && options.id !== undefined && options.id !== null ? options.id : command),
                    command: String(command),
                    timeout: options && options.timeout !== undefined ? Number(options.timeout) : null,
                  },
                  given === undefined || given === null
                    ? null
                    : Array.isArray(given)
                      ? { args: given.map(String) }
                      : {
                          params:
                            typeof given === "object"
                              ? Object.fromEntries(Object.entries(given).map(([key, value]) => [key, Array.isArray(value) ? value.map(paramText) : paramText(value)]))
                              : null,
                        },
                ),
                options && options.input ? { input: true } : null,
              ),
            ),
          ),
        {
          stop: (id) => host("stopExec", String(id)),
          write: (id, text) => host("writeExec", JSON.stringify({ id: String(id), text: String(text) })),
        },
      ),
      popup: { close: () => host("run", JSON.stringify({ name: "lens.popup.close", args: {} })) },
      side: {
        show: (props) => host("run", JSON.stringify({ name: "lens.side.show", args: { props: props === undefined ? {} : props } })),
        hide: () => host("run", JSON.stringify({ name: "lens.side.hide", args: {} })),
      },
      data: {
        read: (path) => host("readData", String(path)),
        write: (path, text) => host("writeData", JSON.stringify({ path: String(path), text: String(text) })),
      },
      clipboard: { write: (text) => host("run", JSON.stringify({ name: "clipboard.write", args: { text: String(text) } })) },
      notice: { show: (text) => host("run", JSON.stringify({ name: "lens.notice.show", args: { text: String(text) } })) },
      button: { badge: (on) => host("run", JSON.stringify({ name: "lens.button.badge", args: { on: Boolean(on) } })) },
      dock: {
        badge: (count) => {
          const shown = Number.isInteger(count) && count > 0 ? Math.min(count, 99999) : 0;
          host("run", JSON.stringify({ name: "lens.dock.badge", args: { count: shown } }));
        },
      },
      __registered: () => lens !== null,
      __dispatch(raw) {
        try {
          if (lens === null) throw new Error("the lens did not call nikol.register");
          const message = JSON.parse(raw);
          if ("state" in message) lastState = message.state;
          if (message.start && lens.start) lens.start(lastState);
          if (message.event && lens.event) lens.event(message.event.name, message.event.payload || {}, lastState);
          const rendered = lens.render ? lens.render(lastState) : null;
          const tree = rendered === undefined ? null : rendered;
          // A lens that returns the tree it returned last time skips the copy to nikol and nikol's reading of it.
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
