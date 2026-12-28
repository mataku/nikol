# Scheduler

The Scheduler starts Claude Code or Codex with a prompt you wrote, in a folder you chose, at the times you set: every 15, 30 or 60 minutes on the clock, or at a quarter-hour time on chosen days of the week. The Scheduler button at the right end of the tab bar opens its pane beside the terminal, where + adds a task and Edit… changes or deletes one, each in a window of its own, a task's switch turns it on and off, and Run Now runs it at once.

## Runs

A run opens as a tab of the Scheduler workspace, which Nikol makes for the first run, without leaving the tab you are in. Nikol writes the prompt and a start script to `~/Library/Application Support/nikol/scheduler/<task>/` and types the script's path into the new tab's shell behind a space, as it does for workers, so that fish, and zsh and bash when set to, leave the line out of their history. The agent runs with no flags added: a run has the rights the same command would have if you typed it. Settings > Orchestration shows the command each agent runs.

A run has ended once its agent exits and the shell is back. When a task's time comes and its last run is still working or waiting for you, or has not reported its state yet, that time is skipped; when the last run has stopped (done, idle or error), Nikol ends its agent with SIGTERM, leaving the tab and what it printed, and starts the next run. A stopped run whose tab is on screen is left running and that time is skipped, so that you can go on talking with its agent; to keep one for longer, switch its task off. The last five ended runs of each task stay as tabs; older ones close. The pane lists each task's runs, and a click on one shows its tab. The Scheduler's button shows a dot while a run waits for you.

Tasks run only while Nikol is open, also when Keep programs running after Quit is on: the Scheduler workspace is not saved, and its runs end when Nikol quits. Times missed while Nikol is closed or the Mac sleeps are dropped. Closing the last workspace of your own quits Nikol even while the Scheduler workspace is open.

## History

Save scheduled runs' history in Settings > Orchestration is off by default. While it is off, a Claude Code run keeps no conversation or prompt history and is not in `/resume`; a Codex run keeps no prompt history, but Codex has no way to keep its session off disk, so it stays in `codex resume`.

## The task file

Tasks are kept in `scheduled-tasks.json` next to `settings.json` (`~/.config/nikol/`, or `$XDG_CONFIG_HOME/nikol/`), which the pane writes through a link, so that it can live in a dotfiles repository. You can also edit it by hand; Nikol reads it again when it changes. A task that comes into the file this way, such as one synced from another Mac, runs on its schedule like one added in the pane, unless `enabled` is `false`.

```json
{
  "tasks": [
    { "name": "review", "prompt": "Review the open pull requests.", "folder": "~/src/app", "agent": "claude", "schedule": { "at": "09:30", "days": ["mon", "tue", "wed", "thu", "fri"] } },
    { "name": "triage", "enabled": false, "prompt": "Triage new issues.", "folder": "~/src/app", "agent": "codex", "schedule": { "every": 30 } }
  ]
}
```

- `name`: 1 to 26 characters of `a-z`, `0-9`, `-` and `_`, unique.
- `prompt`: the text the agent starts with; not empty, and not starting with `-`.
- `folder`: where the agent runs, starting with `/` or `~/`.
- `agent`: `claude` or `codex`; `claude` when left out.
- `enabled`: `false` keeps the task from running on its schedule; Run Now still runs it.
- `schedule`: `{ "every": 15 }`, `30` or `60`, or `{ "at": "HH:MM" }` on a quarter hour, with `days` listing some of `mon` to `sun` (every day when left out).

A task the pane cannot read is listed with why at the top of the pane and does not run; the others do. A file that is not JSON or has no `tasks` list stops every task, and the pane does not write over it until you fix it.
