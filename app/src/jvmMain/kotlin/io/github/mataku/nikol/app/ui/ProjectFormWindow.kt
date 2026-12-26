package io.github.mataku.nikol.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.rememberWindowState
import io.github.mataku.nikol.app.chrome.actsOnTerminalText
import io.github.mataku.nikol.app.input.KeyMap
import io.github.mataku.nikol.app.project.ProjectForm
import io.github.mataku.nikol.app.project.ProjectId
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.app.state.OpenProjectForm
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.ui.core.Spacing
import io.github.mataku.nikol.ui.core.mac.Alert
import io.github.mataku.nikol.ui.core.mac.AlertQuestion
import io.github.mataku.nikol.ui.core.mac.AppMenuBar
import io.github.mataku.nikol.ui.core.mac.FormButton
import io.github.mataku.nikol.ui.core.mac.FormButtons
import io.github.mataku.nikol.ui.core.mac.GroupDivider
import io.github.mataku.nikol.ui.core.mac.LocalMacColors
import io.github.mataku.nikol.ui.core.mac.LocalMenuBar
import io.github.mataku.nikol.ui.core.mac.MenuBarContent
import io.github.mataku.nikol.ui.core.mac.MacColors
import io.github.mataku.nikol.ui.core.mac.MacTextArea
import io.github.mataku.nikol.ui.core.mac.MacTextField
import io.github.mataku.nikol.ui.core.mac.SettingsGroup
import io.github.mataku.nikol.ui.core.opaque

val DISCARD_FORM = AlertQuestion("Discard what you typed?", "It has not been saved.", "Discard", returnConfirms = false, destructive = true)

/** A project's form in a window of its own, so that the terminals stay in use while the user writes it; [initial] is what the form opens with. */
@Composable
fun ProjectFormWindow(open: OpenProjectForm, initial: ProjectForm, frontRequests: Int, keys: KeyMap, menuBar: MenuBarContent<Command>, theme: Theme, onCommand: (Command) -> Unit) {
  var closeRequests by remember { mutableIntStateOf(0) }
  // The same menus as every window, but what acts on the tab on screen must not reach it from here: Close closes this window, as its key does.
  val menus = remember(menuBar) {
    menuBar.copy(
      onAction = { command ->
        when {
          closesTab(command) -> closeRequests++
          !actsOnTerminalText(command) -> menuBar.onAction(command)
        }
      },
    )
  }
  Window(
    onCloseRequest = { closeRequests++ },
    title = if (open.id == null) "New Project" else "Edit Project",
    state = rememberWindowState(size = DpSize(560.dp, 600.dp)),
    // Cmd+W is a menu item that closes a tab of the main window; in this window it closes the window, as in any app.
    onPreviewKeyEvent = { event ->
      (event.chord()?.let(keys::command)?.let(::closesTab) == true).also { if (it) closeRequests++ }
    },
  ) {
    CompositionLocalProvider(LocalMenuBar provides menus) { AppMenuBar() }
    val inset = remember { installTitleBar(window).height }
    WindowAppearance(window, theme)
    LaunchedEffect(frontRequests) { window.toFront() }
    Column(Modifier.fillMaxSize().hiddenUntilOpened(window).background(Color(opaque(theme.background))).padding(top = inset)) {
      ProjectFormScreen(open, initial, closeRequests, theme, onCommand, Modifier.fillMaxWidth().weight(1f))
    }
  }
}

private fun closesTab(command: Command): Boolean = command is Command.CloseTab || command is Command.CloseTabGroup

/** What [ProjectFormWindow] shows. Each rise of [closeRequests] asks to close it, which asks the user first when something typed would be lost. */
@Composable
fun ProjectFormScreen(open: OpenProjectForm, initial: ProjectForm, closeRequests: Int, theme: Theme, onCommand: (Command) -> Unit, modifier: Modifier = Modifier) {
  val colors = remember(theme) { MacColors.from(theme) }
  // By the project: the form of another one starts with its own values.
  CompositionLocalProvider(LocalMacColors provides colors) { key(open.id) { ProjectFields(open, initial, closeRequests, onCommand, modifier) } }
}

@Composable
private fun ProjectFields(open: OpenProjectForm, initial: ProjectForm, closeRequests: Int, onCommand: (Command) -> Unit, modifier: Modifier) {
  val id = open.id
  val colors = LocalMacColors.current
  // Kept from when the form opened: a new project starts with the folder on screen, which changes as the user moves between tabs.
  val opened = remember { initial }
  var form by remember { mutableStateOf(opened) }
  var problem by remember { mutableStateOf<String?>(null) }
  // Why the last try to save failed says nothing of what was typed since.
  var changed by remember { mutableStateOf(false) }
  var closing by remember { mutableStateOf(false) }
  val handled = remember { closeRequests }
  val title = remember { FocusRequester() }
  val change = { next: ProjectForm ->
    form = next
    problem = null
    changed = true
  }
  val close = { if (form == opened) onCommand(Command.CloseProjectForm) else closing = true }
  val save = {
    changed = false
    problem = form.problem()
    if (problem == null) onCommand(if (id == null) Command.CreateProject(form) else Command.EditProject(id, form))
  }
  LaunchedEffect(Unit) { title.requestFocus() }
  LaunchedEffect(closeRequests) { if (closeRequests != handled) close() }
  LaunchedEffect(open.wanted) { if (open.wanted != null) close() }
  if (closing) {
    Alert(
      Unit,
      DISCARD_FORM,
      onConfirm = { onCommand(Command.CloseProjectForm) },
      onCancel = {
        closing = false
        onCommand(Command.KeepProjectForm)
      },
    )
  }
  val note = TextStyle(color = colors.mutedText, fontSize = 12.sp)
  Column(modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
      SettingsGroup(outlined = false) {
        Line("Title") { MacTextField(form.title, { change(form.copy(title = it)) }, "project-title", Modifier.fillMaxWidth().focusRequester(title), placeholder = "Ruby 4.1", outlined = false) }
        GroupDivider()
        Line("Description") { MacTextField(form.description, { change(form.copy(description = it)) }, "project-description", Modifier.fillMaxWidth(), placeholder = "What the project is for", outlined = false) }
      }
      Area("Repositories", "One folder per line. The orchestrator runs in the first.") {
        MacTextArea(form.repositories, { change(form.copy(repositories = it)) }, "project-repositories", Modifier.fillMaxWidth(), placeholder = "~/src/app", minLines = 2, maxLines = 6, outlined = false)
      }
      Area("Instructions", "How its orchestrator should work, in every conversation.") {
        MacTextArea(form.instructions, { change(form.copy(instructions = it)) }, "project-instructions", Modifier.fillMaxWidth(), placeholder = "Optional", minLines = 10, maxLines = 40, outlined = false)
      }
      BasicText(if (id == null) "Create opens the project in a workspace of its own and starts its orchestrator." else "Its orchestrator reads the changes the next time the project opens.", style = note)
    }
    (problem ?: open.problem.takeIf { !changed })?.let { BasicText(it, style = note.copy(color = colors.warning), modifier = Modifier.testTag("project-problem")) }
    FormButtons(cancel = FormButton("Cancel", close, "project-cancel"), primary = FormButton(if (id == null) "Create" else "Save", save, "project-save"))
  }
}

private val LABEL_WIDTH = 88.dp

@Composable
private fun Line(label: String, field: @Composable () -> Unit) {
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
    BasicText(label, Modifier.width(LABEL_WIDTH), style = TextStyle(color = LocalMacColors.current.text, fontSize = 13.sp))
    Box(Modifier.weight(1f)) { field() }
  }
}

@Composable
private fun Area(label: String, note: String, field: @Composable () -> Unit) {
  val colors = LocalMacColors.current
  val focus = LocalFocusManager.current
  Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
    BasicText(label, style = TextStyle(color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold))
    BasicText(note, style = TextStyle(color = colors.mutedText, fontSize = 12.sp))
    // Tab goes on to the next field, as in any form; a field of several lines would take it as text.
    val moves = Modifier.onPreviewKeyEvent { event ->
      if (event.key != Key.Tab) return@onPreviewKeyEvent false
      if (event.type == KeyEventType.KeyDown) focus.moveFocus(if (event.isShiftPressed) FocusDirection.Previous else FocusDirection.Next)
      true
    }
    SettingsGroup(Modifier.padding(top = Spacing.xs).then(moves), outlined = false) { field() }
  }
}
