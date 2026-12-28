# Checking a lens

## Checking lenses without Nikol

`nikol lens lint` checks the manifests in the lenses folder Nikol reads, without Nikol running, so it also works on a dotfiles checkout before it is linked. Give it another lenses folder, or one lens's folder, to check that instead: `nikol lens lint ~/dotfiles/nikol/lenses`. It prints one line per problem with the file, and exits with 1 when it finds any, so a script or CI can run it. It reports a manifest that is not JSON or is larger than 64 KB, a field or value Nikol does not know or would change (such as a `popup.width` above 1200, which Nikol shows as 1200), a section the slot does not read, a `main` or SVG icon that is missing or leads outside the lens's folder, a folder without a `manifest.json`, a panel, footer, sidebar or header lens that never loads because another one comes first in name order, and a command that `permissions.exec` does not name, parameters a command lacks or does not take, or a `ui.webview` or `ui.terminal` without the permission it needs, in `main` and the files it imports. A command is found where `exec` is called, as `nikol.exec`, as imported from `"nikol"` or destructured from `nikol`, under any name, with the command written as text or as a constant the lens's files give one value, such as `const START = "start"`; a command `permissions.exec` does not name comes with the shape to name it in, and its parameters are read from an object written in the call, such as `{ id }` or `{ id: row.id }`. A command built at run time, such as one taken from an object, or parameters passed in a variable, are not checked; Nikol refuses them when they run and writes the reason to its log. A command with `"args": "*"`, and a `side.closeButton` of `false` in a lens without a `button`, which Nikol does not follow, are printed as warnings, which do not make the lint fail. A disabled lens needs no `main`. It also loads the `main` of each enabled lens as Nikol does, with its imports and the same limits, and reports one that does not load, such as a syntax error or a missing import, takes longer than 2 s, or never calls `nikol.register`. It runs no `start`, `render` or `event`, and while the file loads, every function of `nikol` that reads, writes or runs something does nothing and returns `null` (`home` is still your home folder), so a lens whose top-level code needs a file it reads may be reported though Nikol loads it; read files in `start` instead.

## Checking types

`examples/lenses/nikol.d.ts` holds the types of the API: every part and its options, the payload each function of a part gets, the events `event` hears, and the state. Copy it into your lenses folder, beside the lenses, where Nikol leaves it alone since it reads only the folders there, and start a lens's `main.js` with these two lines:

```js
/// <reference path="../nikol.d.ts" />
// @ts-check
```

An editor that checks JavaScript with TypeScript, such as VS Code, then completes the API and marks a misspelt option, such as `onClik`, a payload field that is not there, or an event name `event` never hears, such as `"click"`. It needs no `jsconfig.json` and no `package.json`, and both `import { ui } from "nikol"` and the global `nikol` are typed. To check from a shell or in CI, run TypeScript's `tsc` over the main files from the lenses folder:

```sh
npx -p typescript tsc --allowJs --checkJs --noEmit --target es2023 --module nodenext */main.js
```

The file is written by hand, so where it and this guide differ, the guide is right.

Nikol's own lenses start with the same two lines, also in the copy that Export in Settings writes into your lenses folder. Export writes the lens only, so until `nikol.d.ts` is in the lenses folder an editor says it cannot find the file; the lens runs the same either way.

## Testing a lens with node

`examples/lenses/nikol-node.js` runs a lens in node with the `nikol` that Nikol itself makes, so a test sends the lens what Nikol would send and reads the tree and the calls that come back. Copy it into your lenses folder too, beside the lenses; it needs node 22.15 or later. A lens that uses `import ... from "nikol"` and one that uses the global `nikol` both load as they are.

`~/.config/nikol/lenses/open-tabs/main.js` lists every tab as a button that selects it:

```js
/// <reference path="../nikol.d.ts" />
// @ts-check
import { register, run, ui } from "nikol";

export const titleOf = (tab) => (tab.branch === null ? tab.name : `${tab.name} (${tab.branch})`);

register({
  render(state) {
    const tabs = state.workspaces.flatMap((workspace) => workspace.tabs);
    return ui.column(tabs.map((tab) => ui.button(`tab:${tab.id}`, [ui.text(titleOf(tab))], { onClick: () => run("tab.select", { id: tab.id }) })));
  },
});
```

`main.test.js` next to it, run with `node --test` from the lenses folder:

```js
import assert from "node:assert/strict";
import { test } from "node:test";

import { find, load } from "../nikol-node.js";

const MAIN = new URL("./main.js", import.meta.url);
const STATE = { workspaces: [{ id: 1, tabs: [{ id: 3, name: "fish", branch: null }, { id: 4, name: "nvim", branch: "develop" }] }] };

test("a tab on a branch shows it after its name", async () => {
  const { titleOf } = (await load(MAIN)).module;
  assert.equal(titleOf({ name: "nvim", branch: "develop" }), "nvim (develop)");
});

test("a click on a tab's row selects that tab", async () => {
  const lens = await load(MAIN);
  const tree = lens.render(STATE);
  assert.deepEqual(find(tree, "tab:4", "button").children, [{ type: "text", text: "nvim (develop)" }]);
  lens.event("click", { id: "tab:4" });
  assert.deepEqual(lens.calls, [["run", "tab.select", { id: 4 }]]);
  assert.deepEqual(lens.logs, []);
});
```

`load(main, given)` loads the lens anew, so that nothing one test left in the lens's variables reaches the next, and returns:

| Name | What it is |
|---|---|
| `start(state)`, `render(state)`, `event(name, payload, state)` | Each sends the lens what Nikol would and returns the tree the lens gives back, as plain data without the parts' functions. Nikol's own checks are not run: a tree Nikol would refuse, such as one over 2,000 parts, comes back as it is, and `calls` holds also what Nikol would refuse, such as a command a lens may run only while it answers the user, run from a timer. With `state`, an event comes with a new state, as when Nikol's state changed since the lens drew. `event` takes every name Nikol sends: `"click"`, `"menu"`, `"select"`, `"change"`, `"submit"`, `"cancel"` and `"reorder"` run the function of the part whose id the payload names, as in Nikol, and the others go to the lens's `event` |
| `calls` | What the lens asked of Nikol, in order: `["run", name, args]` for `run` and for what runs a command underneath, such as `popup.close()` (`["run", "lens.popup.close", {}]`), `side.show`, `notice.show` and `clipboard.write`, `["exec", { id, command, … }]`, `["exec.stop", id]`, `["exec.write", { id, text }]`, `["timer.after", { millis, id }]`, `["watchFolder", path]` and `["unwatchFolder", path]` |
| `logs` | The lines Nikol would write to the lens's log, such as the one for a click that reached no `onClick`; assert that it is empty to catch a forgotten function or a misspelt id |
| `module` | What `main.js` exports, for testing a function by itself; Nikol ignores the exports |
| `data` | The lens's own files as `data.write` left them, by path |

`given` answers what the lens reads: `home` and `place` (`/Users/me` and `"right"` unless given), `files`, an object of paths and their text for `readTextFile`, `folders`, an object of paths and their entries for `listFolder`, and `data`, an object of paths and their text for `data.read`, which the lens gets a copy of, so that tests can share one. A path not given reads as `null`.

`find(tree, id, type)` gives the part of a tree with that `id`, or `null`, and with `type` the one of that type, such as `"button"`; of several, the last, whose function is the one that runs.

Two things differ from a guess at how it works:

- **Render before a click.** Nikol finds a part's function in the tree the lens returned last, so an `event("click", …)` before the first `start` or `render` reaches no function, and `logs` says so.
- **One lens at a time.** Load the next lens only when the test of the one before is over, since they share the global `nikol`; `node --test` runs the tests of a file one after another, which is enough.

The lens's own `console.log` prints to the terminal as usual. Nothing checks the manifest here: a command the manifest does not name is recorded in `calls` like any other, so run `nikol lens lint` too. `examples/lenses/tabs/main.test.js` is a full example.
