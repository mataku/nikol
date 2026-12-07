# Lenses

A lens is a small JavaScript program that draws a panel on the right of the Nikol window, the sidebar on its left, the footer under the terminal, or a popup that a key opens over the window, like a command palette. It reads what Nikol knows (workspaces, tabs, the agents in them) and files under your home folder, and builds its view from Nikol's own components. Nikol draws those components; a lens never draws by itself.

A lens runs with your rights, so put in the lenses folder only lenses whose code you have read or whose author you trust; [What a lens may do](basics.md#what-a-lens-may-do) says why.

Seven examples come with Nikol: `examples/lenses/agents` draws your workspaces and tabs as a tree with the state of the agent in each tab, `examples/lenses/hello` shows the state a lens receives, clicks and timers, with workspaces that fold under `ui.disclosure` and a Parts tab with the other components a lens holds a value for, `examples/lenses/containers` is a popup that lists your Docker containers with `exec` and starts or stops the one you pick (it needs `docker` on your PATH), `examples/lenses/footer` is the footer Nikol ships (see [The footer](footer.md#the-footer)), `examples/lenses/sidebar` is the sidebar Nikol ships (see [The sidebar](sidebar.md#the-sidebar)), `examples/lenses/preview` is a side lens that shows a dev server's page (see [Web pages](web-pages.md#web-pages)), and `examples/lenses/markdown` is a side lens that shows a Markdown file, with a popup that picks one of the files in the shown tab's repository (see [A side lens with a popup](side.md#a-side-lens-with-a-popup)). Copy one into the lenses folder below and set `"enabled": true` in its manifest.

## Contents

Start with your first lens and the basics, then read the page of the slot your lens shows in and those of what it uses.

- [Your first lens](first-lens.md): a lens built up in four steps, from a line of text to a file it follows.
- [Lens basics](basics.md): what a lens may do, where lenses live, `manifest.json` and its header button, how a lens runs, the state Nikol passes, limits, and where errors go.
- [Components](components.md): the parts a lens draws with, `ui.text` to `ui.webview`, and their options.
- [API](api.md): the functions a lens calls, such as `readTextFile`, `exec` and `timer.after`.
- Slots: [a popup lens](popup.md), [side lenses](side.md), [the sidebar](sidebar.md) and [the footer](footer.md). A panel lens, the default slot, needs nothing beyond the basics.
- [Run a program](programs.md): naming the commands a lens may run in its manifest, and calling them with `exec`.
- [Web pages](web-pages.md): showing a page with `ui.webview`.
- [Checking a lens](checking.md): `nikol lens lint`, and testing a lens with node.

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
