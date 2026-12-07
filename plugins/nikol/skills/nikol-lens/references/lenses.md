# Lenses

A lens is a small JavaScript program that draws a panel on the right of the Nikol window, the sidebar on its left, the footer under the terminal, or a popup that a key opens over the window, like a command palette. It reads what Nikol knows (workspaces, tabs, the agents in them) and files under your home folder, and builds its view from Nikol's own components. Nikol draws those components; a lens never draws by itself.

A lens runs with your rights: it can read any file under your home folder, and it can run the commands its manifest names in `permissions.exec`. Put in the lenses folder only lenses whose code you have read or whose author you trust.

`permissions` is not a promise of safety. It keeps a lens that names nothing, such as Nikol's own sidebar, from running programs or showing web pages even if a page or a file it reads takes over the JavaScript engine it runs in. A command with its arguments written out keeps a lens taken over to those arguments, with only the values it fills in left to the lens (see [Run a program](#run-a-program)); a command that takes any arguments lets it do anything, since most programs can run others from their arguments: `git -c alias.x='!<command>' x`, `sh -c`, `find -exec`, `docker run`. Even a fixed command does what its program does with the values a lens passes, such as `docker start` on any container. Each lens with `permissions` runs in a lens server of its own, so that one taken over gets only what its own manifest names.

Seven examples come with Nikol: `examples/lenses/agents` draws your workspaces and tabs as a tree with the state of the agent in each tab, `examples/lenses/hello` shows the state a lens receives, clicks and timers, with workspaces that fold under `ui.disclosure` and a Parts tab with the other components a lens holds a value for, `examples/lenses/containers` is a popup that lists your Docker containers with `exec` and starts or stops the one you pick (it needs `docker` on your PATH), `examples/lenses/footer` is the footer Nikol ships (see [The footer](#the-footer)), `examples/lenses/sidebar` is the sidebar Nikol ships (see [The sidebar](#the-sidebar)), `examples/lenses/preview` is a side lens that shows a dev server's page (see [Web pages](#web-pages)), and `examples/lenses/markdown` is a side lens that shows a Markdown file, with a popup that picks one of the files in the shown tab's repository (see [A side lens with a popup](#a-side-lens-with-a-popup)). Copy one into the lenses folder below and set `"enabled": true` in its manifest.

## Where lenses live

Each lens is a folder in `~/.config/nikol/lenses/` (`$XDG_CONFIG_HOME/nikol/lenses/` when `XDG_CONFIG_HOME` is set):

```
~/.config/nikol/lenses/agents/
  manifest.json
  main.js
```

Nikol runs one panel lens: the first folder, in name order, whose manifest is enabled and whose slot is `right`. To try another one, set `"enabled": false` in the others. It runs one footer lens and one sidebar lens the same way, from the folders whose slot is `footer` or `sidebar`. Popup lenses, whose slot is `popup`, run only while their popup is open, one at a time (see [A popup lens](#a-popup-lens)).

Nikol watches the lenses folder. Saving a file of the running lens loads it again within about a second, without restarting Nikol. If the new version fails to load, the old one keeps running and the error is logged.

## manifest.json

```json
{ "name": "Agents", "slot": "right" }
```

| Field | Meaning | Default |
|---|---|---|
| `name` | The title of the panel and the name in error messages | the folder name |
| `slot` | Where the lens is shown: `right` for the panel, `side` for the side of the terminal, `footer` for the footer, `sidebar` for the sidebar, `popup` for a popup | `right` |
| `main` | The file to load, inside the lens's folder | `main.js` |
| `enabled` | `false` keeps the lens from loading | `true` |
| `popup.width` | For a popup, its width in dp, from 320 to 1200 | `640` |
| `popup.maxHeight` | For a popup, the most of the window's height it may take, from 0.2 to 0.9 | `0.7` |
| `side.width` | For a side lens, the width in dp it opens at, from 280 to 640; the user can drag its edge within that range, and Nikol keeps the dragged width until it quits | `360` |
| `side.background` | For a side lens, `true` keeps it running while it is not shown | `false` |
| `sidebar.layout` | For a sidebar lens, `split` or `nested`: the layout `state.sidebar.layout` gives the lens, in place of the one chosen in Settings > Appearance, which then shows the lens's name and cannot be changed | the one in Settings |
| `button` | For a panel, side or popup lens, a button at the right end of the tab bar that opens and closes it: `icon` (a name from `ui.icon` or an SVG file of the lens, as for `ui.icon`), `label` (up to 12 characters; one of the two is needed) and `tooltip` | none |
| `permissions.exec` | The commands `exec` may run, up to 32, by name: each a `program` and its `args`, a list of up to 64 strings, where `"{name}"` takes a value and `"{name...}"` a list of them, or `"*"` for any (see [Run a program](#run-a-program)). A lens with none may not show `ui.terminal` either | none |
| `permissions.webview` | `true` lets the lens show `ui.webview` | `false` |

## Your first lens

Each step adds one thing to the same lens. Keep Nikol open: every save loads the lens again.

### 1. Show a line of text

Create the folder and two files:

```sh
mkdir -p ~/.config/nikol/lenses/first
```

`~/.config/nikol/lenses/first/manifest.json`:

```json
{ "name": "First", "slot": "right" }
```

`~/.config/nikol/lenses/first/main.js`:

```js
import { register, ui } from "nikol";

register({
  render() {
    return ui.text("Hello from a lens");
  },
});
```

A panel titled "First" opens on the right with the text. `render` returns what to show, built from components such as `ui.text`. Change the text and save: the panel follows within about a second.

### 2. Use Nikol's state

`render` gets Nikol's state, and runs again whenever that state changes, such as when you open or switch a tab:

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

Wrap components in `ui.button` to make them clickable. A click calls `event` with the button's id, and then `render` again. Keep what changes in a variable of the lens:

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

`start` runs once, after the lens is loaded. Read files there and in `event`, and ask Nikol to watch the folder; `render` only builds the view from what you read:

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

## A popup lens

A popup opens over the top of the window when you press its key, and closes on Esc, on its key again, on a click outside it, on any Nikol shortcut, and when another tab comes on screen. It is as tall as what it holds, up to `popup.maxHeight`; a `ui.scroll` in it shrinks so that what follows the list stays inside.

A popup lens is loaded each time its popup opens and dropped when it closes, so its variables start over and its timers and programs stop. A program still running when the popup closes is stopped, so a popup that runs something and then closes itself, such as one that opens a file with `open`, calls `popup.close()` from the program's `"exec"` event rather than right after `exec`. While it is open, the keys you press reach it as `"key"` events, except Esc and Nikol's shortcuts.

### Search as you type

A popup may hold a `ui.textField`, from its first tree on, since the popup has the keyboard from the moment it opens. There the field is a search box: it starts with the cursor after `value`, shows `placeholder` while empty, and sends `"change"` with `{ id, text }` each time its text changes. While the input method composes, such as Japanese before it is committed, it sends nothing, so a search does not run on a half-typed reading. The field keeps typing, the arrows left and right, Backspace, and the editing keys ⌘A, ⌘C, ⌘V, ⌘X and ⌘Z, even where Nikol uses one, such as ⌘V for paste; ↑, ↓, Page Up, Page Down, Tab and Return still reach the lens as `"key"` events, so that a list under the field moves and picks as before, and Esc closes the popup. ⌃A, ⌃E and the other Emacs keys of macOS text fields, and ⌥ with any key, go to the field unless they are one of Nikol's shortcuts.

```js
import { register, ui } from "nikol";

let query = "";
const fruits = ["apple", "banana", "cherry"];

register({
  event(name, payload) {
    if (name === "change") query = payload.text.toLowerCase();
  },
  render() {
    return ui.column([
      ui.textField("q", "", { placeholder: "Search fruit…" }),
      ...fruits.filter((fruit) => fruit.includes(query)).map((fruit) => ui.text(fruit)),
    ], { padding: 12, gap: 8 });
  },
});
```

To wait until typing stops before running a program, set a `timer.after` on each `"change"` and run it when the timer of the last change fires.

### Give it a key

The key that opens a popup is set in Nikol, not in the lens, so that Nikol can tell when two keys clash. Open Settings (⌘,), find the popup on the Keyboard page as "Open" and the lens's name, click its key and press the new one. The key goes into `settings.json`, next to the lenses folder (`~/.config/nikol/settings.json`):

```json
{
  "keys": [
    { "key": "cmd+shift+c", "command": "lens.popup.toggle", "args": { "id": "containers" } }
  ]
}
```

`id` is the name of the lens's folder. A key needs ⌘ (`cmd`), ⌥ (`alt`) or ⌃ (`ctrl`), with `shift` if you like. A key already in use is left out, and Settings says why; a change made by hand to `settings.json` takes effect when Nikol starts.

### Run a program

`exec` runs a command the manifest names and returns at once; when the program ends, an `"exec"` event brings what it printed. This popup shows the date and runs `date` again on `r`:

```js
import { register, ui, exec } from "nikol";

let now = "…";

register({
  start() {
    exec("date");
  },
  event(name, payload) {
    if (name === "exec") now = payload.error ?? payload.stdout.trim();
    if (name === "key" && payload.key === "r") exec("date");
  },
  render() {
    return ui.column([ui.text(now), ui.text("r  run again · esc  close", { style: "dim" })], { padding: 12, gap: 8 });
  },
});
```

with this in its manifest:

```json
"slot": "popup",
"permissions": { "exec": { "date": { "program": "date" } } }
```

The manifest names each command the lens may run, with its program and its arguments; the lens calls it by name. A command the manifest does not name is not run, and its `"exec"` event comes with the error `"permission-denied"`. Programs run in your home folder and are found through the PATH your login shell sets up, so those from Homebrew or Docker are found even when Nikol was opened from the Dock.

An argument that is only a name in braces, such as `"{id}"`, is a parameter: the lens passes its value by name, and it takes the place of that argument. `examples/lenses/containers` names these:

```json
"start": { "program": "docker", "args": ["start", "--", "{id}"] },
"stop": { "program": "docker", "args": ["stop", "--", "{id}"] }
```

and starts the container the user picks with `exec("start", { id })`. A value is one argument as it is, with no shell between, so `{ id: "a; b" }` reaches docker as `a; b`. A brace inside an argument is not a parameter, so `"{{json .}}"` stays as written. The values are text or numbers, and Nikol refuses the call with the error `"invalid-params"`, and writes why to its log, when a parameter is missing or not in the command, or a value:

- starts with `-`, which the program could read as an option. Put `--` before a parameter that may start with a dash, where the program allows it, or pass a path such as `./-file`.
- holds a control character, such as a newline, or is longer than 1024 characters.
- is a device under `/dev`, other than the tty of one of the lens's own `ui.terminal`s, which another tab's terminal would give the program the keys typed there.
- is a relative path that starts at `dev` or goes up with `..`, such as `dev/ttys001`, which another parameter could make a device, as `git -C {root}` does with `/`.

An argument that is only a name in braces followed by `...`, such as `"{folders...}"`, takes a list: the lens passes an array, and each of its values becomes one argument there, in order, with none for an empty array. A command that takes as many folders as the lens has names them that way, rather than taking any arguments:

```json
"roots": { "program": "sh", "args": ["-c", "for d; do git -C \"$d\" rev-parse --show-toplevel; done", "sh", "{folders...}"] }
```

and the lens calls it with `exec("roots", { folders: ["/Users/me/src/a", "/Users/me/src/b"] })`. Each value is checked as a value of its own is, below, a list holds at most 256 values, and a command's arguments at most 524,288 characters in all. A list parameter takes only an array, and any other parameter only one value, and a command that writes one name both as `{name}` and as `{name...}` is left out. Put a list last or after `--`, not after an option that takes a value: with `["-C", "{dirs...}", "status"]`, an empty list would make `status` the value of `-C`.

Nikol does not know which other values a program reads as more than a value, so write the command to keep them out: `less`, `more` and `vim` run a value starting with `+` as a command (`+!sh`), and compilers read one starting with `@` as a file of arguments. Put such a parameter after `--`, or name a program that does not read them.

The `"exec"` event names the command it answers and the values passed for its parameters, `{ command: "start", params: { id: "a1" } }`, so that the containers example knows which container finished without keeping a list of its own. Its `id` is the command's name too, unless the call gives one in its options, as `exec("viewer", { tty }, { id: "screen", timeout: 0 })` does; `exec.stop` and `exec.write` reach the programs started under that id.

`"args": "*"` lets the lens pass any arguments as a list, as in `exec("git", ["log", "-5"])`, with none of these checks. Use it only for a program the lens cannot run with fixed arguments and list parameters: it is the same as letting the lens run any program, as the start of this page says, and `nikol lens lint` warns of each such command. To use a shell, name `sh` that way and run it yourself: `exec("sh", ["-c", "ls | wc -l"])`.

## The footer

The footer is the bar under the terminal. Nikol ships a footer lens that shows the branch of the shown tab on the left, with a branch icon, and shortcuts you use often on the right; a click on a shortcut runs it. Its code is in `examples/lenses/footer`.

- **To change it,** copy `examples/lenses/footer` into the lenses folder as `footer` and edit it there. A footer lens of yours, under any folder name, runs instead of the shipped one.
- **To hide the footer,** create `~/.config/nikol/lenses/footer/manifest.json` holding only `{ "slot": "footer", "enabled": false }`. A folder named like a shipped lens stops the shipped one even when it is disabled, and with no footer lens running there is no bar.

A footer lens draws one line in a bar 32 dp high: return a `ui.row`, and use `ui.fill()` between what goes on the left and what goes on the right. The bar stays while the lens returns `null`, since the terminal would change height each time it came and went. Unlike a popup lens, a footer lens runs as long as the window is open. The shipped footer reads the branch from `.git/HEAD` with `readTextFile` and follows it with `watchFolder`, so it shows nothing for a repository outside your home folder.

## The sidebar

The sidebar, on the left of the window, is a lens too. Nikol ships a sidebar lens that lists your workspaces and the coding agents running in them, with the workers each agent started; its code is in `examples/lenses/sidebar`.

- **To change it,** copy `examples/lenses/sidebar` into the lenses folder as `sidebar` and edit it there, such as to add a line under each agent with the task plan a plugin on the agent's side writes (see `session` in [State](#state)). A sidebar lens of yours, under any folder name, runs instead of the shipped one.
- **To hide the sidebar,** create `~/.config/nikol/lenses/sidebar/manifest.json` holding only `{ "slot": "sidebar", "enabled": false }`. With no sidebar lens running there is no sidebar, and the tab bar starts beside the window's buttons.

A sidebar lens draws a column as tall as the window, under the title bar, as wide as the user drags it. Return a `ui.column`; columns and lists with a `grow` share the height, as the shipped sidebar's workspaces and agents each take half. Like the footer, it runs as long as the window is open, and the column stays while the lens returns `null`, since the terminal would change width each time it came and went.

Without a sidebar you could not reach your workspaces, so a sidebar lens of yours that fails to load, or is stopped for running too long, gives way to the shipped one, with a line under it saying why. It runs again once you save a fix.

- **Its layout.** `state.sidebar.layout` is `split` or `nested`, as chosen in Settings > Appearance, for a lens that offers both; the shipped one lists the agents below the workspaces with `split` and under their workspace with `nested`. A lens that draws only one can say so with `"sidebar": { "layout": "nested" }` in its manifest: every lens then gets that value, and Settings shows the choice as the lens's, which the user cannot change while it runs.
- **Renaming in place.** A sidebar lens may show `ui.textField` only in answer to a click, a menu item or a key, since the field takes the keyboard from the terminal as it shows. The shipped sidebar shows one when Rename is chosen in a workspace's menu and renames the workspace on `"submit"`.

## Side lenses

A side lens is shown under the tab bar, to the right of the terminal, down to the bottom of the window; the footer stays under the terminal alone. Only one is shown at a time. A side lens runs while it is shown, like a popup; one with `"background": true` runs as long as Nikol is open, shown or not, so it can keep working, such as an inbox that loads every few minutes and puts a dot on its button. Give it a `button` to show it from the tab bar:

```json
{ "name": "Inbox", "slot": "side", "side": { "width": 360, "background": true }, "button": { "icon": "inbox.svg", "label": "Inbox" } }
```

A click on its button shows it in place of the side lens shown before, and a click on the button of the one shown, or on the × at the right end of its title row, hides it. Nikol does not remember which was shown when it opens again. A side lens that returns `null` from `render` shows nothing even when it is chosen.

A side lens hears `"shown"` when its button shows it, and `"hidden"` when it is hidden again or another side lens takes its place; a lens loaded while it is shown hears `"shown"` right after `start`. Use them to start and stop what only matters on screen, such as a program that streams a picture, which `exec.stop` ends. A side lens without `background` is dropped once it is hidden: Nikol stops its programs started with `timeout: 0`, waits for the others to end, such as one it started on `"hidden"` to tidy up, and then drops it, so it starts over the next time it is shown.

### The title row

A panel or side lens shows its `name` in a row at the top. To put controls in that row, such as a switch or a reload button, return `ui.panel` from `render`, with the parts of the row in `header` and the rest of the tree in `body`:

```js
render() {
  return ui.panel({
    header: [ui.text("6", { style: "dim", grow: false }), ui.fill(), ui.switch("enabled", on)],
    body: ui.column([ui.text("Nothing waiting")]),
  });
}
```

The parts sit at the right end of the row unless a `ui.fill()` among them takes the width between, as above, where the count stays next to the name. The parts after the fill always keep their width, so a long name is shortened rather than pushing a switch out of the row. The row is one line high, so keep to small parts such as `ui.text`, `ui.icon`, `ui.button`, `ui.spinner` and `ui.switch`; a `ui.terminal`, `ui.webview` or `ui.markdown` there makes the tree invalid. `ui.panel` can only be the root of the tree. A popup or the footer, which have no title row, draws the header as a row above the body.

### A side lens with a popup

A side lens can also open as a popup: add a `popup` section to its manifest, as a popup lens has, and give the popup a key in Settings like any popup. A `button`, if the lens has one, shows and hides the side; the popup has none of its own. Without a button, the side is shown only from the popup and hidden with the × in its title row:

```json
{ "name": "Markdown", "slot": "side", "side": { "width": 560 }, "popup": { "width": 640, "maxHeight": 0.6 } }
```

The popup and the side run as two copies of the same code, each loaded and stopped as a popup or a side lens is, and they share no variables. `nikol.place` tells a copy where it runs, `"popup"` or `"side"`, so one file can draw both. The popup hands what the user picked to the side with `side.show(props)`, which shows the lens's own side, or leaves it shown, and sends the side copy an `"open"` event with `{ props }`:

```js
event(name, payload) {
  if (name === "key" && payload.key === "enter") {
    nikol.side.show({ file: chosen });
    nikol.popup.close();
  }
  if (name === "open") show(payload.props.file);
}
```

- `side.show` works only while the lens handles a `"click"`, a `"menu"` or a `"key"`, so that a side appears only as the answer to something you did; called from `start`, a timer or an `"exec"` event, it is ignored and the log says so. It shows only the lens's own side, never another lens's.
- `props` is a JSON object of at most 16 KB. The side hears `"open"` once it is loaded and shown, after `start` and `"shown"`.
- `data.read` and `data.write` reach the same folder from both copies, such as for the file the side showed last. Badges (`button.badge`, `dock.badge`) count only from the side.

## Header buttons

A panel or popup lens with `button` in its manifest gets a button at the right end of the tab bar:

```json
{ "name": "Containers", "slot": "popup", "button": { "icon": "play", "label": "Containers", "tooltip": "Docker containers" } }
```

The icon can be an SVG file of your own, next to the manifest:

```json
{ "name": "Inbox", "slot": "popup", "button": { "icon": "inbox.svg", "label": "Inbox" } }
```

A click opens the popup, where its key opens it, and closes it again; for the panel, a click hides it and shows it again while the lens keeps running. A hidden panel comes back when Nikol opens again.

## Web pages

A panel or side lens with `"permissions": { "webview": true }` in its manifest can show a web page with `ui.webview`, such as the preview of a dev server next to the terminal that runs it:

```js
render() {
  return ui.panel({
    header: [ui.fill(), ui.switch("dark", dark)],
    body: ui.webview("preview", { url: "http://localhost:5173", colorScheme: dark ? "dark" : "light" }),
  });
}
```

- **`url`** is loaded when it differs from the one the lens gave last time, so a link followed in the page stays while the lens renders again with the same `url`. Only `http` and `https` pages open, on any host. Without a `url` the page stays blank.
- **`colorScheme`**, `"light"` or `"dark"`, is what the page's CSS sees as `prefers-color-scheme`; without it the page follows the window. A page without its own dark styles stays light.
- **The page is kept** while the tree holds a web view with the same `id`, and ends when the tree no longer holds it, as when the side lens is hidden. A tree holds at most two web views. Popups and the footer show none.
- **What a page may do:** it cannot download files, use the camera or microphone, or open other windows; a link meant for a new window opens in the same view. Cookies and local storage are kept in a store of Nikol's own, shared by every lens's web views and separate from Safari's.
- **Keys** go to the page while it has the focus; Nikol's shortcuts still work, and a click on the terminal takes the focus back. Safari's Develop menu can open the Web Inspector on the page.

The page is drawn by the system over Nikol's window, so it is meant for a quick look; for real work in a page, open it in a browser.

## How a lens runs

- `start(state)` runs once after the lens is loaded, `event(name, payload, state)` when something happens, and `render(state)` after `start`, after every `event`, and whenever Nikol's state changes. Each is optional.
- `event` receives `"terminal"` with `{ id, tty }` when a `ui.terminal` starts, `"click"` with `{ id }`, `"menu"` with `{ id, item }` when an item of a button's menu is chosen, `"folder"` with `{ path }` from `watchFolder`, `"timer"` with `{ id }` from `timer.after`, `"exec"` from `exec` (below), `"change"` with `{ id, text }` from a popup's text field and with `{ id, value }` from a `ui.slider`, `"select"` with `{ id, item }` when an item of `ui.tabs` or `ui.select` is chosen, `"open"` with `{ props }` in a side lens opened by `side.show` (see [A side lens with a popup](#a-side-lens-with-a-popup)), and, in a popup, `"key"` with `{ key, shift, cmd, alt, ctrl }`. `key` is a lowercase letter or digit, a symbol such as `/`, or a name: `up`, `down`, `left`, `right`, `enter`, `tab`, `space`, `backspace`, `delete`, `home`, `end`, `pageup`, `pagedown`, `f1` to `f12`.
- The panel opens when `render` returns a tree and closes when it returns `null`. Each opening and closing resizes the terminal next to it, so keep showing the last tree rather than switching between a tree and `null` often.
- `render` runs often, so it should only build the view. Returning the very same object as last time tells Nikol nothing changed, and it skips copying and reading the tree: build a new tree when your data changes, keep it in a variable, and return it.
- The whole API is also on the global `nikol` (`nikol.ui.text(...)`), which is handy for tests.

For complete lenses, read `examples/lenses/agents` (a tree of workspaces and tabs) and `examples/lenses/hello` (state, clicks, timers and workspaces that fold).

### Imports

- `import { ... } from "nikol"` gives the API below.
- Relative imports load other files of the lens, such as `import { parse } from "./lib/parse.js"`. Imports that leave the lens's folder, and bare names other than `"nikol"`, fail to load. So do imports with a `type` attribute, such as `import data from "./data.json" with { type: "json" }`: read data files with `readTextFile` instead.
- There is no Node.js, no npm and no browser: no `fs`, `process`, `fetch`, `setTimeout` or DOM. Use the API below. A bundler is not needed; if you use npm packages, bundle them into a single ES module file and point `main` at it.
- Lenses run in QuickJS, which has standard JavaScript such as `Date`, `JSON`, `Map` and promises, but not `Intl`; format dates and numbers yourself.
- Nikol loads only `main` and the files it imports. Other files in the lens's folder, such as tests and a `package.json`, are left alone, though saving one loads the lens again.

## State

`state`, passed to every function, describes Nikol's windows as plain JSON:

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
          "agents": [{ "app": "claude-code", "name": "Fix the build", "status": "working", "unread": false, "message": "", "since": 1764806400000, "children": [] }],
          "group": 3,
          "shown": true,
          "place": "nikol",
          "branch": "develop",
          "startedBy": null,
          "idleWorkers": 0,
          "app": "claude-code"
        }
      ]
    }
  ],
  "focused": true,
  "sidebar": { "layout": "split" }
}
```

- A tab split into panes lists each pane as a tab of its own, so that each has its own agents and `session`. `group` is the same number for the panes of one tab in the tab bar (the `id` of its first pane), and `null` for a worker, which is not in the tab bar. `shown` is whether the pane is on screen: every pane of the tab on screen is, while `active` is the one pane of each workspace that takes input when it shows.
- `place` and `branch` are what the header over the pane shows: the repository its shell is in (`nikol/.claude/worktrees/fix` in a worktree of `nikol` inside it), or the folder's name outside a repository, and the branch checked out there, or the first 7 characters of the commit when no branch is. Both are `null` until the shell reports its directory, and `branch` is `null` outside a repository. Nikol takes the directory from the shell, so a program that changes its own directory after it starts does not move them.
- `session` is the session id of the coding agent running in the tab (Claude Code or Codex), or `null`. A plugin on the agent's side can write files named after it, which a lens then reads with `readTextFile`; that is how a lens can show, for example, the task plan of the agent in the shown tab.
- An agent's `status` is `working`, `blocked`, `done`, `error` or `idle`, from the status the agent reports to the terminal. `since` is when it entered that status, in milliseconds since 1970, or `null`; `ui.age(since)` shows how long ago that was. `children` are the agents it runs itself, such as Claude Code's subagents, in the same shape.
- A worker, a tab that an agent started with `nikol agent`, has the `id` of that agent's tab in `startedBy`; other tabs have `null`. `idleWorkers` counts the workers of a tab's agent that are done, which `run("agent.run.closeIdle", { id })` closes.
- `app` is the coding agent running in the tab, as an agent's `app`, or for a worker that has not reported yet the agent it was started with; `null` otherwise. It lets a tab without `agents` show its agent's icon, such as a worker waiting at a trust prompt.
- `sidebar.layout` is how the sidebar lays out the agents: `split`, in a list of their own below the workspaces, or `nested`, under the workspace each runs in. It is the layout chosen in Settings > Appearance, unless the running sidebar lens's manifest sets `sidebar.layout`.
- Every field is present in every state, with `null`, `0`, `false` or `[]` when there is nothing to show.
- `keys` lists Nikol's shortcuts with the keys set now, as Settings shows them: `{ command, description, key }`, where `key` is `null` for a shortcut without a key, such as `{ "command": "app.shortcuts.toggle", "description": "Show shortcuts", "key": "⌘/" }`. A popup's key has `command` `lens.popup.toggle` and the lens's folder name in `id`.
- Terminal titles are left out: some agents turn a spinner in theirs, and every turn would run `render` again.
- `focused` is whether the Nikol window has focus.

## API

| Function | What it does |
|---|---|
| `register({ start, event, render })` | Registers the lens |
| `home` | Your home folder as an absolute path, such as `/Users/me`, for working with the absolute paths Nikol gives, such as showing a tab's `directory` `/Users/me/src/nikol` as `~/src/nikol`. Paths given to Nikol may start with `~/` without it |
| `readTextFile(path)` | The file's text, or `null`. `path` is absolute or starts with `~/`. Files outside your home folder, after following links, and files over 1 MB read as `null` |
| `listFolder(path)` | `[{ name, modified, folder }]`, or `null` when the folder cannot be read; home folder only. `modified` is in milliseconds since 1970, and `folder` is true for a folder or a link to a folder in your home folder. Hidden entries such as `.DS_Store` are included, in no particular order, so sort them yourself; above 1,000 entries, which 1,000 are listed is not defined. A link is listed with its own time, and a broken link is listed too. A folder macOS protects, such as Downloads, Documents or Desktop, reads as `null` until Nikol is allowed to read it in System Settings > Privacy & Security |
| `watchFolder(path)` | Sends a `"folder"` event when an entry of the folder is added, removed or written. Not recursive; up to 8 folders per lens; home folder only |
| `timer.after(millis, id)` | Sends a `"timer"` event with `id` once, after at least 125 ms. To repeat, call it again from the event |
| `run(name, args)` | Runs a Nikol command. Lenses may run `workspace.select` and `tab.select`, both with `{ id }` from the state, `lens.popup.toggle` with the popup lens's folder name as `{ id }`, `clipboard.write` with `{ text }`, and `app.shortcuts.toggle`, `app.settings.open`, `tab.create`, `workspace.create`, `workspace.next` and `workspace.previous` with `{}`. While the lens handles a `"click"`, a `"menu"`, a `"key"`, a `"change"`, a `"submit"` or a `"cancel"`, it may also run `workspace.close` and `tab.close` with `{ id }`, `workspace.rename` with `{ id, name }`, `agent.run.closeIdle` with the `{ id }` of the tab whose agent started the workers, and `agent.resume` (below); closing a workspace ends its programs without asking, as its Close in the sidebar does, and closing the last one quits Nikol, and closing a tab asks first while an agent runs in it. Others are ignored |
| `run("agent.resume", { app, session, directory, workspace, title })` | Resumes a coding agent's session in a new tab, as Nikol does for your tabs when it starts again; only while the lens handles what the user did, as for `workspace.close`, so that a timer or a new state cannot start an agent. `app` is `claude-code` or `codex`, as an agent's `app` in the state, and `session` the session's id, such as `3ebfc2a0-dbc3-4249-8cba-0368c2577591`. The tab's shell starts in `directory`, an absolute path, and Nikol types `claude --resume <session>` (or `codex resume <session>`) into it, so you see what runs and it stays in the shell's history; nothing else from the lens is typed. The tab opens in the workspace whose `id` is `workspace`, or in a new workspace when it is `null` or that workspace has gone. `title`, if given, names the tab until the agent names itself. When `directory` is not a folder, or the session is open in a tab, which the state's `session` shows, no tab opens and a notice under the lens's name says why: the agent would not find its session elsewhere, and a second agent on one session would write to it beside the first, or run a worker's conversation with your own permissions. Select that tab with `tab.select` instead. One click or key resumes one session; a second `agent.resume` while the lens handles it is ignored. Nikol cannot tell a worker's session from an earlier launch apart from yours, but Claude Code workers keep no session unless Save workers' history is on in the settings |
| `exec(command, params, { id, timeout, input })` | Runs the `command` the manifest names, with `params` (an object of the parameters' values, or for a command with `"args": "*"`, an array of arguments; see [Run a program](#run-a-program)), and sends an `"exec"` event when it ends: `{ id, command, params, code, stdout, stderr, truncated, error }`. `id` is the one given in the options, or `command` when none is; `params` holds the values passed for the command's parameters, a list parameter's as an array, up to 8,192 characters of them in all, after which a value is null and a list is cut, and is null for a command with `"*"` or one the manifest does not name. `error` is null, or `"permission-denied"` (the manifest's `permissions.exec` does not name `command`, so Nikol did not run it; the log says which command), `"invalid-params"` (a parameter is missing, not in the command, or has a value Nikol refuses; the log says why), `"not-found"`, `"timeout"`, `"busy"` (four programs of the lens are already running), `"stopped"` (by `exec.stop`) or another reason, and `code` is null then. The event comes when the program ends, even if a child it left running in the background, such as a device it booted, still holds its output; what the child prints later is not in the event. `timeout` is in milliseconds, 15,000 when left out and at most 120,000; `0` lets the program run until the lens stops it or is unloaded, such as a viewer that keeps streaming. The program reads nothing from its input unless `input` is true, which lets `exec.write` send it text |
| `exec.write(id, text)` | Writes `text` to the input of the programs started under `id` with `input: true`, such as a key a viewer reads. It returns at once; what a program that reads nothing has not taken in is dropped once 1 MB or 256 writes wait |
| `exec.stop(id)` | Ends the programs started under `id`, with their children; each sends its `"exec"` event with the error `"stopped"` |
| `data.read(path)`, `data.write(path, text)` | Read and write the lens's own files, in `~/Library/Application Support/nikol/lens-data/` under a folder named like the lens's folder, such as which items were marked done. `path` is relative to that folder; `write` replaces the file whole, makes the folders it needs, and returns whether it worked; `read` returns the text or `null`. Up to 1 MB per file |
| `clipboard.write(text)` | Puts `text` on the clipboard; the same as `run("clipboard.write", { text })`. Calls a lens makes reach Nikol in order, so a `popup.close()` right after it does not lose the text |
| `notice.show(text)` | Shows `text` in a notice at the bottom right of the window, under the lens's name and a "lens" label, for three seconds of the window having focus, such as "Copied the link" after a click; a click or its × takes it away. It runs only while the lens handles a click, a menu item or a key, and once for each, so that a lens cannot show notices on its own. Invisible formatting characters are removed and the text is cut at 200 characters; at most three of the lenses' notices show at once, the oldest going first |
| `button.badge(on)` | Shows a dot on the lens's header button while `on` is true, such as for unread items; it goes when the lens is loaded again |
| `dock.badge(count)` | Shows `count` on Nikol's icon in the Dock, such as the number of unread items; `0` takes it away. The Dock shows the sum of every lens's count unless "Show lenses' counts on the Dock icon" is turned off in the settings, plus the number of tabs whose agent waits for an answer unless "Show waiting agents on the Dock icon" is turned off in the settings, and `999+` above 999. A count that is not a whole number above zero counts as `0`. A lens's count goes when it is loaded again, disabled, removed, fails to load or is stopped for running too long; a popup lens is unloaded when its popup closes, so a lens that keeps a count shown belongs in another slot |
| `popup.close()` | Closes the popup the lens is drawing; a panel lens cannot close a popup |
| `place` | Where this copy of the lens runs: `"right"`, `"side"`, `"footer"`, `"sidebar"` or `"popup"`. A side lens with a `popup` section runs as `"popup"` in its popup (see [A side lens with a popup](#a-side-lens-with-a-popup)) |
| `side.show(props)` | Shows the lens's own side, leaving it shown when it already is, and sends it an `"open"` event with `props`, a JSON object of at most 16 KB. Only a side lens has a side, and only while it handles a `"click"`, a `"menu"` or a `"key"` |
| `console.log(...)` | Writes a line to the log (see Errors and logs), as do `info`, `warn`, `error` and `debug`; up to 100 lines of 1,000 characters per call |

## Components

Every component is a function on `ui` that returns a plain object, so a tree is just nested calls. Options are optional. The [component catalog](https://mataku.github.io/nikol/lens/) runs an example of each in the browser, drawn by Nikol's own views.

| Component | Options |
|---|---|
| `ui.column(children, options)` | `gap`, `padding`, `paddingX`, `paddingY`, `paddingLeft` and `paddingRight` (dp, 0 to 64; multiples of 4 match Nikol's own spacing; they replace `padding` on their sides, as for `ui.row`), `grow` (1 to 10): in a column, columns and lists with a `grow` share the height left in proportion to it, `align` (`start`, `center`, `end`): where children narrower than the column sit, `start` unless given; with `center` or `end` the column takes the width it is given, so that there is room to place them |
| `ui.row(children, options)` | `gap`, `padding`, `paddingX`, `paddingY`, `paddingLeft` and `paddingRight` (dp, 0 to 64; when given, `paddingX` and `paddingY` replace `padding` on the left and right or the top and bottom, and `paddingLeft` and `paddingRight` replace either on their own side, such as a little less on the right alone), `height` (dp; a row with a height centres its children in it), `align` (`top`, `center`, `bottom`): where children shorter than the row sit, `top` unless given. `center` centres them without a fixed height, such as a time and a button beside a title of one or two lines |
| `ui.text(text, options)` | `style` (`body`, `heading`, `dim`, `label`: small and semibold, as the sidebar's headings, `note`: smaller than `dim`, as the message under an agent's name), `maxLines`, `color`, `opacity` (0 to 1), `bold`, `width` (dp; longer text ends in "…"), `align` (`start`, `end`), `grow`, `lineHeight` (a multiple of the font size, from 0.8 to 3; without it, the font's own line height). In a row, a text without `width` shares the width left with the others unless `grow` is `false` |
| `ui.dot(color, options)` | `size` (dp, 2 to 24), `filled` |
| `ui.progress(segments, options)` | `segments`: `[{ color, share }]`, drawn left to right with widths in proportion to `share`. `gap`: the space between segments (dp, 0 to 16), one pixel unless given; segments too narrow for it sit with none |
| `ui.item(title, options)` | One row of a list or tree: `note`, `dot` (a color), `size`, `filled`, `titleColor`, `maxLines` and `noteMaxLines` (lines of the title and the note, 2 each unless given; 0 for no limit), `lineHeight` (as for `ui.text`, for both the title and the note), `padding` (dp above and below, 0 to 32, 4 unless given; set it rather than a `gap` around items, since the lines between dots run through it and would break at a gap), and its lines: `rails`, `branch`, `up`, `down` (below) |
| `ui.scroll(children, options)` | A list that scrolls; `orientation` (`vertical`, `horizontal`), `vertical` unless given, `gap`, `reveal`, the id of a button inside to scroll into view, such as the selected row, and `grow` (1 to 10): lists with a `grow` share the space left along their parent in proportion to it, the height in a column and the width in a row, however much each holds, as the sidebar's two lists each take half; without it a vertical list is as tall as what it holds, up to the height left. A horizontal list is as tall as its tallest child and as wide as what it holds, up to the width left, and scrolls with a trackpad or with Shift and the mouse wheel. Each part in it is as wide as what it holds, so a text there does not share a width and a part that spans the width, such as `ui.progress` or `ui.divider`, has none; it cannot hold a terminal, a web view or a Markdown view |
| `ui.button(id, children, options)` | Its children, clickable; a click sends `"click"` with `{ id }`. `selected` marks it, `tooltip` shows a short text under the mouse. `menu`, `[{ id, label }]` of up to 16 items, opens on a right click in a panel or side lens and sends `"menu"` with `{ id, item }`, the button's id and the item's. `joinAbove` and `joinBelow` square the corners on that side, so that selected buttons one under another read as one. A button inside another takes its own clicks |
| `ui.spacer(size)` | Empty space of `size` dp |
| `ui.fill()` | Takes the width left in a row, so that what follows it sits at the right end; nothing in a column |
| `ui.icon(name, options)` | One of Nikol's icons, `play`, `stop`, `reload`, `branch`, `plus`, or an SVG file in the lens's folder, named by a path from the folder ending in `.svg` (`icons/inbox.svg`); `size` (dp), `color`, `opacity` (0 to 1) |
| `ui.spinner(options)` | A turning mark for work in progress; `size`, `color`, `track` (the color of the ring it turns on), `stroke` (the line's width over the ring's, 0.05 to 0.4, 0.16 unless given). Nikol turns it, so the lens does not render to animate it |
| `ui.agentIcon(app)` | The icon Nikol shows for a coding agent, by an agent's `app` from the state, 14 dp square; your own icons in Nikol's icon folder are used, as in the sidebar. Nothing for an app Nikol has no icon for |
| `ui.age(since, options)` | How long ago `since` (milliseconds since 1970, such as an agent's `since`) was, in its largest whole unit, such as `5m`, `2h` or `3d`, and nothing under a minute; `color`, `dim` unless given. Nikol keeps it current, so the lens does not render to update it |
| `ui.divider()` | A thin line across |
| `ui.panel({ header, body, paddingX, paddingLeft, paddingRight })` | The root of a panel or side lens's tree, with `header` in the title row next to the lens's name and `body` below; see [The title row](#the-title-row). `paddingX` is the space left and right of `body` (dp, 0 to 64), 16 unless given, which lines the body up with the lens's name; `paddingLeft` and `paddingRight` replace it on their own side. A smaller value lets a list's rows, and the highlight a button shows under the mouse, reach closer to the panel's edges. In a popup or the footer, which have no title row, `header` sits on a row above `body`, and the same space is left beside both, none unless given, so that every line of the popup starts at one place |
| `ui.disclosure(id, open, children)` | A header that opens and closes what follows it: a chevron, pointing down when `open` and right otherwise, beside `children`, which stack as in a column, such as a title, a `ui.progress` bar and a line of counts. A click anywhere on it sends `"click"` with `{ id }`, as `ui.button` does, unless it lands on a button inside; the lens flips its own value, renders again, and puts what the header opens after it only while open, so that Nikol holds nothing of it and it may be any part. What it opens is not indented. Its `children` cannot hold a terminal, a web view, a Markdown view or another disclosure. It never takes the keyboard focus |
| `ui.switch(id, on)` | An on/off switch drawn as macOS draws one, showing `on`; a click sends `"click"` with `{ id }`, and the lens flips its own value and renders again. It never takes the keyboard focus, so keys keep going to the terminal |
| `ui.textField(id, value, options)` | A one-line text field that takes the keyboard as soon as it shows, for a sidebar or popup lens only; elsewhere the tree is invalid. `placeholder` is shown while it is empty. In a popup it is a search box (see [Search as you type](#search-as-you-type)); in the sidebar it holds `value`, all of it selected, and Return sends `"submit"` with `{ id, text }`, as does a click elsewhere, and Escape sends `"cancel"` with `{ id }`; until then keys go to the field rather than the terminal. A tree holds at most one. The shipped sidebar renames a workspace this way |
| `ui.terminal(id)` | A terminal that takes the height left in its column, for a panel or side lens. Nikol starts it with nothing running in it and sends `"terminal"` with `{ id, tty }`; hand the tty to a program you run with `exec`, as a parameter such as `"{tty}"`, which draws into it and reads clicks and keys from it. Only a lens whose manifest names commands in `permissions.exec` may show one. The terminal ends when the tree no longer holds it, and a lens loaded again gets new ones |
| `ui.webview(id, options)` | A web page that takes the height left in its column, for a panel or side lens with `"permissions": { "webview": true }`; `url` and `colorScheme`. See [Web pages](#web-pages) |
| `ui.markdown(id, text)` | A Markdown document, GitHub's flavour, that takes the height left in its column and scrolls by itself, for a panel or side lens; a popup or the footer shows none. It keeps its scroll while `id` stays, so give each file its own `id`. Headings, emphasis, code, lists, task lists, quotes, tables and rules are drawn; HTML is shown as written and an image as its alt text, since a document may come from anyone. A click on an `https` link asks before opening it in your browser; other links do not open. Text past 512 K characters is cut. A tree holds at most one, and none in a panel's header |
| `ui.tabs(id, selected, items)` | A segmented control: `items`, `[{ id, label }]` of up to 8, labels of up to 24 characters, with the item whose id is `selected` raised. A click on another item sends `"select"` with `{ id, item }`, and the lens changes what it shows and renders again. Not in the footer |
| `ui.select(id, selected, items)` | A popup button that shows the item whose id is `selected` and lists `items`, `[{ id, label }]` of up to 32; choosing one sends `"select"` with `{ id, item }`. Not in a popup, which would close on the click in the list, nor in the footer. It never takes the keyboard focus |
| `ui.checkbox(id, checked, label)` | A checkbox showing `checked`, with an optional `label` beside it; a click on the box or the label sends `"click"` with `{ id }`, as `ui.switch` does. It never takes the keyboard focus |
| `ui.badge(text, options)` | A short label of one line, up to 16 characters, in a rounded frame: `color` (`dim` unless given), `filled` (a tint of the color behind the text instead of the frame) |
| `ui.card(children, options)` | A rounded surface around `children`, which stack as in a column, as the groups of the settings window: `padding` (dp, 0 to 32, 12 unless given), `gap` (dp, 0 to 64). It cannot hold a terminal, a web view or a Markdown view, and does not fit the footer |
| `ui.circularProgress(value, options)` | How much of something is done, as an arc over a ring from the top, clockwise: `value` (0 to 1), `size` (dp, 8 to 48, 14 unless given), `color` (`status.inProgress` unless given), `track`, `stroke` (as for `ui.spinner`). It never moves; `ui.spinner` is the one that turns |
| `ui.slider(id, value, options)` | A slider from `min` to `max` (whole numbers from -10,000 to 10,000; 0 and 100 unless given) in steps of `step` (1 unless given, and at least a thousandth of the range); moving it sends `"change"` with `{ id, value }`. A drag sends many values, and the ones the lens has not had time for are merged into the last. The knob stays where it was dragged until the lens gives another `value`. It never takes the keyboard focus |
| `ui.link(text, url)` | `text` that opens `url` in your browser after asking, as a link in `ui.markdown` does; only `https` links open, and any other `url` draws as plain text |
| `ui.rail(rails, options)` | Tree lines on their own; `branch`. Prefer `ui.item` |

### SVG icons

A lens's own icons are SVG files in its folder. Nikol draws only the shape of an SVG, in the icon's `color` (`dim` on a header button), so that the icon follows the theme as Nikol's own do; the colors in the file are not used, and an icon drawn in `currentColor` works as it is. A file must sit inside the lens's folder, also after symbolic links are followed, and be at most 64 KiB; images inside an SVG are not drawn. A tree with an icon that cannot be read shows an error, and a header button whose icon cannot be read keeps only its label, or is not shown without one. Nikol reads the file again when it changes.

Colors are names, not values, so that a lens follows Nikol's theme: `fg`, `dim`, `status.pending`, `status.inProgress`, `status.blocked`, `status.done` and `status.error`. An unknown name draws as `fg`.

Text is drawn as plain text: markup is never interpreted, and invisible formatting characters such as direction overrides are removed.

### Trees with `ui.item`

An item at depth `d` has `rails` of length `d`. Rows of `ui.item` sit with no gap between them, so the lines of consecutive items meet:

- `rails[i]` draws the line of depth `i` through the whole row: set it when the item's ancestor at depth `i` has a later sibling.
- `up` joins the dot to the previous sibling, `down` to the next one.
- `branch` draws the line from the parent's line to the dot; set it on the first child only, as the others hang from the child before them.

`rowsOf` and `rowView` in `examples/lenses/agents/main.js` compute these for workspaces and their tabs.

## Limits

A lens that runs into a limit comes back as an error; it never stops Nikol.

| Limit | Value | When it is reached |
|---|---|---|
| `manifest.json` | 64 KB | the lens is not loaded, and the log says why |
| `main` and each file it imports | 8 MB, inside the lens's folder | the lens is not loaded, or the import fails |
| Loading a lens and its `start` | 2 s | the lens is stopped |
| Each `render` and `event` | 500 ms | the lens is stopped |
| Memory | 64 MB | the call fails with an out-of-memory error |
| Tree | 16 levels, 2,000 nodes, 1 MB of JSON | the tree is refused and the last one stays |
| Programs from `exec` | 4 at once, 120 s each unless `timeout` is `0`, 1 MB of `stdout` and of `stderr` | `"busy"` or `"timeout"`, or the output is cut and `truncated` is true |
| Terminals from `ui.terminal` | 4 in a tree | the tree is refused and the last one stays |
| Documents from `ui.markdown` | 1 in a tree, 512 K characters each | the tree is refused, or the text is cut and the view says so |
| Timers from `timer.after` | 64 waiting at once | the timer is not set |

A stopped lens is loaded again when one of its files changes.

## Errors and logs

Errors and `console.log` lines go to `~/Library/Logs/nikol/lenses.log`, one line each with the lens's name (also readable in Console.app); at 1 MB the file moves to `lenses.log.1`. While the panel is open, the latest error also shows under the tree. A lens that fails before it ever draws does not open the panel, so check the log first when nothing appears.

## Checking lenses without Nikol

`nikol lens lint` checks the manifests in the lenses folder Nikol reads, without Nikol running, so it also works on a dotfiles checkout before it is linked. Give it another lenses folder, or one lens's folder, to check that instead: `nikol lens lint ~/dotfiles/nikol/lenses`. It prints one line per problem with the file, and exits with 1 when it finds any, so a script or CI can run it. It reports a manifest that is not JSON or is larger than 64 KB, a field or value Nikol does not know or would change (such as a `popup.width` above 1200, which Nikol shows as 1200), a section the slot does not read, a `main` or SVG icon that is missing or leads outside the lens's folder, a folder without a `manifest.json`, a panel, footer or sidebar lens that never loads because another one comes first in name order, and a command that `permissions.exec` does not name, parameters a command lacks or does not take, or a `ui.webview` or `ui.terminal` without the permission it needs, in `main` and the files it imports. A command is found where `exec` is called, as `nikol.exec`, as imported from `"nikol"` or destructured from `nikol`, under any name, with the command written as text or as a constant the lens's files give one value, such as `const START = "start"`; a command `permissions.exec` does not name comes with the shape to name it in, and its parameters are read from an object written in the call, such as `{ id }` or `{ id: row.id }`. A command built at run time, such as one taken from an object, or parameters passed in a variable, are not checked; Nikol refuses them when they run and writes the reason to its log. A command with `"args": "*"` is printed as a warning, which does not make the lint fail. A disabled lens needs no `main`. It also loads the `main` of each enabled lens as Nikol does, with its imports and the same limits, and reports one that does not load, such as a syntax error or a missing import, takes longer than 2 s, or never calls `nikol.register`. It runs no `start`, `render` or `event`, and while the file loads, every function of `nikol` that reads, writes or runs something does nothing and returns `null` (`home` is still your home folder), so a lens whose top-level code needs a file it reads may be reported though Nikol loads it; read files in `start` instead.

## Testing a lens with node

Because the API is also a global, a lens can be tested with node by setting `globalThis.nikol` before importing it. Export the functions worth testing from `main.js`; Nikol ignores the exports.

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

A lens that uses `import ... from "nikol"` needs a module stub instead; using the global in a lens meant for node tests is simpler. `examples/lenses/agents/main.test.js` is a full example.

## Writing lenses with a coding agent

The `nikol-lens` agent skill in this repository gives a coding agent this guide and the example lenses, so that it can write a lens in any folder, such as a dotfiles repository, without a checkout of Nikol. It does not need the `nikol` command, but runs `nikol lens lint` on the lens when the command is on your `PATH`.

In Claude Code:

```
/plugin marketplace add mataku/nikol
/plugin install nikol@nikol
```

In Codex:

```sh
codex plugin marketplace add mataku/nikol --sparse .claude-plugin --sparse plugins/nikol
codex plugin add nikol@nikol
```

For other agents, with [skills](https://github.com/vercel-labs/skills):

```sh
npx skills add mataku/nikol
```

The skill does not grant itself any permissions, so your agent's usual permission rules apply to each file it writes and each command it runs.
