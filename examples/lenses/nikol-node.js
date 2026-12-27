// Runs a lens in node, for its tests: the `nikol` a lens gets here is the one Nikol makes, and only what reaches out of the lens,
// such as a command it runs or a file it reads, is recorded or answered from what the test gives. See checking.md, "Testing a lens with node".
// Needs node 22.15 or later. Copy this file into your lenses folder, beside the lenses: Nikol reads only the folders there.

import { registerHooks } from "node:module";
import { pathToFileURL } from "node:url";

function boot() {
  // nikol:bootstrap, copied from Nikol and checked against it by NodeStandInTest: do not edit down to nikol:bootstrap:end
  globalThis.nikol = (() => {
    const host = (name, arg) => (arg === undefined ? globalThis.nikol_host[name]() : globalThis.nikol_host[name](arg));
    const print = (...values) => globalThis.nikol_host.log(values.map(String).join(" "));
    globalThis.console = { log: print, info: print, warn: print, error: print, debug: print };
    let lens = null;
    let lastState = {};
    let lastTree;
    const NOT_DRAWN = Symbol("not drawn");
    let drawnKey = NOT_DRAWN;
    let lastReply = null;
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
      switch: (id, on, options) => withOptions({ type: "switch", id: String(id), on: Boolean(on) }, options),
      disclosure: (id, open, children, options) => withOptions({ type: "disclosure", id: String(id), open: Boolean(open), children: children || [] }, options),
      textField: (id, value, options) => ({ ...options, type: "textField", id: String(id), value: String(value ?? "") }),
      tabs: (id, selected, items, options) => withOptions({ type: "tabs", id: String(id), selected: selected == null ? null : String(selected), items: items || [] }, options),
      select: (id, selected, items, options) => withOptions({ type: "select", id: String(id), selected: selected == null ? null : String(selected), items: items || [] }, options),
      checkbox: (id, checked, label, options) => withOptions({ type: "checkbox", id: String(id), checked: Boolean(checked), label: label == null ? "" : String(label) }, options),
      badge: (text, options) => withOptions({ type: "badge", text: String(text) }, options),
      card: (children, options) => withOptions({ type: "card", children: children || [] }, options),
      circularProgress: (value, options) => withOptions({ type: "circularProgress", value: Number(value) || 0 }, options),
      slider: (id, value, options) => withOptions({ type: "slider", id: String(id), value: Number(value) || 0 }, options),
      link: (text, url) => ({ type: "link", text: String(text), url: String(url) }),
      terminal: (id) => ({ type: "terminal", id: String(id) }),
      webview: (id, options) => withOptions({ type: "webview", id: String(id) }, options),
      diff: (id, text) => {
        const whole = String(text);
        if (whole.length <= 524288 / 6 || JSON.stringify(whole).length <= 524288) return { type: "diff", id: String(id), text: whole };
        // Each pass keeps the share of the text that fits, at a line's end; escapes are not spread evenly, so it may take a few.
        let shown = whole.slice(0, 524288);
        for (let escaped = JSON.stringify(shown).length; escaped > 524288; escaped = JSON.stringify(shown).length) {
          shown = shown.slice(0, Math.floor((shown.length * 524288) / escaped) - 1);
        }
        const end = shown.lastIndexOf("\n");
        return { type: "diff", id: String(id), text: end >= 0 ? shown.slice(0, end + 1) : shown, cut: true };
      },
      markdown: (id, text) => {
        const whole = String(text);
        return whole.length > 524288
          ? { type: "markdown", id: String(id), text: whole.slice(0, 524288), cut: true }
          : { type: "markdown", id: String(id), text: whole };
      },
    };

    // What the user does to a part goes to the function written on that part, found by the event's name and the part's id, and never to the lens's event.
    const PART_FUNCTIONS = new Map([
      ["button", ["click"]],
      ["closeButton", ["click"]],
      ["disclosure", ["click"]],
      ["switch", ["click"]],
      ["checkbox", ["click"]],
      ["tabs", ["select"]],
      ["select", ["select"]],
      ["slider", ["change"]],
      ["textField", ["change", "submit", "cancel"]],
      ["column", ["reorder"]],
    ]);
    const OPTION_OF = { click: "onClick", select: "onSelect", change: "onChange", submit: "onSubmit", cancel: "onCancel", reorder: "onReorder" };
    const MENU_OF = new Map([["button", "menu"], ["menuButton", "items"]]);
    const MAX_KEPT_ID = 100;
    const MAX_WALK_DEPTH = 32;
    // More than Nikol takes in a tree, so that only a tree it would refuse anyway is refused here.
    const MAX_WALK_NODES = 4000;
    const MAX_MISSING_LINES = 20;
    const SHARED = Symbol("shared");
    const missing = new Set();
    const emptyKept = () => ({ whole: new Map(), cut: new Map() });
    // Nikol cuts the id of some parts and of every menu item at a hundred characters and sends back the one it kept, so a longer id is also kept under its first hundred.
    // Apart from the whole ids, so that it never answers for a part whose id is those hundred, and for no part when two long ids share them.
    const keep = (kept, id, value) => {
      kept.whole.set(id, value);
      if (id.length <= MAX_KEPT_ID) return;
      const start = id.slice(0, MAX_KEPT_ID);
      kept.cut.set(start, kept.cut.has(start) && kept.cut.get(start).id !== id ? SHARED : { id, value });
    };
    // A part drawn without the function, so that an event for it can be told from one for a part that has left the tree.
    const BARE = Symbol("bare");
    const keepBare = (kept, id) => {
      if (!kept.whole.has(id)) kept.whole.set(id, BARE);
    };
    const keptFor = (kept, id) => {
      if (kept.whole.has(id)) return kept.whole.get(id);
      const found = kept.cut.get(id);
      return found === undefined || found === SHARED ? undefined : found.value;
    };
    const keepFunctions = (made, node, depth) => {
      if (node === null || typeof node !== "object" || depth > MAX_WALK_DEPTH) return;
      if (++made.nodes > MAX_WALK_NODES) throw new Error("the tree has more than " + MAX_WALK_NODES + " nodes");
      const names = PART_FUNCTIONS.get(node.type);
      if (names !== undefined && typeof node.id === "string") {
        for (const name of names) {
          const written = node[OPTION_OF[name]];
          if (typeof written === "function") keep(made.kept.get(name), node.id, written);
          else keepBare(made.kept.get(name), node.id);
        }
      }
      const menu = node[MENU_OF.get(node.type)];
      if (Array.isArray(menu) && typeof node.id === "string") {
        const items = emptyKept();
        for (const item of menu) {
          // An id that is not a text is one Nikol leaves out of the menu.
          if (item === null || typeof item !== "object" || typeof item.id !== "string") continue;
          if (typeof item.onClick === "function") keep(items, item.id, item.onClick);
          else keepBare(items, item.id);
        }
        keep(made.kept.get("menu"), node.id, items);
      }
      const children = node.children;
      if (Array.isArray(children)) for (const child of children) keepFunctions(made, child, depth + 1);
      if (node.type === "panel") {
        if (Array.isArray(node.header)) for (const child of node.header) keepFunctions(made, child, depth + 1);
        keepFunctions(made, node.body, depth + 1);
      }
    };
    const functionsOf = (tree) => {
      const made = { kept: new Map([["menu", emptyKept()]]), nodes: 0 };
      for (const name in OPTION_OF) made.kept.set(name, emptyKept());
      keepFunctions(made, tree, 1);
      return made.kept;
    };
    const PART_EVENTS = new Set(["menu", ...Object.keys(OPTION_OF)]);
    // Read from the tree only when the user does something to a part, not at each render: a sidebar renders at every change of the state, several times a second, and is clicked far less often.
    let functions = null;
    const functionFor = (name, payload) => {
      if (functions === null) functions = functionsOf(lastTree === undefined ? null : lastTree);
      const kept = keptFor(functions.get(name), String(payload.id));
      return name === "menu" && kept !== undefined && kept !== BARE ? keptFor(kept, String(payload.item)) : kept;
    };
    // Said once for each part, and only so often: a lens whose parts all lack a function would fill its log.
    // Not for a part the tree no longer holds: a click sent just before the tree changed, or the text of a field that has gone, is no mistake of the lens's.
    const sayMissing = (name, payload) => {
      const what = name === "menu" ? "the menu item " + JSON.stringify(payload.item) + " of " + JSON.stringify(payload.id) : "the " + name + " on " + JSON.stringify(payload.id);
      if (missing.size >= MAX_MISSING_LINES || missing.has(what)) return;
      missing.add(what);
      print(what + " reached no " + (name === "menu" ? "onClick of the item" : OPTION_OF[name]) + ": a part takes it with a function of its own, and the lens's event does not get it");
    };

    const WORD_BREAKS = "/-_. :";
    // A capital differs from its folded letter, so no letter is folded again while ranking.
    const startsWord = (entry, at) =>
      at === 0 || WORD_BREAKS.includes(entry.text[at - 1]) || (entry.text[at] !== entry.folded[at] && entry.text[at - 1] === entry.folded[at - 1]);
    // The shortest run of within that holds word and ends at end, scored; indexOf and lastIndexOf rather than a loop over the letters, which the engine runs many times slower.
    const runScore = (word, entry, within, end) => {
      let score = 0;
      let later = -1;
      let at = end;
      for (let next = word.length - 1; next >= 0; next--) {
        at = within.lastIndexOf(word[next], at);
        score += 1 + (startsWord(entry, at) ? 8 : 0) + (later === at + 1 ? 5 : 0);
        later = at;
        at--;
      }
      return score - (end - later + 1 - word.length) + (later === 0 ? 4 : 0);
    };
    // The better of the first run that holds word and the last: the first alone would rank "kt" in "src/kotlin/App.kt" by the letters of "kotlin".
    const wordScore = (word, entry) => {
      const within = word.folds ? entry.folded : entry.text;
      const letters = word.text;
      let end = -1;
      for (let next = 0; next < letters.length; next++) {
        end = within.indexOf(letters[next], end + 1);
        if (end < 0) return null;
      }
      const first = runScore(letters, entry, within, end);
      const last = within.lastIndexOf(letters[letters.length - 1]);
      return last === end ? first : Math.max(first, runScore(letters, entry, within, last));
    };
    const fuzzyScore = (words, entry) => {
      let score = 0;
      for (const word of words) {
        const one = wordScore(word, entry);
        if (one === null) return null;
        score += one;
      }
      return score - entry.text.length / 1000;
    };
    // Lower case of the same length as text, so that a position in one is the same letter in the other: a letter whose lower case is longer, as "İ", stays as it is.
    const foldedOf = (text) => {
      const folded = text.toLowerCase();
      if (folded.length === text.length) return folded;
      return Array.from(text, (letter) => (letter.toLowerCase().length === letter.length ? letter.toLowerCase() : letter)).join("");
    };
    // Each letter typed ranks every item against every word inside one call, which has a time limit; a pasted line of a thousand characters would be hundreds of words, and one item of a megabyte a scan of all of it.
    const MAX_CHOOSER_QUERY = 100;
    const MAX_CHOOSER_WORDS = 8;
    const MAX_CHOOSER_TEXT = 400;
    const MAX_CHOOSER_ID = 64;

    const chooser = (options) => {
      const given = options || {};
      const prefix = given.id === undefined || given.id === null ? "chooser" : String(given.id).slice(0, MAX_CHOOSER_ID);
      const field = prefix + ":query";
      const rowPrefix = prefix + ":row:";
      const limit = Number.isFinite(given.limit) ? Math.min(100, Math.max(1, Math.floor(given.limit))) : 50;
      const empty = given.empty === undefined ? "No matches" : String(given.empty);
      const page = 10;
      const multiple = given.multiple === true;
      // By id, not by row: a check stays while its item is filtered out or past the limit.
      let checks = new Set();
      let entries = [];
      let matched = [];
      let query = "";
      let cursor = null;
      // A row keeps its number while its item stays, and a number is never given again: a click sent before the items changed must not choose the item that took the row's place.
      let rowNumbers = new Map();
      let nextRow = 0;

      const entriesOf = (items) => {
        const seen = new Set();
        const read = [];
        const numbers = new Map();
        for (const item of Array.isArray(items) ? items : []) {
          const named = item !== null && typeof item === "object";
          const raw = named ? item.id : item;
          if (typeof raw !== "string" && typeof raw !== "number") continue;
          const id = String(raw);
          if (seen.has(id)) continue;
          seen.add(id);
          const title = (named && item.title !== undefined && item.title !== null ? String(item.title) : id).slice(0, MAX_CHOOSER_TEXT);
          const keywords = named && Array.isArray(item.keywords) ? item.keywords.map(String).join(" ") : "";
          const text = (keywords === "" ? title : title + " " + keywords).slice(0, MAX_CHOOSER_TEXT);
          const number = rowNumbers.has(id) ? rowNumbers.get(id) : nextRow++;
          numbers.set(id, number);
          read.push({ id, title, text, folded: foldedOf(text), item, row: rowPrefix + number });
        }
        rowNumbers = numbers;
        if (checks.size > 0) checks = new Set([...checks].filter((id) => numbers.has(id)));
        return read;
      };
      const shown = () => (matched.length > limit ? matched.slice(0, limit) : matched);
      const refresh = (keep) => {
        const words = query
          .slice(0, MAX_CHOOSER_QUERY)
          .split(/\s+/)
          .filter(Boolean)
          .slice(0, MAX_CHOOSER_WORDS)
          .map((text) => ({ text, folds: text === text.toLowerCase() }));
        if (words.length === 0) {
          matched = entries;
        } else {
          const scored = [];
          for (const entry of entries) {
            const score = given.match ? given.match(query, entry.item) : fuzzyScore(words, entry);
            if (typeof score === "number" && !Number.isNaN(score)) scored.push({ entry, score });
          }
          // The sort is stable, so items of one score stay in the order the lens gave them.
          scored.sort((a, b) => b.score - a.score);
          matched = scored.map((one) => one.entry);
        }
        const rows = shown();
        cursor = keep !== null && rows.some((entry) => entry.id === keep) ? keep : rows.length > 0 ? rows[0].id : null;
      };
      const selected = () => {
        const entry = shown().find((one) => one.id === cursor);
        return entry ? entry.item : null;
      };
      const move = (by, round) => {
        const rows = shown();
        if (rows.length === 0) return;
        const at = Math.max(0, rows.findIndex((entry) => entry.id === cursor));
        const to = round ? (at + by + rows.length) % rows.length : Math.min(rows.length - 1, Math.max(0, at + by));
        cursor = rows[to].id;
      };
      const checked = () => (checks.size === 0 ? [] : entries.filter((entry) => checks.has(entry.id)).map((entry) => entry.item));
      const toggle = (id) => {
        if (!checks.delete(id)) checks.add(id);
      };
      const choose = (value) => {
        if (value !== null && typeof given.onChoose === "function") given.onChoose(value);
      };
      const typed = (payload) => {
        query = String(payload.text === undefined || payload.text === null ? "" : payload.text);
        refresh(null);
        if (typeof given.onChange === "function") given.onChange(query);
      };
      const clicked = (entry) => () => {
        cursor = entry.id;
        if (multiple) toggle(entry.id);
        else choose(entry.item);
      };
      const chosen = () => {
        if (!multiple) return selected();
        if (checks.size > 0) {
          const items = checked();
          checks = new Set();
          return items;
        }
        const item = selected();
        return item === null ? null : [item];
      };
      const rowView = (entry, selected) => {
        const isChecked = checks.has(entry.id);
        if (given.row) return given.row(entry.item, selected, isChecked);
        const item = entry.item !== null && typeof entry.item === "object" ? entry.item : {};
        const title = ui.text(entry.title, { maxLines: 1 });
        const main = item.note === undefined || item.note === null ? title : ui.column([title, ui.text(String(item.note).slice(0, MAX_CHOOSER_TEXT), { style: "note", maxLines: 1 })]);
        const parts = item.detail === undefined || item.detail === null ? [main] : [main, ui.text(String(item.detail).slice(0, MAX_CHOOSER_TEXT), { style: "dim", maxLines: 1, grow: false })];
        if (multiple) parts.unshift(ui.text(isChecked ? "✓" : "", { width: 12 }));
        return ui.row(parts, { gap: 8, paddingX: 8, paddingY: 4, align: "center" });
      };

      entries = entriesOf(given.items);
      refresh(null);
      return {
        get items() {
          return entries.map((entry) => entry.item);
        },
        set items(items) {
          entries = entriesOf(items);
          try {
            refresh(cursor);
          } catch (error) {
            // The lens's own match threw: the rows ranked before are of items that may be gone, and must not be checked or given.
            matched = [];
            cursor = null;
            throw error;
          }
        },
        get query() {
          return query;
        },
        get selected() {
          return selected();
        },
        get checked() {
          return checked();
        },
        event(name, payload) {
          if (name !== "key") return;
          if (payload.key === "down") move(1, true);
          else if (payload.key === "up") move(-1, true);
          else if (payload.key === "pagedown") move(page, false);
          else if (payload.key === "pageup") move(-page, false);
          else if (payload.key === "enter") choose(chosen());
          else if (multiple && payload.key === "tab" && !payload.ctrl && !payload.alt && !payload.cmd && cursor !== null) {
            toggle(cursor);
            move(payload.shift === true ? -1 : 1, false);
          }
        },
        view() {
          const rows = shown();
          const parts = [ui.textField(field, "", withOptions({ onChange: typed }, given.placeholder === undefined || given.placeholder === null ? null : { placeholder: String(given.placeholder) })), ui.divider()];
          if (rows.length === 0) {
            parts.push(ui.text(empty, { style: "dim" }));
          } else {
            const at = rows.find((entry) => entry.id === cursor);
            parts.push(ui.scroll(rows.map((entry) => ui.button(entry.row, [rowView(entry, entry.id === cursor)], { selected: entry.id === cursor, onClick: clicked(entry) })), { reveal: at ? at.row : undefined }));
          }
          if (matched.length > rows.length) parts.push(ui.text(matched.length - rows.length + " more", { style: "dim" }));
          if (checks.size > 0) parts.push(ui.text(checks.size + " checked", { style: "dim" }));
          return ui.column(parts, { gap: 4 });
        },
      };
    };


    // An action: one run, written top to bottom, that asks through input and choose and waits for programs. It is a lens underneath, whose tree is the question it asks, if any.
    const DEFAULT_ACTION_SECONDS = 10;
    const MAX_ACTION_SECONDS = 300;
    let acting = false;
    let question = null;
    let questions = 0;
    let programs = 0;
    const running = new Map();
    const tell = (name, args) => host("run", JSON.stringify({ name: "action." + name, args: args || {} }));
    const ask = (made) =>
      new Promise((resolve, reject) => {
        // In a lens nothing would ever answer, and the lens would wait without a word.
        if (!acting) {
          reject(new Error("input and choose are for an action"));
          return;
        }
        // One question at a time: an action that asks again without waiting gives up the question before.
        if (question !== null) question.answer(null);
        const asked = {
          view: made.view,
          event: made.event,
          answer(value) {
            if (question === asked) question = null;
            resolve(value);
          },
        };
        question = asked;
      });
    const action = (definition) => {
      const given = definition || {};
      if (typeof given.run !== "function") throw new Error("action needs a run function");
      const seconds = Number.isFinite(given.timeout) ? Math.min(MAX_ACTION_SECONDS, Math.max(1, Math.floor(given.timeout))) : DEFAULT_ACTION_SECONDS;
      acting = true;
      lens = {
        start() {
          tell("started", { timeout: seconds });
          (async () => given.run())().then(
            () => tell("done"),
            (error) => tell("failed", { message: String(error !== null && error !== undefined && error.message !== undefined ? error.message : error) }),
          );
        },
        event(name, payload) {
          if (name === "exec" && running.has(payload.id)) {
            const settle = running.get(payload.id);
            running.delete(payload.id);
            settle(payload);
          } else if (name === "action.cancel") {
            if (question !== null) question.answer(null);
          } else if (question !== null) {
            question.event(name, payload);
          }
        },
        render() {
          return question === null ? null : ui.column([question.view()], { padding: 8 });
        },
      };
    };
    const input = (options) => {
      const given = options || {};
      // The field keeps its own text by id, so each question gets an id of its own.
      const field = "action:input:" + ++questions;
      let text = given.value === undefined || given.value === null ? "" : String(given.value);
      const placeholder = given.placeholder === undefined || given.placeholder === null ? undefined : { placeholder: String(given.placeholder) };
      const typed = (payload) => {
        text = String(payload.text === undefined || payload.text === null ? "" : payload.text);
      };
      return ask({
        view: () => ui.textField(field, text, withOptions({ onChange: typed }, placeholder)),
        event(name, payload) {
          if (name === "key" && payload.key === "enter") question.answer(text);
        },
      });
    };
    const choose = (items, options) => {
      const given = options || {};
      const list = chooser({
        items,
        placeholder: given.placeholder,
        empty: given.empty,
        limit: given.limit,
        multiple: given.multiple === true,
        id: "action:choose:" + ++questions,
        onChoose: (chosen) => {
          if (question !== null) question.answer(chosen);
        },
      });
      return ask({ view: () => list.view(), event: (name, payload) => list.event(name, payload) });
    };
    const runProgram = (argv, options) =>
      new Promise((resolve, reject) => {
        const given = options || {};
        const words = Array.isArray(argv) ? argv.map(String) : [];
        if (words.length === 0) {
          reject(new Error("exec needs the program and its arguments as a list"));
          return;
        }
        const id = "action:exec:" + ++programs;
        running.set(id, (result) => {
          if (result.error !== undefined && result.error !== null) reject(new Error(words[0] + ": " + result.error));
          else resolve({ code: result.code, stdout: result.stdout, stderr: result.stderr });
        });
        host(
          "exec",
          JSON.stringify({
            id,
            argv: words,
            directory: given.directory === undefined || given.directory === null ? null : String(given.directory),
          }),
        );
      });
    // The tab that takes input, read anew at each use: an action runs across several states.
    const tab = new Proxy(
      {},
      {
        get(_, key) {
          const workspace = (lastState.workspaces || []).find((one) => one.active);
          const shown = workspace ? (workspace.tabs || []).find((one) => one.active) : undefined;
          return shown ? shown[key] : undefined;
        },
      },
    );

    return {
      ui,
      chooser,
      action,
      input,
      choose,
      tab,
      register(definition) {
        // An action shows only what it asks through input and choose.
        if (acting) throw new Error("an action cannot register a lens");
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
      unwatchFolder: (path) => host("unwatchFolder", String(path)),
      timer: { after: (millis, id) => host("timerAfter", JSON.stringify({ millis: Number(millis), id: String(id) })) },
      run: (name, args) => host("run", JSON.stringify({ name: String(name), args: args || {} })),
      exec: Object.assign(
        (command, given, options) =>
          acting && Array.isArray(command) ? runProgram(command, given) : host(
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
          if (message.event) {
            const name = message.event.name;
            const payload = message.event.payload || {};
            if (PART_EVENTS.has(name)) {
              const made = functionFor(name, payload);
              if (made === BARE) sayMissing(name, payload);
              else if (made !== undefined) made(payload, lastState);
            } else if (lens.event) {
              lens.event(name, payload, lastState);
            }
          }
          // A lens with a key says what its render reads of the state: a new state alone draws again only when that changed, compared by what it holds, as text.
          // Nikol did not take the tree before this one, such as one it refused: nothing is the same as what it shows, so the tree is drawn and sent whole.
          const again = message.again === true;
          let key = NOT_DRAWN;
          if (lens.key) {
            key = JSON.stringify(lens.key(lastState));
            // A key that forgot its return would otherwise read as one that never changes, and the lens would stop following the state without a word.
            if (key === undefined) throw new Error("the lens's key gave nothing: return what render reads of the state, or null when it reads none");
            if (!again && !message.start && !message.event && key === drawnKey) return '{"same":true}';
          }
          // Until the tree is sent: a state whose tree failed must not pass for drawn, or the tree before would stay with no error under it.
          drawnKey = NOT_DRAWN;
          const rendered = lens.render ? lens.render(lastState) : null;
          const tree = rendered === undefined ? null : rendered;
          // A lens that returns the tree it returned last time skips the copy to nikol and nikol's reading of it.
          if (!again && tree === lastTree) {
            drawnKey = key;
            return '{"same":true}';
          }
          // Kept only once the tree can be sent: after a tree that failed, Nikol still shows the one before, whose functions must stay, and the same tree returned again must fail again.
          const reply = JSON.stringify({ tree });
          lastTree = tree;
          functions = null;
          drawnKey = key;
          // A lens builds its tree again after every event and function of a part, most of which change nothing: the tree Nikol has is not copied to it and read again.
          if (!again && reply === lastReply) return '{"same":true}';
          // A reply Nikol will not read is not kept: it would stay in the lens's memory until another tree, and Nikol asks for the tree again anyway.
          lastReply = reply.length > 1048576 ? null : reply;
          return reply;
        } catch (e) {
          // QuickJS throws null when the lens is out of memory and has no room left for the error that would say so; the text is written out, since building one could fail again.
          if (e === null) return '{"error":"the lens threw null, as QuickJS does for a lens that is out of memory"}';
          return JSON.stringify({ error: e && e.stack ? String(e) + "\n" + e.stack : String(e) });
        }
      },
    };
  })();
  // nikol:bootstrap:end
  return globalThis.nikol;
}

const LOAD = /[?&]nikol-load=(\d+)/;
let loads = 0;

// Every file of the lens is read anew for each load, so that what one test left in the lens's variables is gone in the next.
registerHooks({
  resolve(specifier, context, next) {
    const load = LOAD.exec(context.parentURL ?? "")?.[1];
    if (specifier === "nikol") {
      const names = Object.keys(globalThis.nikol).filter((name) => !name.startsWith("__"));
      const source = `// ${load ?? 0}\nconst nikol = globalThis.nikol; export const { ${names.join(", ")} } = nikol; export default nikol;`;
      return { url: "data:text/javascript," + encodeURIComponent(source), shortCircuit: true };
    }
    const resolved = next(specifier, context);
    if (load === undefined || !resolved.url.startsWith("file:") || LOAD.test(resolved.url)) return resolved;
    return { ...resolved, url: resolved.url + (resolved.url.includes("?") ? "&" : "?") + "nikol-load=" + load };
  },
  // A lens's files are modules for Nikol whatever a package.json beside them says; without this, node reads one with no package.json as CommonJS and keeps it across loads.
  load(url, context, next) {
    return LOAD.test(url) && !url.startsWith("data:") ? next(url, { ...context, format: "module" }) : next(url, context);
  },
});

/**
 * Loads a lens as Nikol does and returns what a test needs to drive it.
 *
 * `main` is the lens's main file, as `new URL("./main.js", import.meta.url)`. `given` answers what the lens reads:
 * `home` and `place`, `files` (a path to its text, for `readTextFile`), `folders` (a path to its entries, for `listFolder`)
 * and `data` (a path to its text, for `data.read`; the lens gets a copy, and what `data.write` leaves is the `data` returned).
 *
 * One lens runs at a time: load the next one only when the test of the one before is over.
 */
export async function load(main, given = {}) {
  const files = given.files ?? {};
  const folders = given.folders ?? {};
  const data = { ...given.data };
  const calls = [];
  const logs = [];
  const told = (name) => (json) => void calls.push([name, JSON.parse(json)]);
  const kept = globalThis.console;
  globalThis.nikol_host = {
    home: () => given.home ?? "/Users/me",
    place: () => given.place ?? "right",
    readTextFile: (path) => files[path] ?? null,
    listFolder: (path) => (path in folders ? JSON.stringify(folders[path]) : null),
    watchFolder: (path) => void calls.push(["watchFolder", path]),
    unwatchFolder: (path) => void calls.push(["unwatchFolder", path]),
    timerAfter: told("timer.after"),
    run: (json) => {
      const { name, args } = JSON.parse(json);
      calls.push(["run", name, args]);
    },
    exec: told("exec"),
    stopExec: (id) => void calls.push(["exec.stop", id]),
    writeExec: told("exec.write"),
    readData: (path) => data[path] ?? null,
    writeData: (json) => {
      const { path, text } = JSON.parse(json);
      data[path] = text;
      return true;
    },
    log: (line) => void logs.push(line),
  };
  const nikol = boot();
  // The lens's own console.log stays node's, so that a test shows it; only what Nikol itself would log goes to `logs`.
  globalThis.console = kept;
  const url = new URL(main instanceof URL ? main.href : pathToFileURL(String(main)).href);
  url.searchParams.set("nikol-load", String(++loads));
  const module = await import(url.href);
  if (!nikol.__registered()) throw new Error(`${main} did not call register`);

  let tree = null;
  const send = (message) => {
    const reply = JSON.parse(nikol.__dispatch(JSON.stringify(message)));
    if (reply.error !== undefined) throw new Error(reply.error);
    if (!reply.same) tree = reply.tree;
    return tree;
  };
  return {
    /** What the lens's main file exports. */
    module,
    nikol,
    /** What the lens asked of Nikol, in order: `["run", name, args]`, `["exec", { id, command, params }]`, `["timer.after", { millis, id }]` and so on. */
    calls,
    /** The lines Nikol would write to the lens's log. */
    logs,
    data,
    /**
     * Each sends the lens what Nikol would and returns the tree the lens gives back, as plain data without the parts' functions.
     * Nikol's own checks are not run: a tree Nikol would refuse comes back as it is, and `calls` holds also what Nikol would refuse, such as a command run from a timer.
     * An event with a part's id, such as `event("click", { id })`, runs that part's function. With `state`, the event comes with a new state, as when Nikol's state changed since the lens drew.
     */
    start: (state = {}) => send({ start: true, state }),
    render: (state) => send(state === undefined ? {} : { state }),
    event: (name, payload = {}, state) => send(state === undefined ? { event: { name, payload } } : { state, event: { name, payload } }),
  };
}

/** The part of `tree` with this `id`, or `null`; with `type`, the one of that type. Of several, the last, whose function is the one that runs. */
export function find(tree, id, type) {
  if (tree === null || typeof tree !== "object") return null;
  if (Array.isArray(tree)) return tree.reduce((found, one) => find(one, id, type) ?? found, null);
  const inside = find(tree.body, id, type) ?? find(tree.header, id, type) ?? find(tree.children, id, type);
  return inside ?? (tree.id === id && (type === undefined || tree.type === type) ? tree : null);
}
