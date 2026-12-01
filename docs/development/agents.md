# Agents in nikol

How nikol follows the status of coding agents in its tabs, and how an agent hands work to another agent through `nikol agent`. Read it before changing `agent/`, `run/`, `control/`, `cli/` or the `protocol` module, or anything about roles, workers or the orchestrator. The rules that hold for every change stay in `AGENTS.md`.

The rules here are the ones that no single function carries. How each function behaves is in its tests, and why it does not do the obvious thing is in a comment beside it, so read the code you change as well.

## Where things are

The `nikol agent` command is the Kotlin/Native program in `cli/` and talks to the app over a Unix socket at `~/Library/Application Support/nikol/nikol.sock`, in the shapes of the `protocol` module, which both sides share; `nikol agent-guide` explains it to agents. The app's side is `control.UnixSocketServer` and `control.AgentRunService`. The rules are plain functions in `run/`: how an agent is started (`startScript`), how a caller finds its tab (`callerTerminal`), which agent a run gets when the caller names none (`callerAgent`), and when a wait ends (`runOutcome`). A role is `run.Role`, read by `control.RoleFiles`; the orchestrator's launch is `state.orchestratorLaunch`.

## Agent status

A shell without prompt integration (OSC 133), such as zsh without a config for it, leaves a killed agent's last record until the next report, since nothing tells nikol that the prompt came back.

## Who may start and steer runs

A worker can call only `nikol agent ask` (anything else is `ErrorCodes.WORKER`), and a run answers only callers in the workspace that started it. Asking only hands text to the agent that started the run, which reads it as it reads a report, and the answer goes back as the output of the worker's own command rather than into its terminal. Whether a tab is a worker is `TerminalInfo.worker`, kept for the tab's lifetime and saved with the layout, not whether a run exists: a worker whose run is not restored after a restart must not become a caller. The agent that starts runs is not limited: one approval of `nikol agent start` lets it start a worker with more rights than its own, such as a Claude Code worker in auto mode, which the user accepted.

## Waiting

`wait` and `ask` hold a socket connection while they wait, so the service lets at most `MAX_CONTROL_CONNECTIONS - 8` of them wait at once and refuses the rest with an error, leaving room for `answer`, `send` and `start`. It refuses rather than times out, since an agent runs a timed-out wait again at once. A worker may have one `ask` waiting at a time, for at most 10 minutes, so that one worker cannot take those connections.

An answer goes to the question that is open when `answer` arrives, not necessarily the one the caller's wait returned: a worker that replaces its question gets the answer to the earlier one, which affects only that worker. A question, like a report, is printed by `nikol agent wait` as the worker wrote it, control characters included, for the caller's harness to read.

The service's bookkeeping per run (`Attentions`, `ReturnedOutcomes`, `resultsSeen`) is never cleared, as `AppState.runs` is not: both grow only with the runs started in one launch, a few dozen bytes each. If runs are ever removed from the state, remove them there too.

## Runs across restarts

A worker's run is saved with its tab (`SavedRun`) and comes back only when the resume can give the worker a worker's rights: its run folder is still a folder right under the runs folder, its session id is known, and its agent is still Claude Code or Codex itself. The rights are the ones the settings give workers when nikol restarts, not the ones it was started with, since a change in the settings is the user's choice for workers. The resume script is built from the same definitions as `start.sh` (`resumeScript`), changes to the folder nikol started the worker in rather than where its tab last was (which OSC 7 from any program can set, and which is Codex's writable root), and is written to `~/Library/Application Support/nikol/resume/`, never to the run folder, which a Codex worker may write. A worker tab whose run does not come back, or whose caller's tab does not resume an agent, is left out of the restored layout (`keepingTabs`, `callerResumes`), and the places that point at tabs move to match. It is not opened as a shell either: nothing would list it under a caller, and `claude --resume` typed as for an ordinary tab would run with the user's own defaults, which may give more than a worker gets, and a worker can bring that about by removing its own run folder. Run ids continue above every run of the earlier launch (`SavedLayout.nextRun`), so that an id left in the caller's conversation cannot reach a new run.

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

A worker's tab stays out of the tab bar and of next and previous tab while the tab of the agent that started it is open, and the sidebar lists it under that agent (`AppState.workers`). Choosing it shows its terminal in a popup over the caller's (`shownWorker`), and while it shows it takes input, copy, paste and Cmd+W. Workers go with their caller (`workersOf`): when the caller's tab closes, by Cmd+W or by its shell exiting, and when the agent in it exits, which is the foreground going back to the shell after a status report arrived in the tab since it last left the shell (`TerminalInfo.agentReportedSinceShell`). The records themselves cannot tell, since the shell's next prompt ends them before nikol sees the foreground change. Seeing the shell come back is not enough, since `nikol agent` typed into a shell and a restored tab before its resume go back to it as well. Suspending the caller's agent with Ctrl+Z also looks like an exit and closes its workers. So does a report (OSC 7501) printed by a program in a caller's tab where no agent runs, such as a shell that started a worker with `--agent`, once that program ends: this only ends workers and gives nothing more rights, and the check is not narrowed to the foreground process's name, since Claude Code cannot be told by its name and its real exits would be missed. The mark is set only while nikol has seen a program other than the shell in the foreground, since a program that ends before that would never reset it. The foreground is read about once a second, so an agent followed within that second by another program (`claude; codex`) is not seen to exit, and its workers stay with the tab as they did before this rule. A worker started from a shell with `--agent` is not restored after a restart, since its caller's tab resumes no agent. The workers leave the state with the caller, so that none is an ordinary tab in between. Closing a caller's tab asks first while its own agent or one of its workers runs.
