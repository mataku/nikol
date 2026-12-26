package io.github.mataku.nikol.app.ui

import io.github.mataku.nikol.lens.runtime.LensCopy
import androidx.compose.runtime.Stable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.settings.core.Settings
import io.github.mataku.nikol.settings.core.SidebarLayout
import io.github.mataku.nikol.settings.core.WorkspaceOrder
import io.github.mataku.nikol.ui.core.BUNDLED_INTERFACE_FONT
import io.github.mataku.nikol.ui.core.Spacing
import io.github.mataku.nikol.ui.core.interfaceFontFamily
import io.github.mataku.nikol.ui.core.mac.ChoicePicker
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.settings.core.terminal.ThemeProblem
import io.github.mataku.nikol.ui.core.mac.ThemePicker
import io.github.mataku.nikol.ui.core.mac.FontFamilyPicker
import io.github.mataku.nikol.ui.core.mac.LocalMacColors
import io.github.mataku.nikol.ui.core.mac.MacPushButton

@Composable
internal fun ThemeRows(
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
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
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

@Composable
internal fun InterfaceRows(
  settings: Settings,
  interfaceFamilies: List<String>?,
  usedInterfaceFamily: String?,
  iconFolder: String,
  onCommand: (Command) -> Unit,
  onRevealIcons: () -> Unit,
  sidebarOverride: SidebarOverride? = null,
) {
  val colors = LocalMacColors.current
  val requested = settings.interfaceFontFamily
  val missing = requested != null && !requested.equals(usedInterfaceFamily, ignoreCase = true)
  SettingRow(
    "Font",
    if (missing) "$requested is not installed; using $BUNDLED_INTERFACE_FONT." else "Font used in the sidebar, tabs, lens panels and notices",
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
  SettingRow("Letter spacing", "Space between letters, as a percentage of the font size") {
    LetterSpacingSlider(settings.interfaceLetterSpacing) { onCommand(Command.SetInterfaceLetterSpacing(it)) }
  }
  SettingRow("Sidebar", SIDEBAR_LAYOUT_NOTE + sidebarOverride?.let { " Set by ${it.lensName}." }.orEmpty()) {
    ChoicePicker(
      sidebarOverride?.layout ?: settings.sidebar.layout,
      SidebarLayout.entries,
      ::sidebarLayoutLabel,
      "sidebar-layout",
      { onCommand(Command.SetSidebarLayout(it)) },
      width = 220.dp,
      enabled = sidebarOverride == null,
    )
  }
  SettingRow("Workspace order", "Drag workspaces into place, or show the one updated last first, when you type in it or an agent in it stops; ⌘1 to ⌘9 and the Workspace menu follow the same order, and so do the agents of each workspace in the sidebar") {
    ChoicePicker(settings.workspaceOrder, WorkspaceOrder.entries, ::workspaceOrderLabel, "workspace-order", { onCommand(Command.SetWorkspaceOrder(it)) }, width = 220.dp)
  }
  AgentIconRow(iconFolder, onRevealIcons)
}

private fun workspaceOrderLabel(order: WorkspaceOrder): String = when (order) {
  WorkspaceOrder.MANUAL -> "Manual"
  WorkspaceOrder.RECENT -> "Last updated first"
}

const val SIDEBAR_LAYOUT_NOTE =
  "Agents in a list of their own below the workspaces, or under the workspace they run in. A sidebar lens that sets its layout in its manifest overrides this."

/** The layout the running sidebar lens's manifest sets in place of the settings', and the lens's name. */
data class SidebarOverride(val layout: SidebarLayout, val lensName: String)

private fun sidebarLayoutLabel(layout: SidebarLayout): String = when (layout) {
  SidebarLayout.SPLIT -> "Workspaces and agents apart"
  SidebarLayout.NESTED -> "Agents under workspaces"
}

@Composable
private fun AgentIconRow(iconFolder: String, onRevealIcons: () -> Unit) {
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
    BasicText(
      "Replace the agent icons with claude-code.svg or codex.svg (or -dark.svg, -light.svg for one theme) in $iconFolder; read at launch and when Settings opens or closes",
      style = TextStyle(color = LocalMacColors.current.mutedText, fontSize = 12.sp),
      modifier = Modifier.weight(1f),
    )
    MacPushButton("Show in Finder", onRevealIcons, Modifier.testTag("reveal-icons"))
  }
}

/** What the Appearance page shows besides the settings: the font families found, the theme files and their problem, and the folders of themes and icons. */
@Stable
data class AppearanceInputs(
  val interfaceFamilies: List<String>? = null,
  val usedInterfaceFamily: String? = null,
  val themeFiles: List<String>? = null,
  val themeProblem: ThemeProblem? = null,
  val themeFolder: ShownFolder = ShownFolder(),
  val iconFolder: ShownFolder = ShownFolder(),
  val sidebarOverride: SidebarOverride? = null,
  val ownLenses: OwnLenses = OwnLenses(),
)

/**
 * Nikol's own header, footer, sidebar and projects lenses as the Appearance page shows them: the lenses [folder], what it already holds under their names in [copies], null until read,
 * and why the last export failed in [problem].
 */
@Stable
data class OwnLenses(
  val folder: String = "",
  val copies: Map<String, LensCopy>? = null,
  val problem: String? = null,
  val onExport: (String) -> Unit = {},
  val onReveal: (String) -> Unit = {},
)

private val OWN_LENSES = listOf("header" to "Header", "footer" to "Footer", "sidebar" to "Sidebar", "projects" to "List of projects")

@Composable
private fun OwnLensRows(lenses: OwnLenses) {
  val colors = LocalMacColors.current
  BasicText(
    "Nikol draws these with lenses. Export copies one to ${lenses.folder} for you to change, the size of each text included. " +
      "Nikol then runs your copy, unless another lens of yours already takes its place, and its updates no longer reach it; delete the copy to go back to Nikol's own.",
    style = TextStyle(color = colors.mutedText, fontSize = 12.sp),
  )
  lenses.problem?.let { BasicText("Not exported: $it", style = TextStyle(color = colors.warning, fontSize = 12.sp), modifier = Modifier.testTag("own-lens-problem")) }
  for ((id, label) in OWN_LENSES) {
    val copy = lenses.copies?.get(id)
    // Says what the lenses folder holds, not which lens runs: a lens in a folder of another name can take the same place.
    val description = when (copy) {
      LensCopy.FOLDER -> "Your copy is in ${lenses.folder}/$id"
      LensCopy.NOT_A_FOLDER -> "${lenses.folder}/$id is not a folder, so Nikol cannot export there"
      null -> "Not exported"
    }
    SettingRow(label, description) {
      when {
        lenses.copies == null -> Unit
        copy == null -> MacPushButton("Export", { lenses.onExport(id) }, Modifier.testTag("export-lens-$id"))
        else -> MacPushButton("Show in Finder", { lenses.onReveal(id) }, Modifier.testTag("reveal-lens-$id"))
      }
    }
  }
}

@Composable
internal fun AppearancePane(settings: Settings, inputs: AppearanceInputs, onCommand: (Command) -> Unit) {
  Section("Theme") { ThemeRows(settings.theme, inputs.themeFiles, inputs.themeProblem, inputs.themeFolder.path, onCommand, inputs.themeFolder.onReveal) }
  Section("Interface") { InterfaceRows(settings, inputs.interfaceFamilies, inputs.usedInterfaceFamily, inputs.iconFolder.path, onCommand, inputs.iconFolder.onReveal, inputs.sidebarOverride) }
  Section("Header, Footer, Sidebar and Projects") { OwnLensRows(inputs.ownLenses) }
}
