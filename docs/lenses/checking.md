# Checking a lens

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
