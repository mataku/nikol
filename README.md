# nikol

A macOS terminal for running shells and coding agents side by side.

nikol groups your terminals into workspaces, shows at a glance which coding agent is working, done or waiting for you, and lets an agent hand work to other agents in tabs next to it. It is written in Kotlin with Compose Desktop on top of [libghostty-vt](https://github.com/ghostty-org/ghostty). The name comes from the Nicol prism, which splits one beam of light into two, spelled with the k of Kotlin.

![The nikol window: workspaces and agents in the sidebar, a Claude Code tab with its pane header, and the footer](docs/images/hero.png)

## Features

### Workspaces, tabs and split panes

A workspace is a group of tabs, and a tab can be split into panes (⌘D, ⌘⇧D). Each pane has a header with the repository, the worktree inside it and the branch, so you can tell where every pane works when many of them run over several worktrees. Find (⌘F) searches the scrollback of the tab on screen.

Workspaces come back as they were when you open nikol again, and tabs that ran Claude Code or Codex resume their session. With Keep programs running after Quit (off by default, in Settings), every program in your tabs, such as a dev server, keeps running while nikol is closed, and the next launch shows each tab where it was.

### Agent status

The sidebar lists every agent in your tabs with its state: working, done, error, or waiting for you. A notice and a sound tell you when an agent finishes or needs an answer, ⌘J goes to the next agent waiting for you, and the Dock badge counts the agents waiting. nikol learns an agent's state only from the program status reports (OSC 7501) the agent sends, never from its screen text, so an agent update that changes its screen does not break it. Claude Code and Codex send these reports.

### Orchestrate with Agents

![An entry agent running Claude Code, with its Claude Code and Codex workers listed under it in the sidebar](docs/images/orchestration.png)

Orchestrate with Agents, in the tab bar's `+` menu, starts a coding agent that hands work to other agents. Each worker is the same TUI you would start by hand, running in a tab of its own on your own Claude Code or Codex login, and reports back through a file it writes, so an agent you add in `settings.json` can be a worker as well as Claude Code and Codex. Roles you write as Markdown files decide which agent, model and instructions each kind of task gets; nikol ships template sets you can copy in from Settings. See [Orchestrate with Agents](docs/orchestration.md).

### Mods

![A panel mod on the right, a header button and a popup mod listing Docker containers, from the examples in examples/mods](docs/images/mods.png)

Mods are small JavaScript programs that add a panel beside the terminal, a popup opened by a key, a button in the tab bar, or the footer. They read what nikol knows, such as workspaces, tabs and agents, and draw with nikol's own components; a side mod can also show a web page, such as a dev server's. A mod runs with your rights, so put in only mods whose code you have read or whose author you trust. See [Mods](docs/mods/README.md) and the examples in [`examples/mods/`](examples/mods/).

A plugin for Claude Code and Codex, `nikol-mod`, teaches a coding agent to write mods outside this repository. In Claude Code (for Codex, see [Mods](docs/mods/README.md)):

```
/plugin marketplace add mataku/nikol
/plugin install nikol@nikol
```

### Themes and settings

Settings (⌘,) has pages for General, Appearance, Notifications, Keyboard and Orchestration, and writes `settings.json` in `~/.config/nikol/` (`$XDG_CONFIG_HOME/nikol/` when set), following a link into a dotfiles repository when it saves. Themes change both the terminal's colors and nikol's own: Default, Light, Dark, System, or a Ghostty-format theme file of your own. Most shortcuts can be changed on the Keyboard page, and ⌘/ shows them all. See [Settings](docs/settings.md) and [Themes](docs/themes.md).

## Requirements

- macOS 26 or later
- Apple Silicon
- Xcode command line tools, to build

## Install

nikol is built from source.

```sh
git clone https://github.com/mataku/nikol.git
cd nikol
scripts/build-native.sh
make install
```

`scripts/build-native.sh` downloads the pinned libghostty-vt release, checks its SHA-256, and builds the native files nikol loads; run it once after cloning. `make install` builds nikol.app, puts it in `/Applications`, and links the `nikol` command inside it into `~/.local/bin`. Gradle downloads the JetBrains Runtime it builds with.

## The `nikol` command

The `nikol` command ships inside the app and is linked onto your `PATH` by `make install`. Agents use it to hand work to other agents, and you can use it to check your config, for example in a dotfiles repository's CI:

| Command | What it does |
|---|---|
| `nikol agent ...` | Starts, waits for and talks to worker agents; used by the entry agent (see [Orchestrate with Agents](docs/orchestration.md)) |
| `nikol settings lint [folder]` | Checks `settings.json`, its theme, sounds and shortcuts without nikol running |
| `nikol mod lint [folder]` | Checks the mods in a config folder without nikol running |

## Documentation

- [Settings](docs/settings.md)
- [Themes](docs/themes.md)
- [Mods](docs/mods/README.md)
- [Orchestrate with Agents](docs/orchestration.md)

## Development

```sh
./gradlew run                          # start the app
./gradlew jvmTest macosArm64Test       # run all tests
./gradlew lintMain                     # run detekt
```

Read [AGENTS.md](AGENTS.md) before changing the code: it holds the boundaries between terminal state, app state and the UI, and the rules for how nikol uses your agents and files. The design of each part is in [`docs/development/`](docs/development/).

## Acknowledgements

nikol is built on these projects:

- [libghostty-vt](https://ghostty.org) for terminal emulation
- [Compose Multiplatform](https://github.com/JetBrains/compose-multiplatform) and [Skia](https://skia.org) for drawing the window
- [JetBrains Runtime](https://github.com/JetBrains/JetBrainsRuntime), the Java runtime the app ships with
- [QuickJS](https://bellard.org/quickjs/), through [quickjs-kt](https://github.com/dokar3/quickjs-kt), for running mods
- [Figtree](https://github.com/erikdkennedy/figtree), the default interface font
- [Primer Primitives](https://github.com/primer/primitives) for the interface colors of the Light and Dark themes, and the [GitHub VS Code Theme](https://github.com/primer/github-vscode-theme), as converted by [iTerm2-Color-Schemes](https://github.com/mbadolato/iTerm2-Color-Schemes), for their terminal colors

The About window lists every library, font and theme in the app with its license text.

## License

[MIT](LICENSE)
