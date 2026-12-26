package io.github.mataku.nikol.app.ui

import io.github.mataku.nikol.app.scheduler.AGENTS
import io.github.mataku.nikol.app.scheduler.TASK_FILE_NAME
import io.github.mataku.nikol.app.scheduler.scheduledLine
import io.github.mataku.nikol.app.settings.defaultConfigDirectory
import io.github.mataku.nikol.app.control.RoleEditor
import io.github.mataku.nikol.app.control.RoleList
import androidx.compose.runtime.Stable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import io.github.mataku.nikol.ui.core.Spacing
import io.github.mataku.nikol.ui.core.mac.GroupDivider
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.settings.core.sound.label
import io.github.mataku.nikol.ui.core.mac.ChoicePicker
import io.github.mataku.nikol.settings.core.delegation.WorkerPermission
import io.github.mataku.nikol.app.delegation.workerPermission
import io.github.mataku.nikol.app.control.RunFolders
import java.util.Locale
import io.github.mataku.nikol.settings.core.IDLE_WORKER_LIMITS
import io.github.mataku.nikol.settings.core.Settings
import io.github.mataku.nikol.app.state.Command
import androidx.compose.ui.text.font.FontFamily
import io.github.mataku.nikol.app.state.workerLines
import io.github.mataku.nikol.app.state.workerPromptLines
import io.github.mataku.nikol.app.state.orchestratorLines
import io.github.mataku.nikol.app.state.projectLines
import io.github.mataku.nikol.app.state.shownProjectPrompt
import io.github.mataku.nikol.ui.core.mac.LocalMacColors
import io.github.mataku.nikol.ui.core.mac.MacPushButton
import io.github.mataku.nikol.ui.core.mac.MacSwitch

// What nikol runs is shown in full, since nikol starts the user's own agents on their login; it comes last, after the parts the user decides,
// since the lines read only once the roles and workers above are known. How it all works is in the help and docs/orchestration.md, not here.
@Composable
internal fun AgentPane(settings: Settings, inputs: OrchestrationInputs, roles: RoleList?, onCommand: (Command) -> Unit) {
  val (rolesFolder, onRevealRoles) = inputs.rolesFolder
  val (runsFolder, runUsage, onCleanRuns) = inputs.runs
  val orchestratorFolder = inputs.orchestratorFolder
  val linkCommand = inputs.linkCommand
  val colors = LocalMacColors.current
  val label = TextStyle(color = colors.text, fontSize = 13.sp)
  val note = TextStyle(color = colors.mutedText, fontSize = 12.sp)
  val code = note.copy(fontFamily = FontFamily.Monospace)
  Section("Setup") {
    BasicText("Agents reach Nikol through the nikol command. Link it to the one inside the app, as make install does:", style = label)
    if (linkCommand == null) {
      BasicText("Open Nikol from its app in Applications to see the command for it.", style = note)
    } else {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
        BasicText(linkCommand, style = code, modifier = Modifier.weight(1f))
        MacPushButton("Copy", { copyText(linkCommand) }, Modifier.testTag("copy-link-command"))
      }
    }
    BasicText("~/.local/bin must be on your PATH. Nikol does not change your shell's settings, so add it there if it is not.", style = note)
  }
  if (roles != null) {
    Section("Agent you talk to", grouped = false) { OrchestratorGroup(roles) }
    Section("Worker roles", grouped = false) {
      WorkerRoleGroup(roles, onRevealRoles)
      BasicText("Roles are md files in $rolesFolder", style = note, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
    }
  }
  Section("Worker permissions") {
    listOf("claude" to "Claude Code workers", "codex" to "Codex workers").forEachIndexed { index, (name, title) ->
      if (index > 0) GroupDivider()
      val permission = workerPermission(name, settings.agents, settings.workerPermissions)
      SettingRow(title, permission?.note ?: "Your agents setting replaces $name, so its own arguments decide; Nikol adds no permission flags") {
        if (permission != null) {
          ChoicePicker(permission, WorkerPermission.of(name), { it.label }, "permission-$name", { onCommand(Command.SetWorkerPermission(name, it.id)) }, width = 240.dp)
        }
      }
    }
  }
  Section("Idle workers") {
    SettingRow("Keep at most", IDLE_WORKERS_NOTE) {
      ChoicePicker(
        settings.workers.idleLimit,
        IDLE_WORKER_LIMITS,
        { it?.toString() ?: "No limit" },
        "idle-worker-limit",
        { onCommand(Command.SetIdleWorkerLimit(it)) },
      )
    }
  }
  Section("Worker history") {
    SettingRow("Save workers' history", WORKER_HISTORY_NOTE) {
      MacSwitch(settings.workers.saveHistory, { onCommand(Command.SetSaveWorkerHistory(it)) }, Modifier.testTag("worker-history"))
    }
  }
  BasicText(SHELL_HISTORY_NOTE, style = note)
  Section("Scheduler") {
    SettingRow("Save scheduled runs' history", SCHEDULER_HISTORY_NOTE) {
      MacSwitch(settings.scheduler.saveHistory, { onCommand(Command.SetSaveSchedulerHistory(it)) }, Modifier.testTag("scheduler-history"))
    }
  }
  BasicText(schedulerNote(settings), style = note)
  Section("Notices") {
    SettingRow("When a worker finishes", "Show a notice in the window; no sound plays, since the agent you talk to reports the result") {
      MacSwitch(settings.notices.workerDone, { onCommand(Command.SetWorkerDoneNotice(it)) }, Modifier.testTag("notice-worker-done"))
    }
  }
  Section("Run folders") { RunFolderRow(runsFolder, runUsage, onCleanRuns) }
  Section("What Nikol runs") {
    BasicText("Orchestrate with Agents", style = label)
    orchestratorLines(settings, orchestratorFolder).forEach { BasicText(it, style = code) }
    GroupDivider()
    BasicText("A project's orchestrator", style = label)
    projectLines("${inputs.projectsFolder}/<project>").forEach { BasicText(it, style = code) }
    BasicText("What Nikol adds to its system prompt, after the agent guide and project.md or orchestrator.md", style = label)
    BasicText(shownProjectPrompt("${inputs.projectsFolder}/<project>/state"), style = code)
    BasicText("Projects are kept in ${inputs.projectsFolder}. An orchestrator is told to write only in its project's state folder.", style = note)
    GroupDivider()
    BasicText("Around the task in a worker's prompt", style = label)
    workerPromptLines().forEach { BasicText(it, style = code) }
    GroupDivider()
    BasicText("What Nikol adds to a worker's command", style = label)
    workerLines(settings).forEach { BasicText(it, style = code) }
  }
}

// Shown only with a usage, so that a window opened for a test or before the folder is measured offers no button.
@Composable
private fun RunFolderRow(folder: String, usage: RunFolders.Usage?, onClean: () -> Unit) {
  val colors = LocalMacColors.current
  if (usage == null) return
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
    BasicText(
      "Run folders: ${runUsageText(usage)} in $folder; folders older than ${RunFolders.KEEP_DAYS} days go when Nikol starts" +
        if (usage.cleanable) "" else ". Another Nikol answers nikol agent, so only that one cleans them",
      style = TextStyle(color = colors.mutedText, fontSize = 12.sp),
      modifier = Modifier.weight(1f).testTag("run-usage"),
    )
    if (usage.cleanable) MacPushButton("Clean Now", onClean, Modifier.testTag("clean-runs"))
  }
}

internal fun runUsageText(usage: RunFolders.Usage): String {
  val size = when {
    usage.bytes < 1024 -> "${usage.bytes} B"
    usage.bytes < 1024 * 1024 -> "${usage.bytes / 1024} KB"
    else -> "${String.format(Locale.ROOT, "%.1f", usage.bytes / (1024.0 * 1024.0))} MB"
  }
  return "${usage.folders} ${if (usage.folders == 1) "folder" else "folders"}, $size"
}

private fun copyText(text: String) {
  java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(java.awt.datatransfer.StringSelection(text), null)
}

const val WORKER_HISTORY_NOTE =
  "When off, Claude Code workers keep no conversation or prompt history: they are not in /resume, and they do not come back after Nikol restarts. " +
    "Codex workers keep no prompt history, but Codex has no way to keep its sessions off disk, so they stay in codex resume and come back after a restart."

const val SCHEDULER_HISTORY_NOTE =
  "Scheduled runs start from the Scheduler button in the tab bar. When off, a Claude Code run keeps no conversation or prompt history and is not in /resume; " +
    "a Codex run keeps no prompt history, but its session stays in codex resume."

private fun schedulerNote(settings: Settings): String =
  "Tasks are read from and saved to ${defaultConfigDirectory().resolve(TASK_FILE_NAME)}. A run types the path of a script in Nikol's folder into a new tab of the " +
    "Scheduler workspace, behind a space as for workers; the script runs: ${AGENTS.joinToString("; ") { settings.scheduledLine(it) }}"

const val SHELL_HISTORY_NOTE =
  "The line that starts a worker begins with a space, so fish leaves it out of its history; zsh and bash do so only when set to " +
    "(HIST_IGNORE_SPACE, HISTCONTROL=ignorespace). Nikol does not change your shell's settings."

const val IDLE_WORKERS_NOTE =
  "A worker is idle when it has given its report, or its agent exited, and waits for more instructions. For each agent you talk to, " +
    "when one more of its workers becomes idle, the idle one that worked longest ago closes; the agent can still read its report. " +
    "The agent you talk to also closes workers it will not reuse."

/** The run folders' path, how much they hold, and what cleans them. */
@Stable
data class RunsInputs(val folder: String = "", val usage: RunFolders.Usage? = null, val onClean: () -> Unit = {})

/**
 * What the Orchestration page shows besides the settings: the roles' folder, the orchestrator's folder, what edits roles, the run folders,
 * the command that links `nikol` onto PATH, and the folder that holds the projects.
 */
@Stable
data class OrchestrationInputs(
  val rolesFolder: ShownFolder = ShownFolder(),
  val orchestratorFolder: String = "",
  val roleEditor: RoleEditor? = null,
  val runs: RunsInputs = RunsInputs(),
  val linkCommand: String? = null,
  val projectsFolder: String = "",
)
