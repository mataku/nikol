# Orchestrate with Agents

Orchestrate with Agents, in the `+` menu, starts a coding agent that hands work to other agents. You talk to that agent, the entry; it decides which tasks to hand out, starts a worker for each, waits for its report, and tells you the result. Everything runs on your own Claude Code and Codex logins, in terminals inside nikol.

## Before you start

Agents reach nikol through the `nikol` command. Link it to the one inside the app, so that it is updated with the app:

```sh
ln -sf /Applications/nikol.app/Contents/app/resources/nikol ~/.local/bin/nikol
```

`make install` does this for you when you build nikol yourself. Any folder on your `PATH` works in place of `~/.local/bin`.

## Roles

A role tells the entry which agent to start for a kind of task, and tells that agent how to work. Each role is one md file in `~/.config/nikol/roles/` (or `$XDG_CONFIG_HOME/nikol/roles/`), named after the role:

```markdown
---
agent: codex
description: Reviews a change and reports problems, without editing
---
Review the change the task points to. Do not edit the project's files.
```

- `agent` is `claude`, `codex`, or the name of an agent you added in `settings.json`. Without it, the worker runs the same agent as the entry.
- `model` and `effort` are passed to the agent as they are; leave them out to use the agent's own defaults.
- `description` is what the entry reads when it picks a role, so say what the role is for.
- The text below the frontmatter goes before the task in the worker's prompt.

A worker writes its report to a file, so do not tell it to write no files at all; "do not edit the project's files" is fine.

`orchestrator.md` in the same folder is the entry's own role: its text goes into the entry's system prompt, so write there how you want work handed out. It is never started as a worker.

In Settings, Orchestration shows every role, lets you change its agent, model, effort and description, and opens its file for the rest. Show Templates writes example roles to a folder of nikol's own and opens it; copy the ones you want into the roles folder and edit them. nikol never writes a template into the roles folder by itself.

## Workers

A worker runs in a terminal of its own. It does not show as a tab: the sidebar lists it under the agent that started it, and clicking it shows its terminal over the entry's. Hide puts it away; it keeps working. Workers go with the entry: when the entry's agent exits or its tab closes, nikol closes the workers it started, and closing the tab asks first while one of them is running.

How much a worker may do without asking is set per agent in Settings:

- Claude Code: Auto (Claude Code decides which actions need your answer), Ask every time, or Bypass permissions. Bypass stops each worker at Claude Code's warning until you have accepted it once yourself.
- Codex: Workspace write with network (writes in the project and the run folder, never asks), or Full access.

If you replace `claude` or `codex` under `agents` in `settings.json`, your arguments decide and nikol adds no permission flags.

A worker that needs a decision it cannot make itself can ask the entry with `nikol agent ask`; it waits for the answer and carries on. When only you can decide, the entry stops the worker, asks you, and sends your answer to it afterwards. A worker can do nothing else with `nikol agent`: it cannot start or steer runs.

When nikol restarts with Restore workspaces on, a worker's tab resumes its session in the folder it was started in, with the permission flags Settings gives workers at that time, and the entry can still wait for it and send it more. A worker whose run cannot come back (its run folder is gone, its session is unknown, or its agent is no longer in the settings), or whose entry does not come back as an agent, is not restored, since nothing could wait for it and a resume typed by hand would run with your own defaults rather than a worker's.

## Run folders

Each worker's prompt and report are kept in a folder under `~/Library/Application Support/nikol/runs/`. Folders older than seven days go when nikol starts, unless their run came back after a restart, and Clean Now in Settings removes those of earlier sessions at once. The scripts that resume workers after a restart are in `~/Library/Application Support/nikol/resume/`, a folder no worker is given, and go after seven days too.

## What nikol adds

nikol changes nothing in Claude Code's or Codex's own settings, and starts every agent from a command you can see in its terminal. Settings lists the exact commands under What nikol runs.

- The entry starts with nikol's agent guide and the text of `orchestrator.md` in its system prompt: Claude Code through `--append-system-prompt-file`, Codex through `developer_instructions`. nikol writes these files into `~/Library/Application Support/nikol/orchestrator/`. Open a new tab after editing `orchestrator.md`.
- A worker's prompt gets the role's text before the task, and after it a line asking for the report file and saying how to ask the entry a question.
- A Claude Code worker also gets settings that allow writing that one report file, passed with `--settings`.
