package io.github.mataku.nikol.ui

import io.github.mataku.nikol.ui.mac.AppMenuBar
import io.github.mataku.nikol.control.RoleEditor
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.rememberWindowState
import io.github.mataku.nikol.settings.Settings
import io.github.mataku.nikol.settings.SettingsLoad
import io.github.mataku.nikol.settings.ThemeFolder
import io.github.mataku.nikol.terminal.ThemeProblem
import io.github.mataku.nikol.sound.SoundChoices
import io.github.mataku.nikol.sound.Sounds
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.state.SettingsPage
import io.github.mataku.nikol.ui.mac.openLink
import io.github.mataku.nikol.terminal.Theme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import io.github.mataku.nikol.input.KeyMap
import java.awt.Desktop
import java.io.IOException
import io.github.mataku.nikol.control.RoleFiles
import io.github.mataku.nikol.control.RoleTemplates
import io.github.mataku.nikol.delegation.ROLE_EXTENSION
import io.github.mataku.nikol.control.defaultRoleTemplatesFolder
import io.github.mataku.nikol.control.RunFolders
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import io.github.mataku.nikol.delegation.RoleFields
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.exists

@Composable
fun SettingsWindow(
  settings: Settings,
  load: SettingsLoad,
  settingsPath: Path,
  frontRequests: Int,
  theme: Theme,
  onCommand: (Command) -> Unit,
  keys: KeyMap = KeyMap.DEFAULT,
  sounds: Sounds = Sounds.NONE,
  soundFolder: Path? = null,
  themeFolder: ThemeFolder? = null,
  themeProblem: ThemeProblem? = null,
  iconFolder: Path? = null,
  agentFolders: AgentFolders? = null,
  page: SettingsPage = SettingsPage.GENERAL,
  sidebarOverride: SidebarOverride? = null,
) {
  Window(
    onCloseRequest = { onCommand(Command.CloseSettings) },
    title = "Settings",
    state = rememberWindowState(size = DpSize(820.dp, 520.dp)),
  ) {
    AppMenuBar()
    val inset = remember { installTitleBar(window).height }
    WindowAppearance(window, theme)
    LaunchedEffect(frontRequests) { window.toFront() }
    val families by produceState<List<String>?>(null) { value = withContext(Dispatchers.IO) { monospaceFamilies() } }
    val interfaceFamilies by produceState<List<String>?>(null) { value = withContext(Dispatchers.IO) { listOf(SYSTEM_INTERFACE_FONT) + installedFamilies().filter { it != SYSTEM_INTERFACE_FONT } } }
    val soundChoices by produceState<SoundChoices?>(null) { value = withContext(Dispatchers.IO) { sounds.choices() } }
    val themeFiles by produceState<List<String>?>(null) { value = withContext(Dispatchers.IO) { themeFolder?.names().orEmpty() } }
    val runs = agentFolders?.runs
    val scope = rememberCoroutineScope()
    var runUsage by remember { mutableStateOf<RunFolders.Usage?>(null) }
    LaunchedEffect(runs) { if (runs != null) runUsage = withContext(Dispatchers.IO) { runs.usage() } }
    val usedFamily = remember(settings.fontFamily) { resolvedFamily(settings.fontFamily) }
    val usedInterfaceFamily = remember(settings.interfaceFontFamily) { resolvedInterfaceFamily(settings.interfaceFontFamily) }
    Column(Modifier.fillMaxSize().hiddenUntilOpened(window).crossfadeOnChange(theme).background(Color(opaque(theme.background))).padding(top = inset)) {
      SettingsScreen(
        settings,
        load,
        families,
        usedFamily,
        displayPath(settingsPath),
        theme,
        onCommand,
        onReveal = { revealInFinder(settingsPath) },
        modifier = Modifier.fillMaxWidth().weight(1f),
        keys = keys,
        appearance = AppearanceInputs(
          interfaceFamilies,
          usedInterfaceFamily,
          themeFiles,
          themeProblem,
          ShownFolder(themeFolder?.folder?.let(::displayPath).orEmpty()) { themeFolder?.folder?.let(::openFolder) },
          ShownFolder(iconFolder?.let(::displayPath).orEmpty()) { iconFolder?.let(::openFolder) },
          sidebarOverride,
        ),
        notifications = NotificationInputs(soundChoices, ShownFolder(soundFolder?.let(::displayPath).orEmpty()) { soundFolder?.let(::openFolder) }),
        orchestration = OrchestrationInputs(
          ShownFolder(agentFolders?.roles?.let(::displayPath).orEmpty()) { agentFolders?.roles?.let(::openFolder) },
          agentFolders?.orchestrator?.let(::displayPath).orEmpty(),
          remember(agentFolders) { agentFolders?.let { RoleFileEditor(RoleFiles(it.roles), RoleTemplates(defaultRoleTemplatesFolder())) } },
          RunsInputs(runs?.folder?.let(::displayPath).orEmpty(), runUsage) {
            if (runs != null) {
              scope.launch {
                runUsage = withContext(Dispatchers.IO) {
                  runs.clean()
                  runs.usage()
                }
              }
            }
          },
          agentFolders?.linkCommand,
        ),
        initialPane = page,
        openRequest = frontRequests,
        onOpenLink = { openLink(it) },
      )
    }
  }
}

private fun openFolder(folder: Path) {
  Desktop.getDesktop().open(folder.createDirectories().toFile())
}

private fun displayPath(path: Path): String {
  val home = System.getProperty("user.home")
  val text = path.toString()
  return if (text.startsWith("$home/")) "~" + text.removePrefix(home) else text
}

// The folder is opened instead when the file does not exist yet, which is the case until a setting is first changed.
private fun revealInFinder(path: Path) {
  val desktop = Desktop.getDesktop()
  if (path.exists() && desktop.isSupported(Desktop.Action.BROWSE_FILE_DIR)) {
    desktop.browseFileDirectory(path.toFile())
  } else {
    desktop.open(path.toAbsolutePath().parent.createDirectories().toFile())
  }
}

private class RoleFileEditor(private val files: RoleFiles, private val templates: RoleTemplates) : RoleEditor {
  override fun entries() = files.entries()

  override fun save(name: String, change: (RoleFields) -> RoleFields) = files.save(name, change)

  override fun create(name: String) = files.create(name)

  override fun delete(name: String) = files.delete(name)

  override fun showTemplates(): String? {
    if (!templates.write()) return "nikol could not write the templates to ${displayPath(templates.folder)}"
    return try {
      openFolder(templates.folder)
      null
    } catch (_: IOException) {
      "the Finder could not open ${displayPath(templates.folder)}"
    }
  }

  override fun templateFiles(set: String) = RoleTemplates.files(set, files)

  override fun copySet(set: String) = RoleTemplates.copySet(set, files)

  // Not opened in the app macOS has for md files: that is often Xcode, and nikol cannot know which editor the user wants.
  override fun reveal(name: String): String? = try {
    revealInFinder(files.path(name))
    null
  } catch (_: IOException) {
    "the Finder could not show $name$ROLE_EXTENSION"
  } catch (_: UnsupportedOperationException) {
    "the Finder could not show $name$ROLE_EXTENSION"
  } catch (_: IllegalArgumentException) {
    "the Finder could not show $name$ROLE_EXTENSION"
  }
}

/** The folders the Agents section names: the roles the user writes, and nikol's own folder for the orchestrator's launch files. */
class AgentFolders(val roles: Path, val orchestrator: Path, val runs: RunFolders? = null, val linkCommand: String? = null)
