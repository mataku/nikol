# The footer

The footer is the bar under the terminal. Nikol ships a footer lens that shows the branch of the shown tab on the left, with a branch icon, and shortcuts you use often on the right; a click on a shortcut runs it. Its code is in `examples/lenses/footer`.

- **To change it,** copy `examples/lenses/footer` into the lenses folder as `footer` and edit it there. A footer lens of yours, under any folder name, runs instead of the shipped one.
- **To hide the footer,** create `~/.config/nikol/lenses/footer/manifest.json` holding only `{ "slot": "footer", "enabled": false }`. A folder named like a shipped lens stops the shipped one even when it is disabled, and with no footer lens running there is no bar.

A footer lens draws one line in a bar 32 dp high: return a `ui.row`, and use `ui.fill()` between what goes on the left and what goes on the right. The bar stays while the lens returns `null`, since the terminal would change height each time it came and went. Unlike a popup lens, a footer lens runs as long as the window is open. The shipped footer reads the branch from `.git/HEAD` with `readTextFile` and follows it with `watchFolder`, so it shows nothing for a repository outside your home folder.
