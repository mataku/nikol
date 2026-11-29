# Agents in nikol

How nikol follows the status of coding agents in its tabs, and how an agent hands work to another agent through `nikol agent`. Read it before changing `agent/`, `run/`, `control/`, `cli/` or the `protocol` module, or anything about roles, workers or the orchestrator. The rules that hold for every change stay in `AGENTS.md`.

## Agent status

Agent status comes only from OSC 7501 reports, never from screen text, and only while a program other than the shell is in the foreground, since any output can carry a report; a clear is taken from anyone. When the shell reports a new prompt (OSC 133 `A`), only unread `done` and `error` records stay, and they go once seen. A shell without that integration, such as zsh without a config for it, leaves a killed agent's last record until the next report.

## Runs

A coding agent in a tab can hand work to another agent, which runs in a new tab next to it, through the `nikol agent` command (`nikol agent-guide` explains it to agents). The command is the Kotlin/Native program in `cli/` and talks to the app over a Unix socket at `~/Library/Application Support/nikol/nikol.sock`, in the shapes of the `protocol` module, which both sides share. The app's side is `control.UnixSocketServer`, through FFM since the JDK's Unix-domain channels give no peer process id on macOS, and `control.AgentRunService`. The rules are plain functions in `run/`: how an agent is started (`startScript`), how a caller finds its tab (`callerTerminal`), which agent a run gets when the caller names none (`callerAgent`, the agent in the caller's tab), and when a wait ends (`runOutcome`).

- A worker's report comes only from the file the worker is asked to write (`result.md` in its run folder), never from its screen or its transcript, so that any agent works and a change to an agent's transcript format cannot break it.
- A run moves on terminal events in `AppStore` (`AgentRun.foreground`, `AgentRun.reported`), not from reading `AgentRecords` later, whose records `seen()` and prompt starts rewrite. A run follows the first record its agent reports, which for Claude Code and Codex is the program itself (an empty id), so that a subagent's `done` does not end it.
- Workers run as TUIs in tabs, never headless: the TUI asks before it uses an API key in the environment, while `claude -p` uses one without asking.

## What a worker may do

A worker cannot call `nikol agent` (`ErrorCodes.WORKER`), and a run answers only callers in the workspace that started it, so that a worker with fewer rights, such as Codex in its sandbox, cannot start or steer a Claude Code worker in auto mode, which runs most commands without asking. The agent that starts runs is not limited: one approval of `nikol agent start` lets it start such a worker, which the user accepted.

How much a worker may do unasked is the user's choice in the settings, per agent (`WorkerPermission`, saved as `workerPermissions`); nikol adds the chosen flags only to an agent the user has not replaced in the `agents` setting (`workerPermission`), since nikol's flags would override the permission a replacement sets in its own way, such as Codex's `-c sandbox_mode=…`.

Claude Code workers run in auto mode (`--permission-mode auto`) by default rather than with `--dangerously-skip-permissions`, which warns on every start until someone accepts; nikol must not accept for the user, so a worker would stop there, and the settings say so beside that choice. Since auto mode judges a write outside the project on its own, and the report is one, nikol passes settings that allow writes to that run's `result.md` and nothing else as JSON with `--settings` (`settingsFlag`, `workerSettings`), as an argument rather than a file that another worker could change before Claude Code reads it; the agent's own settings stay as they are.

## What a worker writes is untrusted

`result.md` is read only as a regular file, without following links, and cut at 4 MiB, and old run folders are deleted without going through links. The socket server checks the caller's process before it reads anything, reads at most 2 MiB with a 10-second timeout, and a `wait` stops once its caller hangs up.

## Roles

A role (`run.Role`) is one md file in the roles folder (`$XDG_CONFIG_HOME/nikol/roles/<name>.md`): its frontmatter names the agent, the model, the effort and what the role is for, and its body is put before the task in the worker's prompt. `nikol agent start --role` picks one and `nikol agent roles` lists them.

- A role's name is checked before it becomes a path, since it comes from an agent; links are followed, for dotfiles, so the roles folder is trusted as `settings.json` is.
- A model or an effort must be letters, digits and `. _ : / [ ] -` (`isChoiceValue`): the orchestrator's line is typed into the user's shell, where fish reads backslashes inside single quotes.
- An agent named with `--agent` replaces the role's agent, and then the role's model and effort are left out (`launchFor`), since they were chosen for the other agent.
- An agent passes a model and an effort only through its `modelArgs` and `effortArgs`, so an agent added in the `agents` setting that has none ignores them; one that replaces `claude` or `codex` with the same program keeps the default's `modelArgs`, `effortArgs` and `settingsFlag` where it gives none (`agentsWith`), but no settings flag when its arguments already pass one, and `"settingsFlag": ""` turns it off.
- Roles can be changed in the settings: `withFields` replaces only the agent, model, effort and description keys of the frontmatter, on the file read again just before the write, so that a body edited in another app and keys nikol does not know stay; the write goes through links, as for `settings.json`. A description is one line of visible text, so that it cannot end the frontmatter or add a key.

## The orchestrator

`roles/orchestrator.md` is the entry's own role (`ORCHESTRATOR_ROLE`), kept with the workers' so that every "how the agent should behave" is in one folder. Orchestrate with Agents starts its agent (`claude` or `codex`) with its model and effort, and puts the agent guide and the role's body into the agent's system prompt (`orchestratorLaunch`), so that the user's rules for handing work out hold from the first task; a first message would be taken as a task and answered.

- Claude Code reads them from a file through `--append-system-prompt-file`; Codex takes them only as the value of `developer_instructions`, so a script under `/bin/sh` passes the file's text, since typed into fish or zsh it would need each shell's quoting.
- The files go to nikol's own folder (`~/Library/Application Support/nikol/orchestrator/`), written again on each launch and moved into place so that a link there is replaced, not followed.
- The guide text exists once, in the `protocol` module (`AGENT_GUIDE`, `guideWith`), for both this prompt and `nikol agent-guide`, which adds the role's body too (`agent.guide`).
- It is never listed by `nikol agent roles` or started with `--role`, since a worker with the entry's instructions would hand work out again; the check is by name, so a role file linked to `orchestrator.md` does pass its instructions to a worker, which only the user, who owns the folder, can set up.
- The app reads it when the `+` menu opens and when Orchestrate is chosen, once per click.

## Worker tabs

A worker's tab stays out of the tab bar and of next and previous tab while the tab of the agent that started it is open (`AgentRun.caller`, `AppState.workers`); the sidebar lists it under that agent, with a placeholder row until its first status report, so that a worker stopped at a prompt can still be reached. Choosing it shows its terminal in a popup over the caller's (`shownWorker`), and while it shows it is `AppState.active`, so that input, copy, paste and Cmd+W go to the worker. Once the caller's tab closes, its workers are ordinary tabs again.

## Run folders

Run folders can be cleaned from the settings (`RunFolders`); a folder of a run whose tab is open, or one made in the last minute, stays.
