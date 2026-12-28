# Lens basics

## What a lens may do

A lens runs with your rights: it can read any file under your home folder, it can run the commands its manifest names in `permissions.exec`, and with `permissions.directory` it can open a tab or a workspace in a folder it names. Put in the lenses folder only lenses whose code you have read or whose author you trust.

`permissions` is not a promise of safety. It keeps a lens that names nothing, such as Nikol's own sidebar, from running programs or showing web pages even if a page or a file it reads takes over the JavaScript engine it runs in. A command with its arguments written out keeps a lens taken over to those arguments, with only the values it fills in left to the lens (see [Run a program](programs.md)); a command that takes any arguments lets it do anything, since most programs can run others from their arguments: `git -c alias.x='!<command>' x`, `sh -c`, `find -exec`, `docker run`. Even a fixed command does what its program does with the values a lens passes, such as `docker start` on any container. Each lens with `permissions` runs in a lens server of its own, so that one taken over gets only what its own manifest names.

## Where lenses live

Each lens is a folder in `~/.config/nikol/lenses/` (`$XDG_CONFIG_HOME/nikol/lenses/` when `XDG_CONFIG_HOME` is set):

```
~/.config/nikol/lenses/agents/
  manifest.json
  main.js
```

Nikol runs one panel lens: the first folder, in name order, whose manifest is enabled and whose slot is `right`. To try another one, set `"enabled": false` in the others. It runs one footer lens, one sidebar lens and one header lens the same way, from the folders whose slot is `footer`, `sidebar` or `header`. Popup lenses, whose slot is `popup`, run only while their popup is open, one at a time (see [A popup lens](popup.md#a-popup-lens)).

Nikol watches the lenses folder. Saving a file of the running lens loads it again within about a second, without restarting Nikol. If the new version fails to load, the old one keeps running and the error is logged.

## manifest.json

```json
{ "name": "Agents", "slot": "right" }
```

| Field | Meaning | Default |
|---|---|---|
| `name` | The title of the panel and the name in error messages | the folder name |
| `slot` | Where the lens is shown: `right` for the panel, `side` for the side of the terminal, `footer` for the footer, `sidebar` for the sidebar, `header` for the buttons at the right end of the tab bar, `popup` for a popup | `right` |
| `main` | The file to load, inside the lens's folder | `main.js` |
| `enabled` | `false` keeps the lens from loading | `true` |
| `popup.width` | For a popup, its width in dp, from 320 to 1200 | `640` |
| `popup.maxHeight` | For a popup, the most of the window's height it may take, from 0.2 to 0.9 | `0.7` |
| `side.width` | For a side lens, the width in dp it opens at, from 280 to 640; the user can drag its edge within that range, and Nikol keeps the dragged width until it quits | `360` |
| `side.background` | For a side lens, `true` keeps it running while it is not shown | `false` |
| `side.closeButton` | For a side lens, whether its title row ends in a × that hides it. A lens with a `button` hides from that button, so it has no × unless this is `true` or the header lens leaves its button out; a lens without one always has the ×, its only way to be hidden, even when this is `false` | `false` with a `button`, `true` without |
| `sidebar.layout` | For a sidebar lens, `nested` or `split`: the layout `state.sidebar.layout` gives the lens, in place of the one chosen in Settings > Appearance, which then shows the lens's name and cannot be changed | the one in Settings |
| `button` | For a panel, side or popup lens, the button at the right end of the tab bar that opens and closes it, which the header lens places: `icon` (a name from `ui.icon` or an SVG file of the lens, as for `ui.icon`), `label` (up to 12 characters; one of the two is needed) and `tooltip`, which the header shows only when the header lens passes it on from `state.header.items` (see [The header](header.md)) | none |
| `permissions.exec` | The commands `exec` may run, up to 32, by name: each a `program` and its `args`, a list of up to 64 strings, where `"{name}"` takes a value and `"{name...}"` a list of them, or `"*"` for any, and optionally a `directory`, the folder the program runs in (see [Run a program](programs.md#run-a-program)). A lens with none may not show `ui.terminal` either | none |
| `permissions.webview` | `true` lets the lens show `ui.webview` | `false` |
| `permissions.directory` | `true` lets the lens pass a `directory` to `run("tab.create", …)` and `run("workspace.create", …)`, the folder the new shell starts in | `false` |

## Header buttons

A panel, side or popup lens with `button` in its manifest gets a button at the right end of the tab bar, which the header lens places (see [The header](header.md)):

```json
{ "name": "Containers", "slot": "popup", "button": { "icon": "play", "label": "Containers", "tooltip": "Docker containers" } }
```

The icon can be an SVG file of your own, next to the manifest:

```json
{ "name": "Inbox", "slot": "popup", "button": { "icon": "inbox.svg", "label": "Inbox" } }
```

A click opens the popup, where its key opens it, and closes it again; for the panel, a click hides it and shows it again while the lens keeps running. A hidden panel comes back when Nikol opens again.

## How a lens runs

- `start(state)` runs once after the lens is loaded, `event(name, payload, state)` when something happens that comes from no part of the tree, and `render(state)` after `start`, after every `event`, after every function of a part, and whenever Nikol's state changes, or with a `key` whenever what the key names of it changes (below). Each is optional.
- What the user does to a part runs the function written on that part, with `(payload, state)`, and never `event`: `ui.button("add", [ui.text("Add")], { onClick: () => { count++; } })`. A click runs `onClick`, choosing an item of `ui.tabs` or `ui.select` runs `onSelect`, a change of a popup's text field or of a `ui.slider` runs `onChange`, the sidebar's text field runs `onSubmit` and `onCancel`, a `ui.column` dragged into another place runs `onReorder`, and an item chosen in a button's menu or a `ui.menuButton` runs the `onClick` written on that item. [Components](components.md) says which each part takes and what its payload holds.
- Nikol finds the function by the part's `id` in the tree the lens returned last, and gets the tree without the functions. So such a part needs an `id`, and the id names a thing, such as `"tab:3"`, not a position, such as `"row:0"`: a click sent just before the tree changed runs the function the part with that id has now. When two parts that take the same thing, such as two buttons, share an id, the later one's function runs for both.
- When what the user did reaches a part that has no function for it, nothing runs and Nikol writes one line to the lens's log (see [Errors and logs](#errors-and-logs)), once for each part and at most 20 lines for a lens. Look there when a click does nothing: the function is missing, or two ids differ by a letter.
- `event` receives `"terminal"` with `{ id, tty }` when a `ui.terminal` starts, `"folder"` with `{ path }` from `watchFolder`, `"timer"` with `{ id }` from `timer.after`, `"exec"` from `exec` (below), `"open"` with `{ props }` in a side lens opened by `side.show` (see [A side lens with a popup](side.md#a-side-lens-with-a-popup)), `"shown"` and `"hidden"` in a side lens (see [Side lenses](side.md)), and, in a popup, `"key"` with `{ key, shift, cmd, alt, ctrl }`. `key` is a lowercase letter or digit, a symbol such as `/`, or a name: `up`, `down`, `left`, `right`, `enter`, `tab`, `space`, `backspace`, `delete`, `home`, `end`, `pageup`, `pagedown`, `f1` to `f12`.
- The panel opens when `render` returns a tree and closes when it returns `null`. Each opening and closing resizes the terminal next to it, so keep showing the last tree rather than switching between a tree and `null` often.
- `render` runs often, so it should only build the view: after `start`, after every `event` and every function of a part, and at every new state, which comes several times a second while a coding agent works. Give `register` a `key` to say what `render` reads of the state, as plain data, and a new state alone draws again only when that changed: `key: (state) => [state.focused, state.workspaces.length]` for a lens that shows those two, or `key: () => null` for one that draws nothing of the state, such as a list a program printed. Nikol compares what the key holds, not the object, so an array or an object built anew each time is fine; leave out of it something `render` reads, and a change of that alone does not draw again, and return what `render` reads of the state rather than what it works out from it, which only `render` itself brings up to date. A lens no longer keeps its tree in a variable for this.
- The whole API is also on the global `nikol` (`nikol.ui.text(...)`), so a lens may use either.

For complete lenses, read `examples/lenses/agents` (a tree of workspaces and tabs) and `examples/lenses/hello` (state, clicks, timers and workspaces that fold).

### Imports

- `import { ... } from "nikol"` gives the [API](api.md).
- Relative imports load other files of the lens, such as `import { parse } from "./lib/parse.js"`. Imports that leave the lens's folder, and bare names other than `"nikol"`, fail to load. So do imports with a `type` attribute, such as `import data from "./data.json" with { type: "json" }`: read data files with `readTextFile` instead.
- There is no Node.js, no npm and no browser: no `fs`, `process`, `fetch`, `setTimeout` or DOM. Use the [API](api.md). A bundler is not needed; if you use npm packages, bundle them into a single ES module file and point `main` at it.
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
      "project": null,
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
          "app": "claude-code",
          "run": null,
          "updateRank": 1
        }
      ]
    }
  ],
  "focused": true,
  "sidebar": { "layout": "nested", "sections": ["projects", "workspaces"] },
  "workspaceOrder": "manual",
  "projects": [{ "id": "5f0c…", "title": "Move to Ruby 4.1", "description": "Upgrade the app and its gems", "done": false, "workspace": null }],
  "header": { "items": [{ "id": "scheduler", "name": "Scheduler", "kind": "scheduler", "tooltip": "Tasks that start an agent on a schedule" }] }
}
```

- A tab split into panes lists each pane as a tab of its own, so that each has its own agents and `session`. `group` is the same number for the panes of one tab in the tab bar (the `id` of its first pane), and `null` for a worker, which is not in the tab bar. `shown` is whether the pane is on screen: every pane of the tab on screen is, while `active` is the one pane of each workspace that takes input when it shows.
- `place` and `branch` are what the header over the pane shows: the repository its shell is in (`nikol/.claude/worktrees/fix` in a worktree of `nikol` inside it), or the folder's name outside a repository, and the branch checked out there, or the first 7 characters of the commit when no branch is. Both are `null` until the shell reports its directory, and `branch` is `null` outside a repository. Nikol takes the directory from the shell, so a program that changes its own directory after it starts does not move them.
- `directory` is the folder last reported in the tab, normally by its shell, or `""` until one is. Any program that prints in the tab can report one, and over ssh it is a path on the other machine, so do not run commands in it unchecked.
- `session` is the session id of the coding agent running in the tab (Claude Code or Codex), or `null`. A plugin on the agent's side can write files named after it, which a lens then reads with `readTextFile`; that is how a lens can show, for example, the task plan of the agent in the shown tab.
- An agent's `status` is `working`, `blocked`, `done`, `error` or `idle`, from the status the agent reports to the terminal. `since` is when it entered that status, in milliseconds since 1970, or `null`; `ui.age(since)` shows how long ago that was. `children` are the agents it runs itself, such as Claude Code's subagents, in the same shape.
- A worker, a tab that an agent started with `nikol agent`, has the `id` of that agent's tab in `startedBy`; other tabs have `null`. `idleWorkers` counts the workers of a tab's agent that are done, which `run("agent.run.closeIdle", { id })` closes.
- A worker also has its run in `run`, while its tab and the tab of the agent that started it are open; other tabs have `null`: `{ "id": 7, "role": "review", "task": "Review the diff against develop", "resultPath": "/Users/me/Library/Application Support/nikol/runs/7-1765238400000/result.md", "startedAt": 1765238400000 }`. `id` is the number `nikol agent` names the run by, and `role` the role it was started with, or `null`. `task` is the first line of the instruction the worker has now, the prompt it was started with or the text last sent to it, cut at 200 characters; `startedAt` is when it got that instruction, in milliseconds since 1970, so `ui.age(startedAt)` shows how long ago. Both are `null` for a worker brought back after Nikol restarted, until it is sent something. `resultPath` is where the worker writes its report, whether or not the file is there yet: `readTextFile(resultPath)` gives `null` until it is. The report is the worker's own text, so show it as text and do not act on what it says. If the worker made it a link, it reads as `null`, so that a worker cannot make a lens show another file.
- `app` is the coding agent running in the tab, as an agent's `app`, or for a worker that has not reported yet the agent it was started with; `null` otherwise. It lets a tab without `agents` show its agent's icon, such as a worker waiting at a trust prompt.
- `sidebar.layout` is how the sidebar lays out the agents: `nested`, under the workspace each runs in, or `split`, in a list of their own below the workspaces. It is the layout chosen in Settings > Appearance, `nested` unless the user chose the other, unless the running sidebar lens's manifest sets `sidebar.layout`.
- `projects` are the user's projects, open or not, by title. `workspace` is the `id` of the workspace a project is open in, or `null` while it is closed, and that workspace has the project's `id` in its `project`, `null` in the others, and the project's title for its `name`. `done` is a mark the user sets. A project's instructions and folders are left out.
- `sidebar.sections` are the sidebar's parts from the top, the workspaces of projects (`projects`) and the others (`workspaces`), in the order the user drags them into.
- `workspaces` are in the order Nikol shows them, section by section, which ⌘1 to ⌘9 follow. `workspaceOrder` says which order that is, as chosen in Settings > Appearance: `manual`, the one the user drags them into, or `recent`, the one updated last first, in each section, by the user typing in it or by an agent in it stopping. With `recent`, `run("workspace.move", …)` does nothing.
- A workspace's `tabs` are always in the order of the tab bar. `updateRank` is higher the later the tab was updated among those of its workspace, by the user making it, typing in it or in a worker its agent started, or by its agent stopping. Only which of two is higher means something: `0` is a tab that nothing has raised yet, which a workspace's only tab can stay while the user types in it. To list agents as the workspaces are listed, sort the tabs by it, highest first, when `workspaceOrder` is `recent`, taking the highest of a `group` for all its panes so that they stay together. Do not sort workers by their own: list each under the tab in `startedBy`, which is raised for it.
- Every field is present in every state, with `null`, `0`, `false`, `""` or `[]` when there is nothing to show.
- `keys` lists Nikol's shortcuts with the keys set now, as Settings shows them: `{ command, description, key }`, where `key` is `null` for a shortcut without a key, such as `{ "command": "app.shortcuts.toggle", "description": "Show shortcuts", "key": "⌘/" }`. A popup's key has `command` `lens.popup.toggle` and the lens's folder name in `id`, and an action's `action.run` and the name of its file, without `.js`, or folder in `id`; other shortcuts have no `id`.
- Terminal titles are left out: some agents turn a spinner in theirs, and every turn would run `render` again.
- `focused` is whether the Nikol window has focus.
- `header.items` lists what a header button can open, `{ id, name, kind, tooltip }`, for the header lens (see [The header](header.md)).

## Limits

A lens that runs into a limit comes back as an error; it never stops Nikol.

| Limit | Value | When it is reached |
|---|---|---|
| `manifest.json` | 64 KB | the lens is not loaded, and the log says why |
| `main` and each file it imports | 8 MB, inside the lens's folder | the lens is not loaded, or the import fails |
| Loading a lens and its `start` | 2 s | the lens is stopped |
| Each `render`, `event` and function of a part | 500 ms | the lens is stopped |
| Memory | 64 MB | the call fails with an out-of-memory error |
| Tree | 16 levels, 2,000 nodes, 1 MB of JSON | the tree is refused and the last one stays |
| Programs from `exec` | 4 at once, 120 s each unless `timeout` is `0`, 1 MB of `stdout` and of `stderr` | `"busy"` or `"timeout"`, or the output is cut and `truncated` is true |
| Terminals from `ui.terminal` | 4 in a tree | the tree is refused and the last one stays |
| Documents from `ui.markdown` | 1 in a tree, 512 K characters each | the tree is refused, or the text is cut and the view says so |
| Diffs from `ui.diff` | 1 in a tree, 512 K characters each counted as JSON | the tree is refused, or the text is cut and the view says so |
| Timers from `timer.after` | 64 waiting at once | the timer is not set |

A stopped lens is loaded again when one of its files changes.

## Errors and logs

Errors and `console.log` lines go to `~/Library/Logs/nikol/lenses.log`, one line each with the lens's name (also readable in Console.app); at 1 MB the file moves to `lenses.log.1`. While the panel is open, the latest error also shows under the tree. A lens that fails before it ever draws does not open the panel, so check the log first when nothing appears.
