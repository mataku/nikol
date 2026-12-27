package io.github.mataku.nikol.app.ui

import java.nio.file.Files
import io.github.mataku.nikol.ui.core.SYSTEM_INTERFACE_FONT
import io.github.mataku.nikol.ui.core.crossfadeOnChange
import io.github.mataku.nikol.ui.core.installedFamilies
import io.github.mataku.nikol.ui.core.interfaceFontFamily
import io.github.mataku.nikol.ui.core.mac.AppMenuBar
import io.github.mataku.nikol.app.control.RoleEditor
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
import io.github.mataku.nikol.settings.core.Settings
import io.github.mataku.nikol.settings.core.SettingsLoad
import io.github.mataku.nikol.app.settings.ThemeFolder
import io.github.mataku.nikol.settings.core.terminal.ThemeProblem
import io.github.mataku.nikol.settings.core.sound.SoundChoices
import io.github.mataku.nikol.settings.core.sound.Sounds
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.app.state.SettingsPage
import io.github.mataku.nikol.ui.core.mac.openFolder
import io.github.mataku.nikol.ui.core.mac.openLink
import io.github.mataku.nikol.ui.core.mac.revealInFinder
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.ui.core.monospaceFamilies
import io.github.mataku.nikol.ui.core.opaque
import io.github.mataku.nikol.ui.core.resolvedFamily
import io.github.mataku.nikol.ui.core.resolvedInterfaceFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import io.github.mataku.nikol.app.input.KeyMap
import java.io.IOException
import io.github.mataku.nikol.app.control.RoleFiles
import io.github.mataku.nikol.app.control.RoleTemplates
import io.github.mataku.nikol.app.delegation.ROLE_EXTENSION
import io.github.mataku.nikol.app.control.defaultRoleTemplatesFolder
import io.github.mataku.nikol.app.control.RunFolders
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import io.github.mataku.nikol.app.delegation.RoleFields
import java.nio.file.Path
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import io.github.mataku.nikol.lens.runtime.exportBundledLens
import io.github.mataku.nikol.lens.runtime.LensCopy
import io.github.mataku.nikol.lens.runtime.bundledLensCopies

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
  lensesFolder: Path? = null,
  actionsFolder: Path? = null,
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
    var exportedLenses by remember { mutableStateOf<Map<String, LensCopy>?>(null) }
    var exportProblem by remember { mutableStateOf<String?>(null) }
    // Read again each time the window becomes the active one, since the user deletes a copy in the Finder to go back to Nikol's own.
    var activations by remember { mutableIntStateOf(0) }
    DisposableEffect(window) {
      val listener = object : WindowAdapter() {
        override fun windowActivated(event: WindowEvent) {
          activations++
        }
      }
      window.addWindowListener(listener)
      onDispose { window.removeWindowListener(listener) }
    }
    LaunchedEffect(lensesFolder, activations) { if (lensesFolder != null) exportedLenses = withContext(Dispatchers.IO) { bundledLensCopies(lensesFolder) } }
    var exporting by remember { mutableStateOf(false) }
    val ownLenses = remember(lensesFolder, exportedLenses, exportProblem) {
      OwnLenses(
        lensesFolder?.let(::displayPath).orEmpty(),
        exportedLenses,
        exportProblem,
        onExport = { id ->
          // One at a time: a second click before the first is done would find the folder there and report the export that worked as refused.
          if (lensesFolder != null && !exporting) {
            exporting = true
            scope.launch {
              try {
                exportProblem = withContext(Dispatchers.IO) { exportBundledLens(id, lensesFolder) }
                exportedLenses = withContext(Dispatchers.IO) { bundledLensCopies(lensesFolder) }
              } finally {
                exporting = false
              }
            }
          }
        },
        onReveal = { id -> lensesFolder?.let { revealInFinder(it.resolve(id)) } },
      )
    }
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
        // Made here, on the user's click, and never by Nikol on its own.
        actionsFolder = ShownFolder(actionsFolder?.let(::displayPath).orEmpty()) { actionsFolder?.let { folder -> runCatching { Files.createDirectories(folder) }.onSuccess { openFolder(folder) } } },
        appearance = AppearanceInputs(
          interfaceFamilies,
          usedInterfaceFamily,
          themeFiles,
          themeProblem,
          ShownFolder(themeFolder?.folder?.let(::displayPath).orEmpty()) { themeFolder?.folder?.let(::openFolder) },
          ShownFolder(iconFolder?.let(::displayPath).orEmpty()) { iconFolder?.let(::openFolder) },
          sidebarOverride,
          ownLenses,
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
          agentFolders?.projects?.let(::displayPath).orEmpty(),
        ),
        initialPane = page,
        openRequest = frontRequests,
        onOpenLink = { openLink(it) },
      )
    }
  }
}

private fun displayPath(path: Path): String {
  val home = System.getProperty("user.home")
  val text = path.toString()
  return if (text.startsWith("$home/")) "~" + text.removePrefix(home) else text
}

private class RoleFileEditor(private val files: RoleFiles, private val templates: RoleTemplates) : RoleEditor {
  override fun entries() = files.entries()

  override fun save(name: String, change: (RoleFields) -> RoleFields) = files.save(name, change)

  override fun create(name: String) = files.create(name)

  override fun delete(name: String) = files.delete(name)

  override fun showTemplates(): String? {
    if (!templates.write()) return "Nikol could not write the templates to ${displayPath(templates.folder)}"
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

/** The folders the Agents section names: the roles the user writes, and nikol's own folders for the orchestrator's launch files and for projects. */
class AgentFolders(val roles: Path, val orchestrator: Path, val runs: RunFolders? = null, val linkCommand: String? = null, val projects: Path? = null)
