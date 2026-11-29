# Agents in nikol

How nikol follows the status of coding agents in its tabs, and how an agent hands work to another agent through `nikol agent`. Read it before changing `agent/`, `run/`, `control/`, `cli/` or the `protocol` module, or anything about roles, workers or the orchestrator. The rules that hold for every change stay in `AGENTS.md`.

The rules here are the ones that no single function carries. How each function behaves is in its tests, and why it does not do the obvious thing is in a comment beside it, so read the code you change as well.

## Where things are

The `nikol agent` command is the Kotlin/Native program in `cli/` and talks to the app over a Unix socket at `~/Library/Application Support/nikol/nikol.sock`, in the shapes of the `protocol` module, which both sides share; `nikol agent-guide` explains it to agents. The app's side is `control.UnixSocketServer` and `control.AgentRunService`. The rules are plain functions in `run/`: how an agent is started (`startScript`), how a caller finds its tab (`callerTerminal`), which agent a run gets when the caller names none (`callerAgent`), and when a wait ends (`runOutcome`). A role is `run.Role`, read by `control.RoleFiles`; the orchestrator's launch is `state.orchestratorLaunch`.

## Agent status

A shell without prompt integration (OSC 133), such as zsh without a config for it, leaves a killed agent's last record until the next report, since nothing tells nikol that the prompt came back.

## Who may start and steer runs

A worker cannot call `nikol agent` (`ErrorCodes.WORKER`), and a run answers only callers in the workspace that started it. The agent that starts runs is not limited: one approval of `nikol agent start` lets it start a worker with more rights than its own, such as a Claude Code worker in auto mode, which the user accepted.

How much a worker may do unasked is the user's choice in the settings, per agent (`WorkerPermission`), and the settings show beside that choice what each one means.

## What a worker writes is untrusted

- `result.md` is read only as a regular file, without following links, and cut at 4 MiB.
- Old run folders are deleted without going through links.
- The socket server checks the caller's process before it reads anything, reads at most 2 MiB with a 10-second timeout, and a `wait` stops once its caller hangs up.

## Roles and the orchestrator

A role is one md file in the roles folder (`$XDG_CONFIG_HOME/nikol/roles/<name>.md`): its frontmatter names the agent, the model, the effort and what the role is for, and its body is put before the task in the worker's prompt. `roles/orchestrator.md` is the entry's own role, which Orchestrate with Agents puts into its agent's system prompt with the agent guide. Templates for it and two workers come with the app (`src/jvmMain/resources/role-templates/`); Show Templates in the settings writes them to nikol's own folder (`~/Library/Application Support/nikol/role-templates/`) and opens it, and the user copies one into the roles folder. They are never written into the roles folder, so that no text reaches an agent before the user has read it, and they name no model, since model names change and depend on the user's plan.

- The guide text exists once, in the `protocol` module (`AGENT_GUIDE`, `guideWith`), for both the orchestrator's system prompt and `nikol agent-guide`; do not copy it elsewhere.
- The orchestrator's role is never listed or started as a worker, and the check is by name, so a role file linked to `orchestrator.md` does pass the entry's instructions to a worker. Only the user, who owns the roles folder, can set that up, so it is left as it is.

## Worker tabs

A worker's tab stays out of the tab bar and of next and previous tab while the tab of the agent that started it is open, and the sidebar lists it under that agent (`AppState.workers`). Choosing it shows its terminal in a popup over the caller's (`shownWorker`), and while it shows it takes input, copy, paste and Cmd+W. Once the caller's tab closes, its workers are ordinary tabs again.
