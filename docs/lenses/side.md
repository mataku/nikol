# Side lenses

A side lens is shown under the tab bar, to the right of the terminal, down to the bottom of the window; the footer stays under the terminal alone. Only one is shown at a time. A side lens runs while it is shown, like a popup; one with `"background": true` runs as long as Nikol is open, shown or not, so it can keep working, such as an inbox that loads every few minutes and puts a dot on its button. Give it a `button` to show it from the tab bar:

```json
{ "name": "Inbox", "slot": "side", "side": { "width": 360, "background": true }, "button": { "icon": "inbox.svg", "label": "Inbox" } }
```

A click on its button shows it in place of the side lens shown before, and a click on the button of the one shown hides it. A side lens with a button has no × in its title row, since the button already hides it; give it `"closeButton": true` in its `side` section to have one too. Nikol does not remember which was shown when it opens again. A side lens that returns `null` from `render` shows nothing even when it is chosen.

A side lens hears `"shown"` when its button shows it, and `"hidden"` when it is hidden again or another side lens takes its place; a lens loaded while it is shown hears `"shown"` right after `start`. Use them to start and stop what only matters on screen, such as a program that streams a picture, which `exec.stop` ends. A side lens without `background` is dropped once it is hidden: Nikol stops its programs started with `timeout: 0`, waits for the others to end, such as one it started on `"hidden"` to tidy up, and then drops it, so it starts over the next time it is shown.

## The title row

A panel or side lens shows its `name` in a row at the top. To put controls in that row, such as a switch or a reload button, return `ui.panel` from `render`, with the parts of the row in `header` and the rest of the tree in `body`:

```js
render() {
  return ui.panel({
    header: [ui.text("6", { style: "dim", grow: false }), ui.fill(), ui.switch("enabled", on, { onClick: () => { on = !on; } })],
    body: ui.column([ui.text("Nothing waiting")]),
  });
}
```

To leave the name out, such as in a view of one item whose header starts with a back button, give `showTitle: false`. The parts sit at the right end of the row unless a `ui.fill()` among them takes the width between, as above, where the count stays next to the name. The parts after the fill always keep their width, so a long name is shortened rather than pushing a switch out of the row. The row is one line high, so keep to small parts such as `ui.text`, `ui.icon`, `ui.button`, `ui.closeButton`, `ui.spinner` and `ui.switch`; a `ui.terminal`, `ui.webview`, `ui.markdown` or `ui.diff` there makes the tree invalid. `ui.panel` can only be the root of the tree. A popup or the footer, which have no title row, draws the header as a row above the body.

A side lens with a button has no × of Nikol's in its title row. To close it from the row too, for example after asking whether to keep a draft, put a `ui.closeButton` at the end of the header and hide the side yourself:

```js
render() {
  return ui.panel({
    header: [ui.fill(), ui.closeButton("close", { tooltip: "Close", onClick: () => nikol.side.hide() })],
    body: ui.text("Nothing waiting"),
  });
}
```

## A side lens with a popup

A side lens can also open as a popup: add a `popup` section to its manifest, as a popup lens has, and give the popup a key in Settings like any popup. A `button`, if the lens has one, shows and hides the side; the popup has none of its own. Without a button, the side is shown only from the popup and hidden with the × at the right end of its title row, which such a lens always has, since nothing else would hide it:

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

- `side.show` works only while one of a part's functions runs, such as `onClick` or a menu item's, or while the lens's `event` handles a `"key"`, so that a side appears only as the answer to something you did; called from `start`, a timer or an `"exec"` event, it is ignored and the log says so. It shows only the lens's own side, never another lens's.
- `props` is a JSON object of at most 16 KB. The side hears `"open"` once it is loaded and shown, after `start` and `"shown"`.
- `data.read` and `data.write` reach the same folder from both copies, such as for the file the side showed last. Badges (`button.badge`, `dock.badge`) count only from the side.
