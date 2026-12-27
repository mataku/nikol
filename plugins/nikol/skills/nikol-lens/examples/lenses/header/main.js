/// <reference path="../nikol.d.ts" />
// @ts-check
// nikol's header: the buttons at the right end of the tab bar, one for each lens whose manifest has a "button", in the order of their folder names, then the Scheduler's.
// To change it, such as its font sizes, click Export beside it in Settings, under Appearance, or copy this folder into ~/.config/nikol/lenses/header yourself, and edit it there; nikol then runs your copy.
// To hide every button, put only a manifest.json with "enabled": false in that folder.

// Nikol draws a header button only when it has an icon or a label for it, which an item without a "button" in its manifest lacks.
export function buttonsOf(items) {
  return (items || []).map((item) => nikol.ui.headerButton(item.id, { fontSize: 12 }));
}

let lastKey = null;
let tree = null;

nikol.register({
  render(state) {
    const items = (state.header && state.header.items) || [];
    const key = JSON.stringify(items.map((item) => item.id));
    if (key !== lastKey) {
      lastKey = key;
      tree = nikol.ui.row(buttonsOf(items), { gap: 4 });
    }
    return tree;
  },
});
