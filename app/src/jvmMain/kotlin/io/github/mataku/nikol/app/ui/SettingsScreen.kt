package io.github.mataku.nikol.app.ui

import io.github.mataku.nikol.app.control.RoleList
import io.github.mataku.nikol.ui.core.Corners
import io.github.mataku.nikol.ui.core.Spacing
import io.github.mataku.nikol.ui.core.mac.macClickable
import androidx.compose.foundation.LocalContextMenuRepresentation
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.border
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.key
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.app.input.KeyMap
import io.github.mataku.nikol.app.delegation.agentsWith
import io.github.mataku.nikol.settings.core.Settings
import io.github.mataku.nikol.settings.core.SettingsLoad
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.app.state.SettingsPage
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.ui.core.mac.LocalMacColors
import io.github.mataku.nikol.ui.core.mac.MacPopup
import io.github.mataku.nikol.ui.core.mac.popupSurface
import io.github.mataku.nikol.ui.core.mac.MacColors
import io.github.mataku.nikol.ui.core.mac.MacContextMenuRepresentation
import io.github.mataku.nikol.ui.core.mac.MacPushButton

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
  appearance: AppearanceInputs = AppearanceInputs(),
  notifications: NotificationInputs = NotificationInputs(),
  orchestration: OrchestrationInputs = OrchestrationInputs(),
  initialPane: SettingsPage = SettingsPage.GENERAL,
  openRequest: Int = 0,
  onOpenLink: (String) -> Unit = {},
  actionsFolder: ShownFolder = ShownFolder(),
) {
  val colors = remember(theme) { MacColors.from(theme) }
  var pane by remember(initialPane, openRequest) { mutableStateOf(initialPane) }
  val scope = rememberCoroutineScope()
  val roles = remember(orchestration.roleEditor) { orchestration.roleEditor?.let { RoleList(it, scope) } }
  val contextMenu = remember(colors) { MacContextMenuRepresentation(colors) }
  CompositionLocalProvider(LocalMacColors provides colors, LocalContextMenuRepresentation provides contextMenu) {
    Box(modifier) {
    Row(Modifier.fillMaxSize().background(colors.background)) {
      PaneList(pane) { pane = it }
      key(pane) {
    Column(
      Modifier
        .weight(1f)
        .fillMaxHeight()
        .verticalScroll(rememberScrollState())
        .padding(start = Spacing.xxl, end = Spacing.xxl, top = Spacing.m, bottom = Spacing.grid(7)),
      verticalArrangement = Arrangement.spacedBy(Spacing.xxl),
    ) {
      loadWarning(load)?.let { LoadBanner(it, onReveal) }
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        BasicText(pane.title, style = TextStyle(color = colors.text, fontSize = 26.sp, fontWeight = FontWeight.Bold))
        if (pane == SettingsPage.ORCHESTRATION) HelpButton(ORCHESTRATION_HELP, ORCHESTRATION_DOCS_URL, onOpenLink)
      }
      when (pane) {
        SettingsPage.GENERAL -> GeneralPane(settings, families, usedFamily, settingsPath, onCommand, onReveal)
        SettingsPage.APPEARANCE -> AppearancePane(settings, appearance, onCommand)
        SettingsPage.NOTIFICATIONS -> NotificationsPane(settings, notifications, onCommand)
        SettingsPage.KEYBOARD -> {
          Section("Actions") { ActionRows(actionsFolder) }
          Section(null) { ShortcutRows(keys, onCommand) }
        }
        SettingsPage.ORCHESTRATION -> AgentPane(settings, orchestration, roles, onCommand)
      }
    }
      }
    }
    val agentNames = remember(settings.agents) { agentsWith(settings.agents).keys.sorted() }
    roles?.let { RoleSheet(it, agentNames) }
    roles?.let { TemplateSetSheet(it) }
    }
  }
}

internal val SettingsPage.title: String
  get() = when (this) {
    SettingsPage.GENERAL -> "General"
    SettingsPage.APPEARANCE -> "Appearance"
    SettingsPage.NOTIFICATIONS -> "Notifications"
    SettingsPage.KEYBOARD -> "Keyboard"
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
      Row(
        Modifier
          .testTag("settings-pane-${pane.name.lowercase()}")
          .fillMaxWidth()
          .height(PANE_ROW_HEIGHT)
          .clip(Corners.controlShape)
          .background(if (isSelected) colors.rowFill else Color.Transparent)
          .macClickable { onSelect(pane) }
          .padding(horizontal = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
      ) {
        val foreground = if (isSelected) colors.onRowFill else colors.text
        SettingsPageIcon(pane, foreground)
        BasicText(
          pane.title,
          style = TextStyle(color = foreground, fontSize = 13.sp),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

private val PANE_LIST_WIDTH = 180.dp
private val PANE_ROW_HEIGHT = Spacing.grid(8)

const val ORCHESTRATION_DOCS_URL = "https://github.com/mataku/nikol/blob/develop/docs/orchestration.md"

private const val ORCHESTRATION_HELP =
  "Orchestrate with Agents, in the + menu, starts an agent you talk to. It hands tasks to other agents, the workers, picking each by its role, " +
    "and tells you what they reported. Workers are listed under it in the sidebar; click one to see its terminal."

@Composable
private fun HelpButton(text: String, url: String, onOpenLink: (String) -> Unit) {
  val colors = LocalMacColors.current
  var open by remember { mutableStateOf(false) }
  Box {
    BasicText(
      "?",
      style = TextStyle(color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
      modifier = Modifier
        .testTag("settings-help")
        .size(Spacing.l + Spacing.xs)
        .clip(CircleShape)
        .border(0.5.dp, colors.border, CircleShape)
        .macClickable { open = true }
        .wrapContentSize(Alignment.Center),
    )
    if (open) {
      MacPopup(onDismiss = { open = false }) {
        Column(
          Modifier
            .width(320.dp)
            .popupSurface(colors)
            .padding(Spacing.m),
          verticalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
          BasicText(text, style = TextStyle(color = colors.text, fontSize = 13.sp))
          MacPushButton("Learn More…", {
            open = false
            onOpenLink(url)
          }, Modifier.testTag("settings-help-more"))
        }
      }
    }
  }
}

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
    horizontalArrangement = Arrangement.spacedBy(Spacing.s),
  ) {
    BasicText(message, style = TextStyle(color = colors.text, fontSize = 13.sp), modifier = Modifier.weight(1f))
    MacPushButton("Show in Finder", onReveal)
  }
}
