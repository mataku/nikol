# Actions

An action is a small JavaScript file of yours that Nikol runs when you press its key or choose it in the shortcut list (⌘/). It runs once, from top to bottom, and ends: it may ask you for a line of text or to choose from a list, run programs and read what they print, and run Nikol's commands, such as opening a tab. It is where a shell function goes that you want in any shell, and while a coding agent holds the tab.

This action asks for a name and creates a git branch in the folder of the tab on screen:

```js
import { action, input, exec, tab } from "nikol";

action({
  async run() {
    const name = await input({ placeholder: "Branch name…" });
    if (name === null) return;
    const result = await exec(["git", "switch", "-c", name], { directory: tab.directory });
    if (result.code !== 0) throw new Error(result.stderr);
  },
});
```

Nothing is typed into the tab: git runs in the action, and the tab only lends its folder.

An action may run any program on your Mac, with your rights, so put in the actions folder only code you have read or whose author you trust. [What an action may do](#what-an-action-may-do) says more.

Two examples come with Nikol in [`examples/actions/`](../examples/actions/): `status.js`, one file, and `new-branch`, a folder.

## Where actions live

Actions live in `~/.config/nikol/actions/` (`$XDG_CONFIG_HOME/nikol/actions/` when that is set). Settings, Keyboard names the folder and shows it in Finder; Nikol does not make it by itself. Each of these is one action:

```
~/.config/nikol/actions/
  status.js             the action "status"
  new-branch/           the action "new-branch"
    manifest.json       { "name": "New Branch" }, optional
    main.js
```

- **A file** whose name ends in `.js`. Its name without `.js` is the action's name.
- **A folder** with a `main.js`. The folder's name is the action's name, `main.js` may import other files of the folder, and a `manifest.json` there may give the name to show, as `{ "name": "New Branch" }`. A test beside it, such as `main.test.js`, is left alone, as is a file whose name ends in `.test.js` in the actions folder.

The folder, a file or a folder in it may be a link, such as into a dotfiles repository. Names that start with a dot are left out. Nikol follows the folder as you save: a new action is listed at once, and a run that is going keeps the code it started with.

Nikol never runs an action's file to list it. That is why the name comes from the file or the manifest, not from the JavaScript.

## Running one

Each action has a row in Settings, Keyboard, named "Run" and its name, where you give it a key, and an entry in the shortcut list (⌘/) with or without a key. In `settings.json` the binding is:

```json
{ "keys": [{ "key": "cmd+shift+b", "command": "action.run", "args": { "id": "new-branch" } }] }
```

`id` is the name of the file or the folder, also when the manifest gives another name to show. Nothing else starts an action: no lens, no timer and not the `nikol` command.

Pressing the key again while the action still runs does nothing, so that it does not do the same thing twice, and a key held down counts as one press: Nikol leaves out an asking for the same action that comes within 0.6 seconds of the one before. Different actions run side by side.

## What `run` may call

`action({ run, timeout })` takes the function to run, which is `async` when it waits for anything, and optionally its time limit in seconds (see [Time limit](#time-limit)). These come from `"nikol"`:

| Name | What it does |
|---|---|
| `await input(options)` | Shows a text field over the window and gives the text typed when you press Return, as it is, or `null` when you close it with Esc or a click outside. `options` may hold `placeholder`, the field's text while empty, and `value`, the text it starts with |
| `await choose(items, options)` | Shows a list you filter by typing, and gives the item chosen with Return or a click, or `null` when closed. Items and matching are those of [a lens's chooser](lenses/chooser.md): a text, or an object with an `id` and any of `title`, `note`, `detail` and `keywords`. `options` may hold `placeholder`, `empty`, `limit` and `multiple`; with `multiple: true`, Tab checks rows and Return gives an array of items |
| `await exec(argv, options)` | Runs a program and gives `{ code, stdout, stderr }` when it ends. `argv` is a list, the program and then its arguments, each passed as one argument: no shell reads them, so a `;` or a space in a value stays in that value. `options.directory` is the folder to run in, an absolute path or one from `~`, and your home folder without it |
| `tab` | The tab on screen: `tab.directory`, `tab.name`, `tab.branch` and the other fields a lens reads of a tab, read anew each time. Each is `undefined` while no tab is on screen, and `exec` without a `directory` runs in your home folder |
| `run(name, args)` | Runs a Nikol command, as [a lens does](lenses/api.md), such as `run("workspace.create", { directory })` |
| `clipboard.write(text)`, `notice.show(text)` | Copies a text; shows a notice under the action's name, at most three in one run |

`exec` does not fail when the program ends with another code than 0: read `code` and decide, as the example does with `throw`. It throws when the program could not run or was stopped, with a message such as `git: not-found`, `git: no-directory` or `git: timeout`. To use a shell, run it yourself: `exec(["sh", "-c", "ls | wc -l"])`.

A program's output is kept up to 1 MiB each for what it prints and its errors, four programs run at a time, and one program runs for at most two minutes.

## When it ends, and when it fails

The action ends when `run` returns. It shows nothing then; show a notice or copy a result when you want one.

When `run` throws, Nikol shows the error's message in a notice under the action's name, and the action ends. A program that failed is the common case: `throw new Error(result.stderr)` shows what git said.

Closing a question does not end the action: `input` and `choose` give `null`, and `run` goes on, so check for it, as `if (name === null) return;` does. Whatever takes the question off the screen closes it: Esc, a click outside, another tab coming on screen, another shortcut. An action that asks again each time would never let go of the keyboard, so the third question closed in one run stops the action, and a notice says so.

When two actions ask at once, the second question waits until the first is answered.

## Time limit

An action has 10 seconds unless it says otherwise with `timeout`, from 1 to 300 seconds. The time you take to answer a question does not count, unless a program of the action still runs meanwhile. Past the limit Nikol stops the action and the programs it started, with the programs those started, and a notice says so; a program that set itself apart from the one that started it, such as with `nohup` and `&`, goes on.

```js
action({ timeout: 60, async run() { await exec(["make", "test"], { directory: tab.directory }); } });
```

Each stretch of JavaScript between two waits must end within half a second, as a lens's call must.

## What an action may do

An action is a script of yours, like a shell function, and Nikol lets it do what one can: run any program with any arguments, and run the commands a lens runs only as the answer to a click or a key, such as closing a tab, or opening one in a folder, at any point of its run. In return Nikol starts it only when you ask, never from a lens, a timer or the `nikol` command, and ends it at its time limit. One run starts at most one coding agent (`agent.resume`, `project.open`).

Two things an action reads come from elsewhere, and deserve the care a shell script gives them:

- **`tab.directory` is what the tab's shell reported,** which any program's output in that tab can set, and on a tab logged in to another machine it is that machine's path. A program run there, such as git, reads that folder's own config and hooks. The examples turn `core.fsmonitor` off for that reason.
- **What a program prints** may hold anything. Pass it to another program as arguments of `exec`, which keeps each value whole, not inside a line for `sh -c`.

Each run has a process of its own for its JavaScript, apart from every lens, which has no access to files, the network or programs; only Nikol runs the programs the action asks for.

An action draws nothing of its own: `input` and `choose` are all it shows, and a file there that calls `register` as a lens does, or does not call `action`, is stopped with a notice. For a view of your own, such as a preview beside the list, write [a popup lens](lenses/popup.md).

## When it does not work

- **The action is not in the shortcut list.** Its file must end in `.js` and sit directly in the actions folder, or be a `main.js` in a folder there; the name must be at most 100 characters without control characters.
- **A notice shows an error right after the key.** The file did not load, such as for a mistake in its JavaScript, or `run` threw; the notice holds the error's message.
- **`~/Library/Logs/nikol/lenses.log`** holds what the action wrote with `console.log`, under its name, and why Nikol left an action out.
