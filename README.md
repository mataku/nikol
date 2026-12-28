<p align="center"><img src="packaging/nikol.svg" alt="" width="128"></p>

<h1 align="center">Nikol</h1>

<p align="center">A macOS terminal for running shells and coding agents side by side.</p>

Nikol groups your terminals into workspaces, shows at a glance which coding agent is working, done or waiting for you, and lets an agent hand work to other agents in tabs next to it. It is written in Kotlin with Compose Desktop on top of [libghostty-vt](https://github.com/ghostty-org/ghostty). The name comes from the Nicol prism, which splits one beam of light into two, spelled with the k of Kotlin.

Nikol is a personal project, built for my own use.

![The Nikol window: agents under their workspaces in the sidebar, a Claude Code pane beside a shell in one tab, and the footer](docs/images/hero.png)

## Features

### Workspaces, tabs and split panes

A workspace is a group of tabs, and a tab can be split into panes (⌘D, ⌘⇧D). Each pane has a header with the repository, the worktree inside it and the branch, so you can tell where every pane works when many of them run over several worktrees. Find (⌘F) searches the scrollback of the tab on screen.

Workspaces come back as they were when you open Nikol again, and tabs that ran Claude Code or Codex resume their session. With Keep programs running after Quit (off by default, in Settings), every program in your tabs, such as a dev server, keeps running while Nikol is closed, and the next launch shows each tab where it was.

### Agent status

The sidebar lists every agent in your tabs with its state: working, done, error, or waiting for you. A notice and a sound tell you when an agent finishes or needs an answer, ⌘J goes to the next agent waiting for you, and the Dock badge counts the agents waiting. Claude Code and Codex report their state to Nikol (OSC 7501).

### Orchestrate with Agents

![An agent running Claude Code that hands work to its Claude Code and Codex workers, listed under it in the sidebar](docs/images/orchestration.png)

Orchestrate with Agents, in the tab bar's `+` menu, starts a coding agent that hands work to other agents. Each worker is the same TUI you would start by hand, running in a tab of its own on your own Claude Code or Codex login, and reports back through a file it writes, so any agent you add under `agents` in `settings.json` can be a worker as well as Claude Code and Codex. Roles you write as Markdown files decide which agent, model and instructions each kind of task gets; Nikol ships template sets you can copy in from Settings. See [Orchestrate with Agents](docs/orchestration.md).

### Scheduler

The Scheduler button in the tab bar opens a pane of tasks that start Claude Code or Codex with a prompt in a folder of your choice, every 15, 30 or 60 minutes or at a time on chosen days. Each run opens as a tab of the Scheduler workspace without taking the screen, and the last five ended runs of a task stay there to read. Tasks run only while Nikol is open, and are kept in `scheduled-tasks.json` next to `settings.json`. See [Scheduler](docs/scheduler.md).

### Lenses

![A side lens showing a Markdown file, a header button and a popup lens listing Docker containers, from the examples in examples/lenses](docs/images/lenses.png)

Lenses add features in parts that look like the rest of Nikol: a panel beside the terminal, a popup opened by a key, a button in the tab bar, or the footer. A lens is a small JavaScript program that reads what Nikol knows, such as workspaces, tabs and agents, and builds its view from Nikol's own components, with colors named rather than given, so it follows the theme as Nikol's own parts do; a panel lens can also show a web page, such as a dev server's. A lens runs with your rights, so put in only lenses whose code you have read or whose author you trust. See [Lenses](docs/lenses/README.md) and the examples in [`examples/lenses/`](examples/lenses/).

Try each component in the browser in the [lens component catalog](https://mataku.github.io/nikol/lens/).

#### Writing lenses with a coding agent

A plugin for Claude Code and Codex, `nikol-lens`, teaches a coding agent to write lenses without this repository at hand. In Claude Code (for Codex, see the Lenses docs):

```
/plugin marketplace add mataku/nikol
/plugin install nikol@nikol
```

### Actions

An action is a JavaScript file of yours that runs when you press its key or choose it in the shortcut list (⌘/): it asks for a line of text or a choice from a list, runs programs and reads what they print, and ends. It is where a shell function goes that should work in any shell and while a coding agent holds the tab, such as one that asks for a name and creates a git branch. An action runs any program with your rights, so keep only code you trust in the actions folder. See [Actions](docs/actions.md).

### Themes and settings

Settings (⌘,) writes `settings.json` in `~/.config/nikol/` (`$XDG_CONFIG_HOME/nikol/` when set), and when that file is a link into a dotfiles repository, saving writes through the link. Themes change both the terminal's colors and Nikol's own: Default, Light, Dark, System, Neon (Default's background with the icon's pink and cyan), or a Ghostty-format theme file of your own. Most shortcuts can be changed on the Keyboard page, and ⌘/ lists every command with its key: type to filter, and Return runs the selected one. See [Settings](docs/settings.md) and [Themes](docs/themes.md).

## Requirements

- macOS 26 or later
- Apple Silicon
- Xcode command line tools, to build

## Install

Nikol is built from source.

```sh
git clone https://github.com/mataku/nikol.git
cd nikol
scripts/build-native.sh
make install
```

`scripts/build-native.sh` downloads the pinned libghostty-vt release, checks its SHA-256, and builds the native files Nikol loads. `make install` builds Nikol.app, puts it in `/Applications`, and links the `nikol` command inside it into `~/.local/bin`. Gradle downloads the JetBrains Runtime it builds with.

## The `nikol` command

Agents use the `nikol` command to hand work to other agents, and you can use it to check your config:

| Command | What it does |
|---|---|
| `nikol agent ...` | Starts, waits for and talks to worker agents (see [Orchestrate with Agents](docs/orchestration.md)) |
| `nikol settings lint [folder]` | Checks `settings.json`, its theme, sounds and shortcuts without Nikol running |
| `nikol lens lint [folder]` | Checks the lenses in a config folder without Nikol running |
| `nikol --version` | Prints the version of the command, which is the one its [release](https://github.com/mataku/nikol/releases) is named after |

To check a dotfiles repository on CI without building Nikol, download the command from a [release](https://github.com/mataku/nikol/releases). The Linux build (`nikol-linux-x64`) has the two lints only; on an Apple Silicon macOS runner, use `nikol-macos-arm64`.

```sh
curl -fsSLO https://github.com/mataku/nikol/releases/latest/download/nikol-linux-x64.tar.gz
curl -fsSL https://github.com/mataku/nikol/releases/latest/download/nikol-linux-x64.tar.gz.sha256 | sha256sum -c -
tar -xzf nikol-linux-x64.tar.gz
nikol-linux-x64/nikol settings lint path/to/nikol
nikol-linux-x64/nikol lens lint path/to/nikol/lenses
```

On a macOS runner, `shasum -a 256 -c -` reads the same `.sha256` file. The file comes from the same release as the archive, so this check catches a broken download and not a release whose files were replaced. To catch that too, download from one tag (`releases/download/<tag>/nikol-linux-x64.tar.gz`) and compare the archive with a SHA-256 kept in your own repository: `echo "<sha256>  nikol-linux-x64.tar.gz" | sha256sum -c -`.

The lens lint runs each lens's top-level JavaScript, and both lints follow links out of the folder: the settings lint reads what `settings.json`, the theme and the sounds link to, and the lens lint checks the folder that a linked lenses folder or lens folder points to. So lint a folder from a pull request you do not trust only in a job with a read-only token and no secrets, on a GitHub-hosted runner: on `pull_request`, not on `pull_request_target` or another trigger that has secrets, and not on a self-hosted runner. Give the job `timeout-minutes`, since each lens may run for two seconds.

## Development

```sh
./gradlew run                          # start the app
./gradlew jvmTest macosArm64Test       # run all tests
./gradlew lintMain                     # run detekt and the architecture tests
```

Read [AGENTS.md](AGENTS.md) before changing the code: it holds the boundaries between terminal state, app state and the UI, and the rules for how Nikol uses your agents and files. The design of each part is in [`docs/development/`](docs/development/).

## Acknowledgements

Nikol is built on these projects:

- [libghostty-vt](https://ghostty.org) for terminal emulation
- [Compose Multiplatform](https://github.com/JetBrains/compose-multiplatform) and [Skia](https://skia.org) for drawing the window
- [JetBrains Runtime](https://github.com/JetBrains/JetBrainsRuntime), the Java runtime the app ships with
- [QuickJS](https://bellard.org/quickjs/), through [quickjs-kt](https://github.com/dokar3/quickjs-kt), for running lenses
- [Figtree](https://github.com/erikdkennedy/figtree), the default interface font
- [Primer Primitives](https://github.com/primer/primitives) for the interface colors of the Light and Dark themes, and the [GitHub VS Code Theme](https://github.com/primer/github-vscode-theme), as converted by [iTerm2-Color-Schemes](https://github.com/mbadolato/iTerm2-Color-Schemes), for their terminal colors

These are the main ones: About Nikol, in the Nikol menu, lists every library, font and theme in the app with its license text.

## License

[MIT](LICENSE)
