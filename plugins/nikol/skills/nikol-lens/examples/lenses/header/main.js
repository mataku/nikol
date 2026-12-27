/// <reference path="../nikol.d.ts" />
// @ts-check
// nikol's header: the buttons at the right end of the tab bar, one for each lens whose manifest has a "button", in the order of their folder names, then the Scheduler's.
// To change it, such as its font sizes, click Export beside it in Settings, under Appearance, or copy this folder into ~/.config/nikol/lenses/header yourself, and edit it there; nikol then runs your copy.
// To hide every button, put only a manifest.json with "enabled": false in that folder.

// Nikol draws a header button only when it has an icon or a label for it, which an item without a "button" in its manifest lacks.
export function buttonsOf(items) {
  return (items || []).map((item) => nikol.ui.headerButton(item.id, { fontSize: 12 }));
}

const itemsOf = (state) => (state.header && state.header.items) || [];

nikol.register({
  key: (state) => itemsOf(state).map((item) => item.id),
  render: (state) => nikol.ui.row(buttonsOf(itemsOf(state)), { gap: 4 }),
});
