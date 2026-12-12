# The sidebar

The sidebar, on the left of the window, is a lens too. Nikol ships a sidebar lens that lists your workspaces and the coding agents running in them, with the workers each agent started; its code is in `examples/lenses/sidebar`.

- **To change it,** click Export beside it in Settings, under Appearance, which copies it into the lenses folder as `sidebar`, and edit it there, such as to add a line under each agent with the task plan a plugin on the agent's side writes (see `session` in [State](basics.md#state)); or copy `examples/lenses/sidebar` there yourself. The copy names the size of every text it draws with `fontSize`, so that is where to change them. Nikol then runs your copy, which a newer Nikol does not update; delete the folder to go back to Nikol's own. A sidebar lens of yours, under any folder name, runs instead of the shipped one.
- **To hide the sidebar,** create `~/.config/nikol/lenses/sidebar/manifest.json` holding only `{ "slot": "sidebar", "enabled": false }`. With no sidebar lens running there is no sidebar, and the tab bar starts beside the window's buttons.

A sidebar lens draws a column as tall as the window, under the title bar, as wide as the user drags it. Return a `ui.column`; columns and lists with a `grow` share the height, as the shipped sidebar's workspaces and agents each take half. Like the footer, it runs as long as the window is open, and the column stays while the lens returns `null`, since the terminal would change width each time it came and went.

Without a sidebar you could not reach your workspaces, so a sidebar lens of yours that fails to load, or is stopped for running too long, gives way to the shipped one, with a line under it saying why. It runs again once you save a fix.

- **Its layout.** `state.sidebar.layout` is `split` or `nested`, as chosen in Settings > Appearance, for a lens that offers both; the shipped one lists the agents below the workspaces with `split` and under their workspace with `nested`. A lens that draws only one can say so with `"sidebar": { "layout": "nested" }` in its manifest: every lens then gets that value, and Settings shows the choice as the lens's, which the user cannot change while it runs.
- **Reordering.** The shipped sidebar lets the user drag a workspace, with the agents under it, into another place: each workspace's rows are one `ui.column` with `reorder`, and the lens runs `workspace.move` on `"reorder"`; see [Reordering](components.md#reordering).
- **Renaming in place.** A sidebar lens may show `ui.textField` only in answer to a click, a menu item or a key, since the field takes the keyboard from the terminal as it shows. The shipped sidebar shows one when Rename is chosen in a workspace's menu and renames the workspace on `"submit"`.
