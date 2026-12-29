package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.app.git.PanePlace
import io.github.mataku.nikol.app.project.ProjectForm
import io.github.mataku.nikol.app.project.ProjectId
import io.github.mataku.nikol.app.scheduler.TaskForm
import io.github.mataku.nikol.settings.core.input.KeyAction
import io.github.mataku.nikol.settings.core.input.KeyChord
import io.github.mataku.nikol.settings.core.notice.NoticeKind
import io.github.mataku.nikol.app.persist.SavedAgent
import io.github.mataku.nikol.app.persist.RestorePlan
import io.github.mataku.nikol.app.persist.SavedLayout
import io.github.mataku.nikol.app.delegation.RunId
import io.github.mataku.nikol.settings.core.SidebarLayout
import io.github.mataku.nikol.settings.core.WorkspaceOrder
import io.github.mataku.nikol.settings.core.sound.SoundRef
import io.github.mataku.nikol.terminal.runtime.GridSize
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import io.github.mataku.nikol.terminal.runtime.engine.FindCount

sealed class Command(val name: String) {
  /** Without [byUser], as from a lens's timer, the workspace goes last in the recent order, which only the user's own actions change. */
  data class CreateWorkspace(val size: GridSize? = null, val byUser: Boolean = true, val directory: String? = null) : Command("workspace.create")

  data class RestoreWorkspaces(val layout: SavedLayout, val size: GridSize? = null) : Command("workspace.restore")

  data class SelectWorkspace(val id: WorkspaceId) : Command("workspace.select")

  data class SelectWorkspaceAt(val index: Int) : Command("workspace.selectAt")

  data object NextWorkspace : Command("workspace.next")

  data object PreviousWorkspace : Command("workspace.previous")

  data class CloseWorkspace(val id: WorkspaceId) : Command("workspace.close")

  data class RenameWorkspace(val id: WorkspaceId, val text: String) : Command("workspace.rename")

  /** Moves workspace [id] right before [before], or to the end without one. */
  data class MoveWorkspace(val id: WorkspaceId, val before: WorkspaceId?) : Command("workspace.move")

  /** Opens the form for project [id], or for a new one; with another form open, that one is asked first. */
  data class OpenProjectForm(val id: ProjectId? = null) : Command("project.form.open")

  /** Closes the form with what was typed in it, and opens the one that waits, if one does. */
  data object CloseProjectForm : Command("project.form.close")

  /** Stays with the open form, and forgets the one that waits. */
  data object KeepProjectForm : Command("project.form.keep")

  /** Makes a project from [form] and opens it. */
  data class CreateProject(val form: ProjectForm) : Command("project.create")

  data class EditProject(val id: ProjectId, val form: ProjectForm) : Command("project.edit")

  /** Shows the project's workspace, or opens one with a new orchestrator. */
  data class OpenProject(val id: ProjectId) : Command("project.open")

  data class SetProjectDone(val id: ProjectId, val done: Boolean) : Command("project.done.set")

  /** Puts the sidebar's section of projects below the other workspaces, or above them. */
  data class SetProjectsBelow(val below: Boolean) : Command("sidebar.section.move")

  data class SetSidebarWidth(val width: Int) : Command("sidebar.width.set")

  data class SetPanelLensWidth(val width: Int) : Command("lens.panel.width.set")

  data class SetSideLensWidth(val id: String, val width: Int) : Command("lens.side.width.set")

  data class SetLensFieldFocused(val field: String, val focused: Boolean) : Command("lens.field.focus")

  /** The tab's shell starts in [directory], or without one where the tab on screen is. */
  data class CreateTab(val tab: NewTab = NewTab.Shell, val directory: String? = null) : Command("tab.create")

  /** Opens a tab in [directory] that resumes [agent]'s session, in [workspace] or, without one, in a new workspace; [lens] names the lens that asked, for the notice when the folder has gone. */
  data class ResumeAgent(val agent: SavedAgent, val directory: String, val workspace: WorkspaceId?, val lens: String) : Command("agent.resume")

  data object OpenNewTabMenu : Command("tab.menu.open")

  data object CloseNewTabMenu : Command("tab.menu.close")

  data class SelectTab(val id: TabId) : Command("tab.select")

  /** Moves the tab bar item that holds [id] right before the one that holds [before], or to the end of its workspace without one. */
  data class MoveTab(val id: TabId, val before: TabId?) : Command("tab.move")

  data object NextTab : Command("tab.next")

  data object PreviousTab : Command("tab.previous")

  data object NextWaitingTab : Command("tab.nextWaiting")

  data class CloseTab(val id: TabId? = null) : Command("tab.close")

  /** Closes every pane of [id]'s tab, or of the tab on screen. */
  data class CloseTabGroup(val id: TabId? = null) : Command("tab.group.close")

  /** [size] is the focused pane's, which the split must leave room in for two panes. */
  data class SplitPane(val axis: Axis, val size: GridSize?) : Command(if (axis == Axis.HORIZONTAL) "pane.splitRight" else "pane.splitDown")

  data class FocusPane(val direction: Direction) : Command("pane.focus${direction.name.lowercase().replaceFirstChar { it.uppercase() }}")

  data object NextPane : Command("pane.next")

  data object PreviousPane : Command("pane.previous")

  /** Sets the ratio of the border on [path] in the tab of pane [id]. */
  data class ResizeSplit(val id: TabId, val path: List<SplitSide>, val ratio: Float) : Command("pane.resize")

  data object EqualizePanes : Command("pane.equalize")

  data object ConfirmCloseTab : Command("tab.close.confirm")

  data object CancelCloseTab : Command("tab.close.cancel")

  data class CloseTerminal(val id: TerminalId) : Command("terminal.close")

  data object Quit : Command("app.quit")

  /** Quit the other way from Keep programs running after Quit: Quit with Option. */
  data object QuitTheOtherWay : Command("app.quitTheOtherWay")

  data object ToggleShortcuts : Command("app.shortcuts.toggle")

  data object HideShortcuts : Command("app.shortcuts.hide")

  data class OpenSettings(val page: SettingsPage = SettingsPage.GENERAL) : Command("app.settings.open")

  data object CloseSettings : Command("app.settings.close")

  data object OpenAbout : Command("app.about.open")

  data object CloseAbout : Command("app.about.close")

  data class StartRun(
    val id: RunId,
    val caller: TerminalId,
    val agent: String,
    val reportsStatus: Boolean,
    val folder: String,
    val directory: String,
    val script: String,
    val model: String? = null,
    val effort: String? = null,
    val savesSession: Boolean = true,
    val role: String? = null,
    val task: String? = null,
  ) : Command("agent.run.start")

  data object HideWorker : Command("agent.worker.hide")

  /** [agentInFront] is whether the system had a program other than the shell in the foreground of the worker's terminal, asked by the sender off the store's thread. */
  data class SendToRun(val id: RunId, val text: String, val agentInFront: Boolean) : Command("agent.run.send")

  data class CloseRuns(val ids: List<RunId>) : Command("agent.run.close")

  /** Closes the workers of [caller]'s agent that are done, picked when the command runs rather than when it was asked for. */
  data class CloseIdleWorkers(val caller: TabId) : Command("agent.run.closeIdle")

  data class AskRun(val id: RunId, val text: String) : Command("agent.run.ask")

  data class AnswerRun(val id: RunId, val question: Int, val text: String) : Command("agent.run.answer")

  data class TakeAnswer(val id: RunId, val question: Int) : Command("agent.run.answer.take")

  data class TogglePopup(val id: String) : Command("lens.popup.toggle")

  /** Runs the user's action [id], the name of its file or folder; the app's lenses run it, and the state does not change. */
  data class RunAction(val id: String) : Command("action.run")

  /** Shows the question the run [run] of an action asks, where a popup lens shows. */
  data class ShowActionQuestion(val run: Int) : Command("action.question.show")

  /** Takes the question of the run [run] away once it is answered; another that opened since stays. */
  data class HideActionQuestion(val run: Int) : Command("action.question.hide")

  data object ClosePopup : Command("lens.popup.close")

  /** Closes the popup by a press outside it, whose click may be on the button that opens it. */
  data object ClosePopupByPress : Command("lens.popup.pressOutside")

  data object TogglePanel : Command("lens.panel.toggle")

  data class ToggleSide(val id: String) : Command("lens.side.toggle")

  /** Shows the side lens [id], leaving it shown when it already is; a side lens runs it for its own side, from its popup. */
  data class ShowSide(val id: String) : Command("lens.side.show")

  /** Hides the side lens [id] when it is the one shown, and leaves another shown as it is; a side lens runs it for its own side. */
  data class HideSide(val id: String) : Command("lens.side.hide")

  data class WriteClipboard(val text: String) : Command("clipboard.write")

  /** A null [family] goes back to the default font. */
  data class SetFontFamily(val family: String?) : Command("settings.fontFamily.set")

  data class SetFontSize(val size: Int) : Command("settings.fontSize.set")

  /** A null [family] goes back to the system font. */
  data class SetInterfaceFontFamily(val family: String?) : Command("settings.interfaceFontFamily.set")

  data class SetInterfaceLetterSpacing(val percent: Int) : Command("settings.interfaceLetterSpacing.set")

  data class SetTheme(val theme: String?) : Command("settings.theme.set")

  data class SetCopyOnSelect(val on: Boolean) : Command("settings.copyOnSelect.set")

  data class SetRestoreWorkspaces(val on: Boolean) : Command("settings.restoreWorkspaces.set")

  data class SetKeepProgramsOnQuit(val on: Boolean) : Command("settings.keepProgramsOnQuit.set")

  data class SetDockBadgeWaitingAgents(val on: Boolean) : Command("settings.dockBadge.waitingAgents.set")
  data class SetDockBadgeLenses(val on: Boolean) : Command("settings.dockBadge.lenses.set")

  data class SetSidebarLayout(val layout: SidebarLayout) : Command("settings.sidebarLayout.set")

  data class SetWorkspaceOrder(val order: WorkspaceOrder) : Command("settings.workspaceOrder.set")

  data class SetKey(val action: KeyAction, val chord: KeyChord?) : Command("settings.keys.set")

  data class ResetKey(val action: KeyAction) : Command("settings.keys.reset")

  data class SetWorkerPermission(val agent: String, val permission: String) : Command("settings.workerPermission.set")

  data class SetNotice(val kind: NoticeKind, val on: Boolean) : Command("settings.notice.set")

  data class SetWorkerDoneNotice(val on: Boolean) : Command("settings.notice.workerDone.set")

  data class SetSaveWorkerHistory(val on: Boolean) : Command("settings.workers.saveHistory.set")

  data class SetSaveSchedulerHistory(val on: Boolean) : Command("settings.scheduler.saveHistory.set")

  /** The task file as read now, or why it could not be read. */
  data class SchedulerFileRead(val text: String?, val failure: String? = null) : Command("scheduler.file.read")

  /** Adds a task, or replaces [base] with it. */
  data class SchedulerSave(val base: String?, val form: TaskForm) : Command("scheduler.task.save")

  /** Opens the form of [task], or of a new task without it, in its window. */
  data class OpenTaskForm(val task: String? = null) : Command("scheduler.form.open")

  /** Closes the task form, dropping what was typed; the form another task waits for opens in its place. */
  data object CloseTaskForm : Command("scheduler.form.close")

  /** Keeps the task form open, and drops the one that waited for it. */
  data object KeepTaskForm : Command("scheduler.form.keep")

  data class SchedulerToggle(val task: String) : Command("scheduler.task.toggle")

  data class SchedulerRemove(val task: String) : Command("scheduler.task.remove")

  data class SchedulerSaveFailed(val message: String) : Command("scheduler.file.saveFailed")

  /** The tasks due at a fire of the scheduler's timer. */
  data class SchedulerFire(val names: List<String>) : Command("scheduler.fire")

  data class SchedulerRunNow(val task: String) : Command("scheduler.task.runNow")

  data object ToggleScheduler : Command("scheduler.toggle")

  data class SetIdleWorkerLimit(val limit: Int?) : Command("settings.workers.idleLimit.set")

  data class SetNoticeSound(val kind: NoticeKind, val sound: SoundRef?) : Command("settings.notice.sound.set")

  data class DismissNotice(val id: NoticeId) : Command("notice.dismiss")

  data class OpenNotice(val id: NoticeId) : Command("notice.open")

  /** Not among the commands a lens may run by name: the lens runtime builds it, with the lens's own name, only while the lens handles a click or a key. */
  /** [label] says what kind of thing [lens] names, in Nikol's own words: a lens or an action. */
  data class ShowLensNotice(val lens: String, val text: String, val label: String = LENS_LABEL) : Command("lens.notice.show")

  data class DismissLensNotice(val id: NoticeId) : Command("lens.notice.dismiss")

  data object Copy : Command("terminal.copy")

  data object Paste : Command("terminal.paste")

  data object ConfirmPaste : Command("terminal.paste.confirm")

  data object CancelPaste : Command("terminal.paste.cancel")

  /** Types the [paths] of files dropped on terminal [id] into it, asking first as a paste does. */
  data class DropFiles(val id: TerminalId, val paths: List<String>) : Command("terminal.dropFiles")

  data object OpenFind : Command("terminal.find")

  data class SetFindQuery(val query: String) : Command("terminal.find.query")

  /** Goes to the next match toward older output. */
  data object FindNext : Command("terminal.findNext")

  data object FindPrevious : Command("terminal.findPrevious")

  data object CloseFind : Command("terminal.find.close")

  internal data object SelectionFinished : Command("terminal.selection.finished")

  internal data class TerminalExited(val id: TerminalId, val code: Int) : Command("terminal.exited")

  internal data class TerminalStatus(val id: TerminalId, val status: ProgramStatus, val shellInFront: Boolean = false) : Command("terminal.status")

  internal data class TerminalTitle(val id: TerminalId, val title: String) : Command("terminal.title")

  internal data class TerminalDirectory(val id: TerminalId, val reported: String) : Command("terminal.directory")

  internal data class TerminalPlaces(val places: Map<TerminalId, PanePlace?>) : Command("terminal.places")

  /** The user typed in terminal [id]; what Nikol or an agent types does not count. */
  internal data class TerminalTyped(val id: TerminalId) : Command("terminal.typed")

  internal data class TerminalPrompt(val id: TerminalId) : Command("terminal.prompt")

  internal data class RestoreTabs(val plan: RestorePlan, val size: GridSize?) : Command("workspace.restoreTabs")

  internal data class TerminalReplay(val id: TerminalId, val events: List<PastEvent>) : Command("terminal.replay")

  internal data class TerminalForeground(val id: TerminalId, val process: String, val isShell: Boolean) : Command("terminal.foreground")

  internal data class TerminalFound(val id: TerminalId, val count: FindCount) : Command("terminal.found")

  internal data class WindowFocus(val focused: Boolean) : Command("app.window.focus")

  internal data class SystemAppearance(val dark: Boolean) : Command("app.appearance")
}
