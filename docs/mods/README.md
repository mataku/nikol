# Mods

A mod is a small JavaScript program that draws a panel on the right of the nikol window. It reads what nikol knows (workspaces, tabs, the agents in them) and files under your home folder, and builds its view from nikol's own components. nikol draws those components; a mod never draws by itself.

Two examples work with nikol alone: `examples/mods/agents` draws your workspaces and tabs as a tree with the state of the agent in each tab, and `examples/mods/hello` shows the state a mod receives, clicks and timers. Copy one into the mods folder below and set `"enabled": true` in its manifest.

## Where mods live

Each mod is a folder in `~/.config/nikol/mods/` (`$XDG_CONFIG_HOME/nikol/mods/` when `XDG_CONFIG_HOME` is set):

```
~/.config/nikol/mods/agents/
  manifest.json
  main.js
```

nikol runs one mod for now: the first folder, in name order, whose manifest is enabled and whose slot is `right`. To try another mod, set `"enabled": false` in the others.

nikol watches the mods folder. Saving a file of the running mod loads it again within about a second, without restarting nikol. If the new version fails to load, the old one keeps running and the error is logged.

## manifest.json

```json
{ "name": "Agents", "slot": "right" }
```

| Field | Meaning | Default |
|---|---|---|
| `name` | The title of the panel and the name in error messages | the folder name |
| `slot` | Where the mod is shown; only `right` exists | `right` |
| `main` | The file to load, inside the mod's folder | `main.js` |
| `enabled` | `false` keeps the mod from loading | `true` |

## Your first mod

Each step adds one thing to the same mod. Keep nikol open: every save loads the mod again.

### 1. Show a line of text

Create the folder and two files:

```sh
mkdir -p ~/.config/nikol/mods/first
```

`~/.config/nikol/mods/first/manifest.json`:

```json
{ "name": "First", "slot": "right" }
```

`~/.config/nikol/mods/first/main.js`:

```js
import { register, ui } from "nikol";

register({
  render() {
    return ui.text("Hello from a mod");
  },
});
```

A panel titled "First" opens on the right with the text. `render` returns what to show, built from components such as `ui.text`. Change the text and save: the panel follows within about a second.

### 2. Use nikol's state

`render` gets nikol's state, and runs again whenever that state changes, such as when you open or switch a tab:

```js
register({
  render(state) {
    const workspace = state.workspaces.find((w) => w.active);
    if (!workspace) return null;
    return ui.text(`${workspace.name}: ${workspace.tabs.length} tabs`);
  },
});
```

[State](#state) below lists everything in it.

### 3. Respond to a click

Wrap components in `ui.button` to make them clickable. A click calls `event` with the button's id, and then `render` again. Keep what changes in a variable of the mod:

```js
let clicks = 0;

register({
  event(name, payload) {
    if (name === "click" && payload.id === "count") clicks++;
  },
  render() {
    return ui.button("count", [ui.text(`Clicked ${clicks} times`)]);
  },
});
```

### 4. Read a file and follow its changes

`start` runs once, after the mod is loaded. Read files there and in `event`, and ask nikol to watch the folder; `render` only builds the view from what you read:

```js
import { register, ui, readTextFile, watchFolder } from "nikol";

let note = null;
const read = () => { note = readTextFile("~/notes/today.txt"); };

register({
  start() {
    watchFolder("~/notes");
    read();
  },
  event(name) {
    if (name === "folder") read();
  },
  render() {
    return note === null ? null : ui.text(note);
  },
});
```

Returning `null` shows nothing, and the panel stays closed until the file exists. Run `mkdir -p ~/notes && echo hi > ~/notes/today.txt` and the panel opens; edit the file and the panel follows.

## How a mod runs

- `start(state)` runs once after the mod is loaded, `event(name, payload, state)` when something happens, and `render(state)` after `start`, after every `event`, and whenever nikol's state changes. Each is optional.
- `event` receives `"click"` with `{ id }`, `"folder"` with `{ path }` from `watchFolder`, and `"timer"` with `{ id }` from `timer.after`.
- The panel opens when `render` returns a tree and closes when it returns `null`. Each opening and closing resizes the terminal next to it, so keep showing the last tree rather than switching between a tree and `null` often.
- `render` runs often, so it should only build the view. Returning the very same object as last time tells nikol nothing changed, and it skips copying and reading the tree: build a new tree when your data changes, keep it in a variable, and return it.
- The whole API is also on the global `nikol` (`nikol.ui.text(...)`), which is handy for tests.

For complete mods, read `examples/mods/agents` (a tree of workspaces and tabs) and `examples/mods/hello` (state, clicks and timers).

### Imports

- `import { ... } from "nikol"` gives the API below.
- Relative imports load other files of the mod, such as `import { parse } from "./lib/parse.js"`. Imports that leave the mod's folder, and bare names other than `"nikol"`, fail to load.
- There is no Node.js, no npm and no browser: no `fs`, `process`, `fetch`, `setTimeout` or DOM. Use the API below. A bundler is not needed; if you use npm packages, bundle them into a single ES module file and point `main` at it.

## State

`state`, passed to every function, describes nikol's windows as plain JSON:

```json
{
  "workspaces": [
    {
      "id": 1,
      "name": "nikol",
      "active": true,
      "tabs": [
        {
          "id": 3,
          "name": "Claude Code",
          "directory": "/Users/me/src/nikol",
          "active": true,
          "session": "3ebfc2a0-dbc3-4249-8cba-0368c2577591",
          "agents": [{ "app": "claude-code", "name": "Fix the build", "status": "working", "unread": false, "message": "" }]
        }
      ]
    }
  ],
  "focused": true
}
```

- `session` is the session id of the coding agent running in the tab (Claude Code or Codex), or `null`. A plugin on the agent's side can write files named after it, which a mod then reads with `readTextFile`; that is how a mod can show, for example, the task plan of the agent in the shown tab.
- An agent's `status` is `working`, `blocked`, `done`, `error` or `idle`, from the status the agent reports to the terminal.
- Terminal titles are left out: some agents turn a spinner in theirs, and every turn would run `render` again.
- `focused` is whether the nikol window has focus.

## API

| Function | What it does |
|---|---|
| `register({ start, event, render })` | Registers the mod |
| `readTextFile(path)` | The file's text, or `null`. `path` may start with `~/`. Files outside your home folder, after following links, and files over 1 MB read as `null` |
| `listFolder(path)` | `[{ name, modified }]` (modified in milliseconds since 1970), or `null`; up to 1,000 entries; home folder only |
| `watchFolder(path)` | Sends a `"folder"` event when an entry of the folder is added, removed or written. Not recursive; up to 8 folders per mod; home folder only |
| `timer.after(millis, id)` | Sends a `"timer"` event with `id` once, after at least 125 ms. To repeat, call it again from the event |
| `run(name, args)` | Runs a nikol command. Mods may run `workspace.select` and `tab.select`, both with `{ id }` from the state; others are ignored |
| `console.log(...)` | Writes a line to the log (see Errors and logs), as do `info`, `warn`, `error` and `debug`; up to 100 lines of 1,000 characters per call |

## Components

Every component is a function on `ui` that returns a plain object, so a tree is just nested calls. Options are optional.

| Component | Options |
|---|---|
| `ui.column(children, options)` | `gap`, `padding` (dp, 0 to 64) |
| `ui.row(children, options)` | `gap`, `padding` |
| `ui.text(text, options)` | `style` (`body`, `heading`, `dim`), `maxLines`, `color` |
| `ui.dot(color, options)` | `size` (dp, 2 to 24), `filled` |
| `ui.progress(segments)` | `segments`: `[{ color, share }]`, drawn left to right with widths in proportion to `share` |
| `ui.item(title, options)` | One row of a list or tree: `note`, `dot` (a color), `size`, `filled`, `titleColor`, and its lines: `rails`, `branch`, `up`, `down` (below) |
| `ui.scroll(children, options)` | A list that scrolls vertically; `gap` |
| `ui.button(id, children)` | Its children, clickable; a click sends `"click"` with `{ id }` |
| `ui.spacer(size)` | Empty space of `size` dp |
| `ui.rail(rails, options)` | Tree lines on their own; `branch`. Prefer `ui.item` |

Colors are names, not values, so that a mod follows nikol's theme: `fg`, `dim`, `status.pending`, `status.inProgress`, `status.blocked`, `status.done` and `status.error`. An unknown name draws as `fg`.

Text is drawn as plain text: markup is never interpreted, and invisible formatting characters such as direction overrides are removed.

### Trees with `ui.item`

An item at depth `d` has `rails` of length `d`. Rows of `ui.item` sit with no gap between them, so the lines of consecutive items meet:

- `rails[i]` draws the line of depth `i` through the whole row: set it when the item's ancestor at depth `i` has a later sibling.
- `up` joins the dot to the previous sibling, `down` to the next one.
- `branch` draws the line from the parent's line to the dot; set it on the first child only, as the others hang from the child before them.

`rowsOf` and `rowView` in `examples/mods/agents/main.js` compute these for workspaces and their tabs.

## Limits

A mod that runs into a limit comes back as an error; it never stops nikol.

| Limit | Value | When it is reached |
|---|---|---|
| Loading a mod and its `start` | 2 s | the mod is stopped |
| Each `render` and `event` | 500 ms | the mod is stopped |
| Memory | 64 MB | the call fails with an out-of-memory error |
| Tree | 16 levels, 2,000 nodes, 1 MB of JSON | the tree is refused and the last one stays |

A stopped mod is loaded again when one of its files changes.

## Errors and logs

Errors and `console.log` lines go to `~/Library/Logs/nikol/mods.log`, one line each with the mod's name (also readable in Console.app); at 1 MB the file moves to `mods.log.1`. While the panel is open, the latest error also shows under the tree. A mod that fails before it ever draws does not open the panel, so check the log first when nothing appears.

## Testing a mod with node

Because the API is also a global, a mod can be tested with node by setting `globalThis.nikol` before importing it. Export the functions worth testing from `main.js`; nikol ignores the exports.

```js
// main.test.js, run with `node --test`; add {"type": "module"} in a package.json next to it
import assert from "node:assert/strict";
import { test } from "node:test";

globalThis.nikol = { register: () => {}, ui: {} };
const { tabNote } = await import("./main.js");

test("a tab without an agent shows its folder", () => {
  assert.equal(tabNote({ directory: "/src/nikol", agents: [] }), "/src/nikol");
});
```

A mod that uses `import ... from "nikol"` needs a module stub instead; using the global in a mod meant for node tests is simpler. `examples/mods/agents/main.test.js` is a full example.
