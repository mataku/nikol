package io.github.mataku.nikol.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.key
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.input.KeyAction
import io.github.mataku.nikol.input.KeyMap
import io.github.mataku.nikol.input.Recorded
import io.github.mataku.nikol.input.recordKey
import io.github.mataku.nikol.notice.NoticeKind
import io.github.mataku.nikol.settings.FONT_SIZES
import io.github.mataku.nikol.settings.INTERFACE_FONT_SIZES
import io.github.mataku.nikol.settings.NoticeSettings
import io.github.mataku.nikol.sound.SoundChoices
import io.github.mataku.nikol.sound.label
import io.github.mataku.nikol.ui.mac.SoundPicker
import io.github.mataku.nikol.ui.mac.ChoicePicker
import io.github.mataku.nikol.run.WorkerPermission
import io.github.mataku.nikol.run.workerPermission
import io.github.mataku.nikol.run.agentsWith
import io.github.mataku.nikol.control.RunFolders
import java.util.Locale
import io.github.mataku.nikol.settings.Settings
import io.github.mataku.nikol.settings.SettingsLoad
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.state.SettingsPage
import androidx.compose.ui.text.font.FontFamily
import io.github.mataku.nikol.state.workerLines
import io.github.mataku.nikol.state.workerPromptLines
import io.github.mataku.nikol.state.orchestratorLines
import io.github.mataku.nikol.terminal.Theme
import io.github.mataku.nikol.terminal.ThemeProblem
import io.github.mataku.nikol.ui.mac.ThemePicker
import io.github.mataku.nikol.ui.mac.FontFamilyPicker
import io.github.mataku.nikol.ui.mac.LocalMacColors
import io.github.mataku.nikol.ui.mac.MacColors
import io.github.mataku.nikol.ui.mac.MacPushButton
import io.github.mataku.nikol.ui.mac.MacShortcutRecorder
import io.github.mataku.nikol.ui.mac.MacSlider
import io.github.mataku.nikol.ui.mac.MacSwitch

@Composable
fun SettingsScreen(
  settings: Settings,
  load: SettingsLoad,
  families: List<String>?,
  usedFamily: String,
  settingsPath: String,
  theme: Theme,
  onCommand: (Command) -> Unit,
  onReveal: () -> Unit,
  modifier: Modifier = Modifier,
  keys: KeyMap = KeyMap.DEFAULT,
  sounds: SoundChoices? = null,
  soundFolder: String = "",
  onRevealSounds: () -> Unit = {},
  interfaceFamilies: List<String>? = null,
  usedInterfaceFamily: String? = null,
  themeFiles: List<String>? = null,
  themeProblem: ThemeProblem? = null,
  themeFolder: String = "",
  onRevealThemes: () -> Unit = {},
  rolesFolder: String = "",
  orchestratorFolder: String = "",
  onRevealRoles: () -> Unit = {},
  roleEditor: RoleEditor? = null,
  runsFolder: String = "",
  runUsage: RunFolders.Usage? = null,
  onCleanRuns: () -> Unit = {},
  initialPane: SettingsPage = SettingsPage.GENERAL,
  openRequest: Int = 0,
) {
  val colors = remember(theme) { MacColors.from(theme) }
  var pane by remember(initialPane, openRequest) { mutableStateOf(initialPane) }
  val scope = rememberCoroutineScope()
  val roles = remember(roleEditor) { roleEditor?.let { RoleList(it, scope) } }
  CompositionLocalProvider(LocalMacColors provides colors) {
    Row(modifier.background(colors.background)) {
      PaneList(pane) { pane = it }
      key(pane) {
    Column(
      Modifier
        .weight(1f)
        .fillMaxHeight()
        .verticalScroll(rememberScrollState())
        .padding(start = 32.dp, end = 32.dp, top = 12.dp, bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(28.dp),
    ) {
      loadWarning(load)?.let { LoadBanner(it, onReveal) }
      BasicText(pane.title, style = TextStyle(color = colors.text, fontSize = 26.sp, fontWeight = FontWeight.Bold))
      if (pane == SettingsPage.ORCHESTRATION) {
        AgentPane(settings, rolesFolder, orchestratorFolder, roles, runsFolder, runUsage, onCommand, onRevealRoles, onCleanRuns)
        return@Column
      }
      Section("Terminal") {
        val requested = settings.fontFamily
        val missing = requested != null && !requested.equals(usedFamily, ignoreCase = true)
        SettingRow(
          "Font",
          if (missing) "$requested is not installed; using $usedFamily." else "Font used in the terminal",
          descriptionColor = if (missing) colors.warning else colors.mutedText,
        ) {
          FontFamilyPicker(requested, families, "Default ($DEFAULT_FONT_FAMILY)", onSelect = { onCommand(Command.SetFontFamily(it)) })
        }
        SettingRow("Font size") {
          FontSizeSlider(settings.fontSize, FONT_SIZES, "font-size") { onCommand(Command.SetFontSize(it)) }
        }
      }
      Section("Appearance") { ThemeRows(settings.theme, themeFiles, themeProblem, themeFolder, onCommand, onRevealThemes) }
      Section("Interface") {
        val requested = settings.interfaceFontFamily
        val missing = requested != null && !requested.equals(usedInterfaceFamily, ignoreCase = true)
        SettingRow(
          "Font",
          if (missing) "$requested is not installed; using $BUNDLED_INTERFACE_FONT." else "Font used in the sidebar, tabs, mod panels and notices",
          descriptionColor = if (missing) colors.warning else colors.mutedText,
        ) {
          FontFamilyPicker(
            requested,
            interfaceFamilies,
            "Default ($BUNDLED_INTERFACE_FONT)",
            onSelect = { onCommand(Command.SetInterfaceFontFamily(it)) },
            tag = "interface-font-picker",
          )
        }
        SettingRow("Font size") {
          FontSizeSlider(settings.interfaceFontSize, INTERFACE_FONT_SIZES, "interface-font-size") { onCommand(Command.SetInterfaceFontSize(it)) }
        }
      }
      Section("Selection") {
        SettingRow("Copy on select", "Copy selected text to the clipboard automatically") {
          MacSwitch(settings.copyOnSelect, { onCommand(Command.SetCopyOnSelect(it)) }, Modifier.testTag("copy-on-select"))
        }
      }
      Section("Startup") {
        SettingRow("Restore workspaces on launch", "Reopen workspaces and tabs, and resume Claude Code and Codex sessions") {
          MacSwitch(settings.restoreWorkspaces, { onCommand(Command.SetRestoreWorkspaces(it)) }, Modifier.testTag("restore-workspaces"))
        }
      }
      Section("Notifications") { NoticeRows(settings.notices, sounds, soundFolder, onCommand, onRevealSounds) }
      Section("Keyboard Shortcuts") { ShortcutRows(keys, onCommand) }
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        BasicText(
          "Settings are stored in $settingsPath",
          style = TextStyle(color = colors.mutedText, fontSize = 12.sp),
          maxLines = 1,
          overflow = TextOverflow.MiddleEllipsis,
          modifier = Modifier.weight(1f),
        )
        MacPushButton("Show in Finder", onReveal, Modifier.testTag("reveal-settings"))
      }
    }
      }
    }
  }
}

private val SettingsPage.title: String
  get() = when (this) {
    SettingsPage.GENERAL -> "General"
    SettingsPage.ORCHESTRATION -> "Orchestration"
  }

@Composable
private fun PaneList(selected: SettingsPage, onSelect: (SettingsPage) -> Unit) {
  val colors = LocalMacColors.current
  Column(
    Modifier.width(PANE_LIST_WIDTH).fillMaxHeight().background(colors.text.copy(alpha = 0.04f)).padding(horizontal = Spacing.s, vertical = Spacing.m),
    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
  ) {
    for (pane in SettingsPage.entries) {
      val isSelected = pane == selected
      BasicText(
        pane.title,
        style = TextStyle(color = if (isSelected) Color.White else colors.text, fontSize = 13.sp),
        modifier = Modifier
          .testTag("settings-pane-${pane.name.lowercase()}")
          .fillMaxWidth()
          .clip(Corners.controlShape)
          .background(if (isSelected) colors.accent else Color.Transparent)
          .clickable { onSelect(pane) }
          .padding(horizontal = Spacing.s, vertical = Spacing.xs),
      )
    }
  }
}

private val PANE_LIST_WIDTH = 160.dp

private fun loadWarning(load: SettingsLoad): String? = when (load) {
  SettingsLoad.OK -> null
  SettingsLoad.PARTIAL -> "Some values in settings.json could not be used and were reset to their defaults. The file is kept as settings.json.bak when settings are next saved."
  SettingsLoad.UNREADABLE -> "settings.json could not be read, so the defaults are in use and changes are not saved."
}

@Composable
private fun LoadBanner(message: String, onReveal: () -> Unit) {
  val colors = LocalMacColors.current
  Row(
    Modifier.fillMaxWidth().background(colors.warning.copy(alpha = 0.15f), Corners.controlShape).padding(Spacing.m),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    BasicText(message, style = TextStyle(color = colors.text, fontSize = 13.sp), modifier = Modifier.weight(1f))
    MacPushButton("Show in Finder", onReveal)
  }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
  Column(verticalArrangement = Arrangement.spacedBy(Spacing.l)) {
    BasicText(title, style = TextStyle(color = LocalMacColors.current.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold))
    content()
  }
}

@Composable
private fun SettingRow(
  label: String,
  description: String? = null,
  descriptionColor: Color = LocalMacColors.current.mutedText,
  control: @Composable () -> Unit,
) {
  val colors = LocalMacColors.current
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
      BasicText(label, style = TextStyle(color = colors.text, fontSize = 13.sp))
      if (description != null) BasicText(description, style = TextStyle(color = descriptionColor, fontSize = 12.sp))
    }
    control()
  }
}

@Composable
private fun NoticeRows(
  notices: NoticeSettings,
  sounds: SoundChoices?,
  soundFolder: String,
  onCommand: (Command) -> Unit,
  onRevealSounds: () -> Unit,
) {
  val colors = LocalMacColors.current
  for (kind in listOf(NoticeKind.DONE, NoticeKind.ERROR, NoticeKind.BLOCKED)) {
    val setting = notices[kind]
    val missing = setting.sound?.takeIf { sounds != null && !sounds.has(it) }
    SettingRow(
      noticeLabel(kind),
      if (missing != null) "${missing.label} is not available; no sound plays." else "Show a notice in the window and play a sound",
      descriptionColor = if (missing != null) colors.warning else colors.mutedText,
    ) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SoundPicker(setting.sound, sounds, kind.name, setting.enabled, { onCommand(Command.SetNoticeSound(kind, it)) })
        MacSwitch(setting.enabled, { onCommand(Command.SetNotice(kind, it)) }, Modifier.testTag("notice-${kind.name}"))
      }
    }
  }
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    val extensions = sounds?.extensions.orEmpty()
    BasicText(
      "Add your own sounds${if (extensions.isEmpty()) "" else " (${extensions.joinToString(", ")})"} to $soundFolder",
      style = TextStyle(color = colors.mutedText, fontSize = 12.sp),
      maxLines = 1,
      overflow = TextOverflow.MiddleEllipsis,
      modifier = Modifier.weight(1f),
    )
    MacPushButton("Show in Finder", onRevealSounds, Modifier.testTag("reveal-sounds"))
  }
}

// What nikol runs is told in full, since nikol starts the user's own agents on their login; it comes last, after the parts the user decides,
// since the lines read only once the roles and workers above are known.
@Composable
private fun AgentPane(
  settings: Settings,
  rolesFolder: String,
  orchestratorFolder: String,
  roles: RoleList?,
  runsFolder: String,
  runUsage: RunFolders.Usage?,
  onCommand: (Command) -> Unit,
  onRevealRoles: () -> Unit,
  onCleanRuns: () -> Unit,
) {
  val colors = LocalMacColors.current
  val label = TextStyle(color = colors.text, fontSize = 13.sp)
  val note = TextStyle(color = colors.mutedText, fontSize = 12.sp)
  val code = note.copy(fontFamily = FontFamily.Monospace)
  Section("How it works") {
    BasicText(
      "Orchestrate with Agents, in the + menu, starts the agent you talk to. It hands tasks to other agents, the workers, " +
        "and picks one by its role: a md file that names the agent and says what the role is for. " +
        "Workers are listed under the agent that started them in the sidebar; click one to see its terminal. " +
        "What nikol runs, at the bottom, shows every command nikol types and every argument it adds.",
      style = label,
    )
    BasicText(
      "Agents reach nikol through the nikol command. Link it to the one inside the app, as make install does " +
        "(~/.local/bin/nikol to /Applications/nikol.app/Contents/app/resources/nikol), so that it is updated with the app.",
      style = note,
    )
  }
  Section("Roles") {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      BasicText(
        "Roles, one md file each, and orchestrator.md for the agent you talk to: $rolesFolder",
        style = note,
        maxLines = 1,
        overflow = TextOverflow.MiddleEllipsis,
        modifier = Modifier.weight(1f),
      )
      MacPushButton("Show in Finder", onRevealRoles, Modifier.testTag("reveal-roles"))
    }
    if (roles != null) RoleRows(roles, agentsWith(settings.agents).keys.sorted())
  }
  Section("Workers") {
    for ((name, title) in listOf("claude" to "Claude Code workers", "codex" to "Codex workers")) {
      val permission = workerPermission(name, settings.agents, settings.workerPermissions)
      SettingRow(title, permission?.note ?: "Your agents setting replaces $name, so its own arguments decide; nikol adds no permission flags") {
        if (permission != null) {
          ChoicePicker(permission, WorkerPermission.of(name), { it.label }, "permission-$name", { onCommand(Command.SetWorkerPermission(name, it.id)) }, width = 240.dp)
        }
      }
    }
  }
  Section("Run folders") {
    BasicText("Each worker's prompt and report are kept in a folder of its own.", style = note)
    RunFolderRow(runsFolder, runUsage, onCleanRuns)
  }
  Section("What nikol runs") {
    BasicText("Orchestrate with Agents", style = label)
    BasicText(
      "Starts the agent that roles/orchestrator.md names (Claude Code without one), with the model and effort it sets, if any, " +
        "and adds nikol's agent guide and the text of roles/orchestrator.md to the agent's system prompt, " +
        "so that it follows your rules for handing work out from the first task. " +
        "nikol writes prompt.md, and for Codex the same text as a TOML string in instructions.toml, into its own folder, " +
        "and changes nothing in the agent's own settings. Open a new tab after editing the role.",
      style = note,
    )
    orchestratorLines(settings, orchestratorFolder).forEach { BasicText(it, style = code) }
    BasicText("nikol puts this around the task in a worker's prompt:", style = label)
    workerPromptLines().forEach { BasicText(it, style = code) }
    BasicText("Workers started by an agent run with these arguments, added by nikol:", style = label)
    workerLines(settings).forEach { BasicText(it, style = code) }
  }
}

// Shown only with a usage, so that a window opened for a test or before the folder is measured offers no button.
@Composable
private fun RunFolderRow(folder: String, usage: RunFolders.Usage?, onClean: () -> Unit) {
  val colors = LocalMacColors.current
  if (usage == null) return
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    BasicText(
      "Run folders: ${runUsageText(usage)} in $folder; folders older than ${RunFolders.KEEP_DAYS} days go when nikol starts" +
        if (usage.cleanable) "" else ". Another nikol answers nikol agent, so only that one cleans them",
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

@Composable
private fun ThemeRows(
  selected: String?,
  files: List<String>?,
  problem: ThemeProblem?,
  folder: String,
  onCommand: (Command) -> Unit,
  onReveal: () -> Unit,
) {
  val colors = LocalMacColors.current
  val warning = problem?.takeIf { it.name == selected }?.let(::themeWarning)
  SettingRow(
    "Theme",
    warning ?: "Colors of the terminal, sidebar and tabs; System follows the macOS appearance",
    descriptionColor = if (warning != null) colors.warning else colors.mutedText,
  ) {
    ThemePicker(selected, files, onSelect = { onCommand(Command.SetTheme(it)) })
  }
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    BasicText(
      "Add Ghostty themes to $folder",
      style = TextStyle(color = colors.mutedText, fontSize = 12.sp),
      maxLines = 1,
      overflow = TextOverflow.MiddleEllipsis,
      modifier = Modifier.weight(1f),
    )
    MacPushButton("Show in Finder", onReveal, Modifier.testTag("reveal-themes"))
  }
}

private fun themeWarning(problem: ThemeProblem): String = when (problem) {
  is ThemeProblem.Unreadable -> "${problem.name} could not be read, so the default theme is in use."
  is ThemeProblem.BadLines -> {
    val lines = problem.lines
    val shown = lines.take(5).joinToString(", ") + if (lines.size > 5) ", …" else ""
    "${if (lines.size == 1) "Line" else "Lines"} $shown of ${problem.name} could not be used and were skipped."
  }
}

private fun noticeLabel(kind: NoticeKind): String = when (kind) {
  NoticeKind.DONE -> "When an agent finishes"
  NoticeKind.ERROR -> "When an agent fails"
  NoticeKind.BLOCKED -> "When an agent waits for you"
}

@Composable
private fun ShortcutRows(keys: KeyMap, onCommand: (Command) -> Unit) {
  val colors = LocalMacColors.current
  var recording by remember { mutableStateOf<KeyAction?>(null) }
  var notice by remember { mutableStateOf<String?>(null) }
  Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
    for (row in keys.rows) {
      val action = row.action
      val isRecording = recording == action
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
          BasicText(row.description, style = TextStyle(color = colors.text, fontSize = 13.sp))
          val note = if (isRecording) notice else row.problem
          if (note != null) BasicText(note, style = TextStyle(color = colors.warning, fontSize = 12.sp))
        }
        // A key refused in settings.json leaves the shortcut on its default, and the link is the only way to take that entry out.
        if ((row.changed || row.problem != null) && !row.fixed && !isRecording) {
          BasicText(
            if (action is KeyAction.Popup) "Remove" else "Default",
            style = TextStyle(color = colors.accent, fontSize = 12.sp),
            modifier = Modifier.clickable { onCommand(Command.ResetKey(action)) }.testTag("shortcut-reset-${row.description}"),
          )
        }
        MacShortcutRecorder(
          row.label,
          recording = isRecording,
          enabled = !row.fixed,
          onStartRecording = {
            recording = action
            notice = "Type the new key; Esc cancels, Delete removes it"
          },
          onKey = onKey@{ event ->
            val chord = event.chord() ?: return@onKey true
            when (val recorded = recordKey(keys, action, chord)) {
              Recorded.Cancel -> recording = null
              Recorded.Clear -> {
                onCommand(Command.SetKey(action, null))
                recording = null
              }
              is Recorded.Wait -> notice = recorded.reason
              is Recorded.Set -> {
                onCommand(Command.SetKey(action, recorded.chord))
                recording = null
              }
            }
            true
          },
          onCancel = { if (recording == action) recording = null },
          modifier = Modifier.testTag("shortcut-${row.description}"),
        )
      }
    }
  }
}

@Composable
private fun FontSizeSlider(size: Int, range: IntRange, tag: String, onChange: (Int) -> Unit) {
  val colors = LocalMacColors.current
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    BasicText("A", style = TextStyle(color = colors.mutedText, fontSize = 11.sp))
    MacSlider(size, range, onChange, Modifier.testTag("$tag-slider"))
    BasicText("A", style = TextStyle(color = colors.mutedText, fontSize = 17.sp))
    BasicText(
      size.toString(),
      style = TextStyle(color = colors.text, fontSize = 13.sp, textAlign = TextAlign.End),
      modifier = Modifier.width(28.dp).testTag("$tag-value"),
    )
  }
}
