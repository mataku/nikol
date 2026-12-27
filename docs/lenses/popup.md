# A popup lens

A popup opens over the top of the window when you press its key, and closes on Esc, on its key again, on a click outside it, on any Nikol shortcut, and when another tab comes on screen. It is as tall as what it holds, up to `popup.maxHeight`; a `ui.scroll` in it shrinks so that what follows the list stays inside.

A popup lens is loaded each time its popup opens and dropped when it closes, so its variables start over and its timers and programs stop. A program still running when the popup closes is stopped, so a popup that runs something and then closes itself, such as one that opens a file with `open`, calls `popup.close()` from the program's `"exec"` event rather than right after `exec`. While it is open, the keys you press reach it as `"key"` events, except Esc and Nikol's shortcuts.

## Search as you type

A popup may hold a `ui.textField`, from its first tree on, since the popup has the keyboard from the moment it opens. There the field is a search box: it starts with the cursor after `value`, shows `placeholder` while empty, and runs its `onChange` with `{ id, text }` each time its text changes. While the input method composes, such as Japanese before it is committed, it runs nothing, so a search does not run on a half-typed reading. The field keeps typing, the arrows left and right, Backspace, and the editing keys ⌘A, ⌘C, ⌘V, ⌘X and ⌘Z, even where Nikol uses one, such as ⌘V for paste; ↑, ↓, Page Up, Page Down, Tab and Return still reach the lens as `"key"` events, so that a list under the field moves and picks as before, and the field's `onSubmit`, which is for the sidebar, never runs here; Esc closes the popup. ⌃A, ⌃E and the other Emacs keys of macOS text fields, and ⌥ with any key, go to the field unless they are one of Nikol's shortcuts.

```js
import { register, ui } from "nikol";

let query = "";
const fruits = ["apple", "banana", "cherry"];

register({
  render() {
    return ui.column([
      ui.textField("q", "", { placeholder: "Search fruit…", onChange: (payload) => { query = payload.text.toLowerCase(); } }),
      ...fruits.filter((fruit) => fruit.includes(query)).map((fruit) => ui.text(fruit)),
    ], { padding: 12, gap: 8 });
  },
});
```

For a list of items to choose from, `chooser` does this with fuzzy matching, the arrows and Return; see [A list to choose from](chooser.md).

To wait until typing stops before running a program, set a `timer.after` in `onChange` and run it from your `event` when the `"timer"` of the last change fires.

## Give it a key

The key that opens a popup is set in Nikol, not in the lens, so that Nikol can tell when two keys clash. Open Settings (⌘,), find the popup on the Keyboard page as "Open" and the lens's name, click its key and press the new one. The key goes into `settings.json`, next to the lenses folder (`~/.config/nikol/settings.json`):

```json
{
  "keys": [
    { "key": "cmd+shift+c", "command": "lens.popup.toggle", "args": { "id": "containers" } }
  ]
}
```

`id` is the name of the lens's folder. A key needs ⌘ (`cmd`), ⌥ (`alt`) or ⌃ (`ctrl`), with `shift` if you like. A key already in use is left out, and Settings says why; a change made by hand to `settings.json` takes effect when Nikol starts.
