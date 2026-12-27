# Lens

A lens is a small JavaScript program that draws a panel on the right of the Nikol window, the sidebar on its left, the footer under the terminal, the buttons at the end of the tab bar, or a popup that a key opens over the window, like a command palette. It reads what Nikol knows (workspaces, tabs, the agents in them) and files under your home folder, and builds its view from Nikol's own components. Nikol draws those components; a lens never draws by itself.

A lens runs with your rights, so put in the lenses folder only lenses whose code you have read or whose author you trust; [What a lens may do](basics.md#what-a-lens-may-do) says why.

Example lenses come with Nikol in [`examples/lenses/`](../../examples/lenses/), each with a comment at the top of its `main.js` that says what it shows. Copy one into the lenses folder (see [Where lenses live](basics.md#where-lenses-live)) and set `"enabled": true` in its manifest. The [component catalog](https://mataku.github.io/nikol/lens/) runs each part a lens draws with in the browser.

## Contents

Start with your first lens and the basics, then read the page of the slot your lens shows in and those of what it uses.

- [Your first lens](first-lens.md): a lens built up in four steps, from a line of text to a file it follows.
- [Lens basics](basics.md): what a lens may do, where lenses live, `manifest.json` and its header button, how a lens runs, the state Nikol passes, limits, and where errors go.
- [Components](components.md): the parts a lens draws with, `ui.text` to `ui.webview`, and their options.
- [API](api.md): the functions a lens calls, such as `readTextFile`, `exec` and `timer.after`.
- Slots: [a popup lens](popup.md), [side lenses](side.md), [the sidebar](sidebar.md), [the footer](footer.md) and [the header](header.md). A panel lens, the default slot, needs nothing beyond the basics.
- [A list to choose from](chooser.md): `chooser`, which builds a popup's text field, matching rows and selection from a list of items.
- [Run a program](programs.md): naming the commands a lens may run in its manifest, and calling them with `exec`.
- [Web pages](web-pages.md): showing a page with `ui.webview`.
- [Checking a lens](checking.md): `nikol lens lint`, checking a lens's types with `nikol.d.ts`, and testing a lens with node.

## Writing lenses with a coding agent

The `nikol-lens` agent skill in this repository gives a coding agent this guide and the example lenses, so that it can write a lens in any folder, such as a dotfiles repository, without a checkout of Nikol. It does not need the `nikol` command, but runs `nikol lens lint` on the lens when the command is on your `PATH`.

In Claude Code:

```
/plugin marketplace add mataku/nikol
/plugin install nikol@nikol
```

In Codex:

```sh
codex plugin marketplace add mataku/nikol --sparse .claude-plugin --sparse plugins/nikol
codex plugin add nikol@nikol
```

For other agents, with [skills](https://github.com/vercel-labs/skills):

```sh
npx skills add mataku/nikol
```

The skill does not grant itself any permissions, so your agent's usual permission rules apply to each file it writes and each command it runs.
