package io.github.mataku.nikol.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.app.input.KeyMap
import io.github.mataku.nikol.app.project.ProjectForm
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.app.state.OpenProjectForm
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.ui.core.Spacing
import io.github.mataku.nikol.ui.core.mac.Alert
import io.github.mataku.nikol.ui.core.mac.FormButton
import io.github.mataku.nikol.ui.core.mac.FormButtons
import io.github.mataku.nikol.ui.core.mac.FormKeys
import io.github.mataku.nikol.ui.core.mac.GroupDivider
import io.github.mataku.nikol.ui.core.mac.LocalMacColors
import io.github.mataku.nikol.ui.core.mac.MenuBarContent
import io.github.mataku.nikol.ui.core.mac.MacColors
import io.github.mataku.nikol.ui.core.mac.MacTextArea
import io.github.mataku.nikol.ui.core.mac.MacTextField
import io.github.mataku.nikol.ui.core.mac.SettingsGroup
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/** A project's form in a window of its own; [initial] is what the form opens with. */
@Composable
fun ProjectFormWindow(open: OpenProjectForm, initial: ProjectForm, frontRequests: Int, keys: KeyMap, menuBar: MenuBarContent<Command>, theme: Theme, onCommand: (Command) -> Unit) {
  FormWindow(if (open.id == null) "New Project" else "Edit Project", DpSize(560.dp, 600.dp), frontRequests, keys, menuBar, theme) { closeRequests, modifier ->
    ProjectFormScreen(open, initial, closeRequests, theme, onCommand, modifier)
  }
}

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
  FormKeys(onSubmit = save, onCancel = close, modifier = modifier) {
    Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
      Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
        SettingsGroup(outlined = false) {
          FormLine("Title") { MacTextField(form.title, { change(form.copy(title = it)) }, "project-title", Modifier.weight(1f).focusRequester(title), placeholder = "Ruby 4.1", outlined = false) }
          GroupDivider()
          FormLine("Description") { MacTextField(form.description, { change(form.copy(description = it)) }, "project-description", Modifier.weight(1f), placeholder = "What the project is for", outlined = false) }
        }
        FormArea("Repositories", "One folder per line. The orchestrator runs in the first.") {
          MacTextArea(form.repositories, { change(form.copy(repositories = it)) }, "project-repositories", Modifier.fillMaxWidth(), placeholder = "~/src/app", minLines = 2, maxLines = 6, outlined = false)
        }
        FormArea("Instructions", "How its orchestrator should work, in every conversation.") {
          MacTextArea(form.instructions, { change(form.copy(instructions = it)) }, "project-instructions", Modifier.fillMaxWidth(), placeholder = "Optional", minLines = 10, maxLines = 40, outlined = false)
        }
        BasicText(if (id == null) "Create opens the project in a workspace of its own and starts its orchestrator." else "Its orchestrator reads the changes the next time the project opens.", style = note)
      }
      (problem ?: open.problem.takeIf { !changed })?.let { BasicText(it, style = note.copy(color = colors.warning), modifier = Modifier.testTag("project-problem")) }
      FormButtons(cancel = FormButton("Cancel", close, "project-cancel"), primary = FormButton(if (id == null) "Create" else "Save", save, "project-save"))
    }
  }
}
