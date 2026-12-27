# The header

The header is the row of buttons at the right end of the tab bar. A header lens decides which buttons it holds and in what order; Nikol ships one that shows a button for each lens with `button` in its manifest, in the order of their folder names, and the Scheduler's last. Its code is in `examples/lenses/header`.

- **To change it,** click Export beside it in Settings, under Appearance, which copies it into the lenses folder as `header`, and edit it there; or copy `examples/lenses/header` there yourself. The copy names the size of every text it draws with `fontSize`, so that is where to change them. Nikol then runs your copy, which a newer Nikol does not update; delete the folder to go back to Nikol's own. A header lens of yours, under any folder name, runs instead of the shipped one. When yours fails to load or stops, the shipped one runs in its place until you save a fix, and the log says why.
- **To hide every button,** create `~/.config/nikol/lenses/header/manifest.json` holding only `{ "slot": "header", "enabled": false }`.

## Placing the buttons

`ui.headerButton(id, options)` places the button of one lens or pane, which Nikol draws as it draws every header button: its icon and label, a dot while its lens asks for one with `button.badge`, a fill while what it opens is open, and a click that opens and closes it. `id` is a lens's folder name, or `scheduler` for Nikol's Scheduler.

```js
import { ui, register } from "nikol";

register({
  render() {
    return ui.row([
      ui.headerButton("scheduler"),
      ui.divider({ orientation: "vertical" }),
      ui.headerButton("inbox"),
      ui.spacer(8),
      ui.headerButton("containers", { icon: "icons/box.svg", label: "Containers" }),
    ], { gap: 4 });
  },
});
```

The icon and label come from the `button` of the lens's manifest; a button has a tooltip only when `options` gives one, such as the manifest's from `state.header.items`. `icon` (a name from `ui.icon` or an SVG file of the header lens) and `label` (up to 12 characters) in `options` replace the manifest's, which gives a button to a lens whose manifest has none, such as a popup you open with a key. A button with neither an icon nor a label, and one whose `id` names nothing that opens, is not shown.

`state.header.items` lists what a header button can open, in the order the shipped header uses:

```json
"header": {
  "items": [
    { "id": "inbox", "name": "Inbox", "kind": "side", "tooltip": "Notifications" },
    { "id": "scheduler", "name": "Scheduler", "kind": "scheduler", "tooltip": "Tasks that start an agent on a schedule" }
  ]
}
```

`kind` is `popup`, `side`, `panel` or `scheduler`, and `tooltip` the one the manifest's `button` gives, or `null`. To show it, pass it on: `ui.headerButton(item.id, { tooltip: item.tooltip })`. A side lens or the Scheduler whose button the header leaves out gets a × in its title row, so that it can still be closed. Every enabled popup and side lens is listed, and the panel lens that runs; a lens in a folder named `scheduler` is left out, since its id would be the Scheduler's.

## What fits

The header is one line in the tab bar, so it takes only `ui.row`, `ui.headerButton`, `ui.button`, `ui.icon`, `ui.text`, `ui.badge`, `ui.spinner`, `ui.spacer`, `ui.fill` and `ui.divider`; any other part makes the tree invalid. A row's children sit centred in the line. A text keeps the width of its words, and `ui.fill()` takes no width, since the tabs use the width left. The header takes at most half of the tab bar, and the parts at its end that do not fit are left out.

A `ui.button` of the lens takes an `onClick` as anywhere else, so a button can run a command with `run`, such as `onClick: () => run("app.settings.open")` for the settings. A `ui.headerButton` takes none: Nikol runs it, and a click on it does not reach the lens. A header lens runs as long as the window is open; it would draw again whenever the state changes, so give it a `key` of what it reads, `key: (state) => state.header.items`, as the shipped one does.
