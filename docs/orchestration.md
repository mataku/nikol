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

The entry closes a worker it will not send more to with `nikol agent close <run>...`, as nikol's guide tells it to; a wait for a closed run still prints the report it left. So that workers do not pile up when it forgets, nikol keeps at most five idle workers for each entry (Keep at most under Idle workers in Settings: 1, 2, 3, 5, 10 or no limit, saved as `workers.idleLimit`). A worker is idle when it has given its report, or its agent exited, and waits for more instructions; when one more becomes idle, the idle one that worked longest ago closes. You can close workers yourself from the sidebar: right-click the entry for Close Idle Workers (those that reported done or failed, or whose agent exited, and that ask nothing), or a worker for Close, which asks first while it works.

How much a worker may do without asking is set per agent in Settings:

- Claude Code: Auto (Claude Code decides which actions need your answer), Ask every time, or Bypass permissions. Bypass stops each worker at Claude Code's warning until you have accepted it once yourself.
- Codex: Workspace write with network (writes in the project and the run folder, never asks), or Full access.

If you replace `claude` or `codex` under `agents` in `settings.json`, your arguments decide and nikol adds no permission flags.

A worker that needs a decision it cannot make itself can ask the entry with `nikol agent ask`; it waits for the answer and carries on. When only you can decide, the entry stops the worker, asks you, and sends your answer to it afterwards. A worker can do nothing else with `nikol agent`: it cannot start or steer runs.

When nikol restarts with Restore workspaces on, a worker whose agent saved its session (see History below) resumes it in the folder it was started in, with the permission flags Settings gives workers at that time, and the entry can still wait for it and send it more. A worker whose run cannot come back (its run folder is gone, its session is unknown, or its agent is no longer in the settings), or whose entry does not come back as an agent, is not restored, since nothing could wait for it and a resume typed by hand would run with your own defaults rather than a worker's.

## History

Each worker is a real Claude Code or Codex session, so without care every worker would add to your own lists: Claude Code's `/resume`, Codex's `codex resume`, the prompt history that up-arrow recalls, and your shell's history. Save workers' history in Settings, off by default, decides what is kept.

- Off: a Claude Code worker starts with `CLAUDE_CODE_SKIP_PROMPT_HISTORY=1`, so Claude Code keeps neither its conversation nor its prompts. It is not in `/resume`, and it does not come back after nikol restarts: the entry starts the task again. A Codex worker starts with `-c history.persistence=none`, so Codex keeps no prompt history; Codex has no way to keep its session itself off disk in the terminal app, so the session is still in `codex resume` and comes back after a restart.
- On: both agents keep everything, as when you start them yourself, and Claude Code workers come back after a restart.
- If you replace `claude` or `codex` under `agents` in `settings.json`, nikol adds neither, whatever this setting says.

Whatever the setting, the line nikol types to start or resume a worker begins with a space. fish leaves such lines out of its history; zsh does so only with `setopt HIST_IGNORE_SPACE`, and bash only with `HISTCONTROL=ignorespace`. nikol does not change your shell's settings, so in other shells the line stays in the history. The script it names goes after seven days, and running it again before then would start an agent with a worker's permissions outside any run, so do not run it from the history by hand.

## Run folders

Each worker's prompt and report are kept in a folder under `~/Library/Application Support/nikol/runs/`. Folders older than seven days go when nikol starts, unless their run came back after a restart, and Clean Now in Settings removes those of earlier sessions at once. The scripts that start workers are in `~/Library/Application Support/nikol/start/`, and those that resume them after a restart in `~/Library/Application Support/nikol/resume/`, folders no worker is given, and go after seven days too.

## What nikol adds

nikol changes nothing in Claude Code's or Codex's own settings, and starts every agent from a command you can see in its terminal. Settings lists the exact commands under What nikol runs.

- The entry starts with nikol's agent guide and the text of `orchestrator.md` in its system prompt: Claude Code through `--append-system-prompt-file`, Codex through `developer_instructions`. nikol writes these files into `~/Library/Application Support/nikol/orchestrator/`. Open a new tab after editing `orchestrator.md`.
- A worker's prompt gets the role's text before the task, and after it a line asking for the report file and saying how to ask the entry a question.
- A Claude Code worker also gets settings that allow writing that one report file, passed with `--settings`.
- While Save workers' history is off, a Claude Code worker's start script exports `CLAUDE_CODE_SKIP_PROMPT_HISTORY=1`, and a Codex worker gets `-c history.persistence=none` (see History).
