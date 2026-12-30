# Orchestrate with Agents

Orchestrate with Agents, in the `+` menu, starts a coding agent that hands work to other agents. You talk to that agent, the entry; it decides which tasks to hand out, starts a worker for each, waits for its report, and tells you the result. Everything runs on your own Claude Code and Codex logins, in terminals inside Nikol.

## What it is for

Nikol's orchestration is a way of handing work between coding agents that belongs to none of them. Three parts make it:

- **Roles you write.** A role is one md file: which agent runs it, with which model and effort, what it is for, and how it should work. The same roles serve every agent, so moving a role from one agent to another is a change of one line.
- **An entry that orchestrates.** The agent you talk to gets Nikol's guide and your `orchestrator.md` in its system prompt, and from then on it hands work out by role. It does so through the `nikol agent` command in its shell, not through a plugin, an MCP server or an agent's own subagents, so nothing has to be installed into the agent.
- **Workers that need nothing from their agent but a terminal.** A worker is an agent started in a tab of its own with a prompt, and Nikol reads only what any agent can give: the report the worker writes to a file, and its status when the agent reports one (OSC 7501). It never follows a run through an agent's screen or transcript, so an agent's update cannot break a run, and an agent you add in `settings.json` can be a worker as well as Claude Code and Codex.

What follows from that:

- One task can use several agents, for example a change written by Claude Code and reviewed by Codex, each on its own login.
- Every worker runs where you can see it, as the same TUI you would start by hand, and you can watch it or answer it at any time.
- Your roles stay yours: Nikol ships templates, copies one into the roles folder only when you click Add Template Set…, never replaces a role you have, and changes nothing in the agents' own settings.

For now the entry is Claude Code or Codex, and only their sessions come back after Nikol restarts, since resuming needs each agent's own session id; workers can be any agent Nikol knows.

## Before you start

Agents reach Nikol through the `nikol` command. Link it to the one inside the app, so that it is updated with the app:

```sh
ln -sf /Applications/Nikol.app/Contents/app/resources/nikol ~/.local/bin/nikol
```

`make install` does this for you when you build Nikol yourself. Any folder on your `PATH` works in place of `~/.local/bin`.

Codex reaches Nikol only when its sandbox allows network access. Workers get it from the Codex permission in Settings; when the entry is Codex, turn it on in your own Codex configuration (`sandbox_workspace_write.network_access=true`) or run it with full access.

## Roles

Roles are optional. Without any, Orchestrate with Agents starts the entry with Nikol's guide alone, and every worker runs on the entry's agent with only the task the entry writes. What roles add is the entry's policy (`orchestrator.md`: when to hand work out, a new reviewer for each change, what workers may do with git) and instructions for each kind of task. The quickest start is Add Template Set… in Settings, Orchestration.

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

In Settings, Orchestration shows every role, lets you change its agent, model, effort and description, and shows its file in the Finder for the rest, to open in the editor you choose. Add Template Set… copies a set of example roles into the roles folder, and Show Templates opens a folder of Nikol's own with them, to read first. They come in two sets, each with `orchestrator.md`, `project.md` and seven workers: `investigate` (reads and answers, changes nothing), `architect` (works out a design before any code is written, changes nothing), `implement` (adds or changes what the program does), `bugfix` (reproduces a bug before it fixes it), `perf` (measures before and after, and keeps only what the numbers support), `refactor` (changes structure, not behaviour) and `review` (reviews a change with the lens the entry names, and never edits). The roles in `any-agent/` name no agent, so every worker runs on the entry's agent, whichever it is. In `claude-and-codex/` the workers run on Claude Code and the reviewer on Codex, so that a change is reviewed by another model than the one that wrote it; to do the same with `any-agent/`, add an `agent:` line to `review.md` that names an agent other than the entry's. Add Template Set… adds the files of one set that the roles folder does not have yet, and keeps every file already there, also an empty one: delete a file first to get the template's. Edit the files afterwards as your own. Nikol never writes a template into the roles folder by itself.

The templates are kept short on purpose and leave the rest to the model's judgment and the project's instruction files. Their `orchestrator.md` has the entry start a new review worker once the work is complete, send fixes back to the worker that made the change, and follow the project's instructions and yours on commits and pushes.

The templates have the entry keep going rather than wait for you. It decides what a design leaves open and tells you each decision with its reason in its report; it asks first only when the answer would change what you asked for or only you can know it. When a review still has findings after two rounds, or a task failed twice, it sets that work aside, goes on with what does not build on it, and lists what it set aside in its report. Commits, pushes and pull requests are the exception: the templates give no default for them, so the entry stops there unless the project's instruction files or you say what it may do. To be asked more often, edit the files after you add them: the lines to change are the `architect` line under Roles, Review findings and Reading reports.

The worker roles tell each worker to run nothing that reaches beyond your machine, such as a push or a deploy; that is an instruction to the agent, so the permissions you give workers in Settings still decide what they can do. A Codex reviewer in the workspace-write sandbox may be unable to run a project's build, for example when the build writes outside the project; its findings are then marked as read only, not proven by a run.

`project.md` is the same for a project's orchestrator (see [Projects](#projects)), which reads it instead of `orchestrator.md`, not after it: a rule you added to `orchestrator.md` holds in a project only when `project.md` has it too. Without `project.md`, a project follows `orchestrator.md`. The template has the rules of the one for `orchestrator.md`, and adds how to carry work on over many conversations: in pieces that can each be merged on their own, one after another. It agrees on a new project's first pieces and their order with you, and from then on goes from one piece to the next without waiting; it stops for you only when what it found changes what is built, or before a step that cannot be undone. It is never started as a worker either; if you had a worker role of that name, give it another.

## Projects

A project is for work that takes days and several pull requests, such as moving an app to a new Ruby, or that never ends, such as looking into errors as they come. Orchestrate with Agents keeps such work in one conversation, which an agent shortens once it gets long, and what it keeps then is not certain. A project keeps it in notes instead, and starts from them.

Choose New… in the Project menu, or click + beside Projects in the sidebar once you have a project, and give it a title, what it is for, the repositories it changes, one folder per line, and instructions for its orchestrator. Create opens it in a workspace of its own, named after the project, with an orchestrator running in the first repository. The orchestrator hands work out as the one from Orchestrate with Agents does, with the same roles, and its workers can be Claude Code or Codex.

- Opening a project does not send the orchestrator anything. It reads its notes when you give it the first message, so "go on" is enough.
- The notes are two files in the project's folder: `state/now.md`, what is in progress and what was decided, which it reads each time, and `state/log.md`, what is finished, which it searches when it needs to.
- Close the workspace when you are done for the day. Opening the project again, or restarting Nikol, starts a new orchestrator, which goes on from the notes; the old conversation is not resumed, and its workers do not come back.
- The sidebar lists the open projects under Projects, each with its agents, and the other workspaces under Workspaces. Projects shows only while a project is open or not done yet. Drag a heading to put one section above the other; ⌘1 to ⌘9 follow the order you see.
- The button beside the Projects heading, or Show All in the Project menu, opens the list of all projects, open or not, to open, edit or mark one done. A done project stays in the list, under Done, and leaves the Project menu; one that never ends needs no mark. Give the list a key in Settings, under Keyboard.
- Edit Current… changes the project on screen. Its orchestrator reads the change the next time the project opens.
- Claude Code asks at each start whether to trust the repositories after the first, since they lie outside the folder it runs in.

Projects are kept in `~/Library/Application Support/nikol/projects/`. To remove one, close its workspace, quit Nikol and delete its folder there.

## Workers

A worker runs in a terminal of its own. It does not show as a tab: the sidebar lists it under the agent that started it, and clicking it shows its terminal over the entry's. Hide puts it away; it keeps working. Workers go with the entry: when the entry's agent exits or its tab closes, Nikol closes the workers it started, and closing the tab asks first while one of them is running.

Nikol's guide tells the entry to run workers that change files one after another, in its own folder unless it chooses another, and side by side only when your project's instructions or you say how to give each its own folder, such as a git worktree, since two copies of a project can clash over containers (docker compose), ports and caches. To let it, write in the project's instruction files how to make such a folder and what to do with it afterwards. Workers that change nothing, such as investigate, can run side by side; those that build or run tests, reviewers included, do not run two at once in one folder. This is an instruction to the entry, not a check Nikol makes: Nikol starts a worker in whatever folder the entry names, so do not edit files in a folder where a worker is changing files.

The entry closes a worker it will not send more to with `nikol agent close <run>...`, as Nikol's guide tells it to; a wait for a closed run still prints the report it left. So that workers do not pile up when it forgets, Nikol keeps at most five idle workers for each entry (Keep at most under Idle workers in Settings: 1, 2, 3, 5, 10 or no limit, saved as `workers.idleLimit`). A worker is idle when it has given its report, or its agent exited, and waits for more instructions; when one more becomes idle, the idle one that worked longest ago closes. You can close workers yourself from the sidebar: right-click the entry for Close Idle Workers (those that reported done or failed, or whose agent exited, and that ask nothing), or a worker for Close, which asks first while it works.

How much a worker may do without asking is set per agent in Settings:

- Claude Code: Auto (Claude Code decides which actions need your answer), Ask every time, or Bypass permissions. Bypass stops each worker at Claude Code's warning until you have accepted it once yourself.
- Codex: Workspace write with network (writes in the project and the run folder, never asks), or Full access.

If you replace `claude` or `codex` under `agents` in `settings.json`, your arguments decide and Nikol adds no permission flags.

A worker that needs a decision it cannot make itself can ask the entry with `nikol agent ask`; it waits for the answer and carries on. When only you can decide, the entry stops the worker, asks you, and sends your answer to it afterwards. A worker can do nothing else with `nikol agent`: it cannot start or steer runs.

When Nikol restarts with Restore workspaces on, a worker whose agent saved its session (see History below) resumes it in the folder it was started in, with the permission flags Settings gives workers at that time, and the entry can still wait for it and send it more. A worker whose run cannot come back (its run folder is gone, its session is unknown, or its agent is no longer in the settings), or whose entry does not come back as an agent, is not restored, since nothing could wait for it and a resume typed by hand would run with your own defaults rather than a worker's.

## History

Each worker is a real Claude Code or Codex session, so without care every worker would add to your own lists: Claude Code's `/resume`, Codex's `codex resume`, the prompt history that up-arrow recalls, and your shell's history. Save workers' history in Settings, off by default, decides what is kept.

- Off: a Claude Code worker starts with `CLAUDE_CODE_SKIP_PROMPT_HISTORY=1`, so Claude Code keeps neither its conversation nor its prompts. It is not in `/resume`, and it does not come back after Nikol restarts: the entry starts the task again. A Codex worker starts with `-c history.persistence=none`, so Codex keeps no prompt history; Codex has no way to keep its session itself off disk in the terminal app, so the session is still in `codex resume` and comes back after a restart.
- On: both agents keep everything, as when you start them yourself, and Claude Code workers come back after a restart.
- If you replace `claude` or `codex` under `agents` in `settings.json`, Nikol adds neither, whatever this setting says.

Whatever the setting, the line Nikol types to start or resume a worker begins with a space. fish leaves such lines out of its history; zsh does so only with `setopt HIST_IGNORE_SPACE`, and bash only with `HISTCONTROL=ignorespace`. Nikol does not change your shell's settings, so in other shells the line stays in the history. The script it names goes after seven days, and running it again before then would start an agent with a worker's permissions outside any run, so do not run it from the history by hand.

## Run folders

Each worker's prompt and report are kept in a folder under `~/Library/Application Support/nikol/runs/`. Folders older than seven days go when Nikol starts, unless their run came back after a restart, and Clean Now in Settings removes those of earlier sessions at once. The scripts that start workers are in `~/Library/Application Support/nikol/start/`, and those that resume them after a restart in `~/Library/Application Support/nikol/resume/`, folders no worker is given, and go after seven days too.

## What Nikol adds

Nikol changes nothing in Claude Code's or Codex's own settings, and starts every agent from a command you can see in its terminal. Settings lists the exact commands under What Nikol runs.

- A project's orchestrator starts through a script in the project's `launch/` folder, with the agent guide, `project.md` or `orchestrator.md`, and the project with the rules for its notes in its system prompt. It may read and write the project's `state/` folder without asking: Claude Code through `--settings`, Codex through `--add-dir`. That it writes nowhere else in the project's folder is an instruction, not a limit. Settings shows the lines and the text.
- The entry starts with Nikol's agent guide and the text of `orchestrator.md` in its system prompt: Claude Code through `--append-system-prompt-file`, Codex through `developer_instructions`. Nikol writes these files into `~/Library/Application Support/nikol/orchestrator/`. Open a new tab after editing `orchestrator.md`.
- A worker's prompt gets the role's text before the task, and after it a line asking for the report file and saying how to ask the entry a question.
- A Claude Code worker also gets settings that allow writing that one report file, passed with `--settings`.
- While Save workers' history is off, a Claude Code worker's start script exports `CLAUDE_CODE_SKIP_PROMPT_HISTORY=1`, and a Codex worker gets `-c history.persistence=none` (see History).
