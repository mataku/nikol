# Your first lens

Each step adds one thing to the same lens. Keep Nikol open: every save loads the lens again.

## 1. Show a line of text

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

## 2. Use Nikol's state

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

[State](basics.md#state) in the basics lists everything in it.

## 3. Respond to a click

Wrap components in `ui.button` to make them clickable, and write what a click does as the button's `onClick`. A click runs that function, and then `render` again. Keep what changes in a variable of the lens:

```js
let clicks = 0;

register({
  render() {
    return ui.button("count", [ui.text(`Clicked ${clicks} times`)], {
      onClick: () => { clicks++; },
    });
  },
});
```

The first argument, `"count"`, is the button's id, which is how Nikol finds the function a click belongs to, so give each button of a tree its own.

## 4. Read a file and follow its changes

`start` runs once, after the lens is loaded, and `event` when something happens that comes from no part of the tree, such as a change in a folder Nikol watches. Read files in both, and ask Nikol to watch the folder; `render` only builds the view from what you read:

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
