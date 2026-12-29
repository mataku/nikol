package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.app.input.droppedPathsText
import io.github.mataku.nikol.app.input.isTypablePath
import io.github.mataku.nikol.app.scheduler.FireDecision
import io.github.mataku.nikol.app.scheduler.FireOutcome
import io.github.mataku.nikol.app.scheduler.Fired
import io.github.mataku.nikol.app.scheduler.SCHEDULER_NAME
import io.github.mataku.nikol.app.scheduler.SCHEDULER_SIDE
import io.github.mataku.nikol.app.scheduler.ScheduledRun
import io.github.mataku.nikol.app.scheduler.SchedulerFiles
import io.github.mataku.nikol.app.scheduler.SchedulerState
import io.github.mataku.nikol.app.scheduler.TaskFile
import io.github.mataku.nikol.app.scheduler.fireDecision
import io.github.mataku.nikol.app.scheduler.folderOf
import io.github.mataku.nikol.app.scheduler.liveRun
import io.github.mataku.nikol.app.scheduler.runsToClose
import io.github.mataku.nikol.app.scheduler.shortFolder
import io.github.mataku.nikol.app.scheduler.taskFormProblem
import io.github.mataku.nikol.app.scheduler.unchangeable
import io.github.mataku.nikol.app.scheduler.withoutSchedulerWorkspace
import io.github.mataku.nikol.app.delegation.scheduledAgent
import io.github.mataku.nikol.app.delegation.startScript
import io.github.mataku.nikol.app.chrome.PANEL_LENS_WIDTHS
import io.github.mataku.nikol.app.chrome.SIDE_LENS_WIDTHS
import io.github.mataku.nikol.app.chrome.sidebarWidth
import io.github.mataku.nikol.app.git.PanePlace
import io.github.mataku.nikol.settings.core.input.resetKey
import io.github.mataku.nikol.app.notice.FoundNotice
import io.github.mataku.nikol.app.notice.MAX_NOTICES
import io.github.mataku.nikol.app.notice.noticesBetween
import io.github.mataku.nikol.settings.core.sound.Sounds
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import io.github.mataku.nikol.terminal.protocol.takesStatus
import io.github.mataku.nikol.settings.core.input.setKey
import io.github.mataku.nikol.app.persist.AgentSessions
import io.github.mataku.nikol.app.persist.SavedAgent
import io.github.mataku.nikol.app.persist.SavedLayout
import io.github.mataku.nikol.app.persist.keptTabs
import io.github.mataku.nikol.app.persist.layoutChanged
import io.github.mataku.nikol.app.persist.SavedRun
import io.github.mataku.nikol.app.persist.activeOrCaller
import io.github.mataku.nikol.app.persist.SavedTab
import io.github.mataku.nikol.app.persist.normalized
import io.github.mataku.nikol.app.persist.RestorePlan
import io.github.mataku.nikol.app.persist.RestoredTab
import io.github.mataku.nikol.app.persist.TabStart
import io.github.mataku.nikol.app.persist.restorePlan
import io.github.mataku.nikol.app.persist.resumeInput
import io.github.mataku.nikol.app.persist.runsOrchestrator
import io.github.mataku.nikol.app.persist.savedLayout
import io.github.mataku.nikol.app.persist.savedTab
import io.github.mataku.nikol.app.persist.tabDirectoryFrom
import io.github.mataku.nikol.app.persist.toSplit
import io.github.mataku.nikol.settings.core.delegation.AgentDefinition
import io.github.mataku.nikol.app.delegation.AgentRun
import io.github.mataku.nikol.app.delegation.MonotonicClock
import io.github.mataku.nikol.app.delegation.taskSummary
import io.github.mataku.nikol.app.delegation.isSavedRoleName
import kotlin.time.Clock
import io.github.mataku.nikol.app.delegation.ResumeScripts
import io.github.mataku.nikol.app.delegation.RunId
import io.github.mataku.nikol.app.delegation.workerAgents
import io.github.mataku.nikol.app.delegation.idle
import io.github.mataku.nikol.app.delegation.runAgentInFront
import io.github.mataku.nikol.app.delegation.workspaceOfTerminal
import io.github.mataku.nikol.app.delegation.workerInput
import io.github.mataku.nikol.app.delegation.workerResumeInput
import io.github.mataku.nikol.settings.core.LoadedSettings
import io.github.mataku.nikol.settings.core.Settings
import io.github.mataku.nikol.settings.core.SettingsLoad
import io.github.mataku.nikol.settings.core.normalized
import io.github.mataku.nikol.terminal.runtime.GridSize
import io.github.mataku.nikol.terminal.runtime.PasteResult
import io.github.mataku.nikol.settings.core.terminal.THEME_SYSTEM
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.settings.core.terminal.resolveTheme
import io.github.mataku.nikol.terminal.runtime.directoryHost
import io.github.mataku.nikol.app.text.titleTopic
import io.github.mataku.nikol.terminal.runtime.workingDirectory
import io.github.mataku.nikol.terminal.runtime.engine.FindCount
import io.github.mataku.nikol.app.project.Project
import io.github.mataku.nikol.app.project.ProjectId
import io.github.mataku.nikol.app.project.isRepositoryPath
import io.github.mataku.nikol.app.project.newProjectId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.concurrent.Volatile

private const val MAX_UNREAD_SAVES = 8
private const val PROJECTS_NAME = "Projects"

// Longer than a click takes from its press until a lens has answered it.
private const val CLICK_MILLIS = 500L

/** [run] must only be called on one thread; [post] moves terminal events onto it. [saveSettings] runs on that thread and must not block it. */
class AppStore(
  private val host: TerminalHost,
  private val clipboard: Clipboard,
  settings: LoadedSettings = LoadedSettings(Settings(), SettingsLoad.OK),
  private val saveSettings: (Settings) -> Unit = {},
  private val layoutSaver: LayoutSaver = LayoutSaver.NONE,
  private val agentSessions: AgentSessions = AgentSessions.NONE,
  private val hostName: String = "",
  private val sounds: Sounds = Sounds.NONE,
  private val themeFiles: ThemeFiles = ThemeFiles.NONE,
  private val clock: () -> Long = MonotonicClock::millis,
  private val wallClock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
  private val orchestratorFiles: OrchestratorFiles = OrchestratorFiles.NONE,
  private val resumeScripts: ResumeScripts = ResumeScripts.NONE,
  private val schedulerFiles: SchedulerFiles = SchedulerFiles.NONE,
  private val projectFiles: ProjectFiles = ProjectFiles.NONE,
  private val post: (() -> Unit) -> Unit,
) {
  private val mutableState = MutableStateFlow(AppState(settings = settings.settings, settingsLoad = settings.load, projects = projectFiles.load()))
  private var nextTerminal = 1
  private var nextWorkspace = 1
  private var nextTab = 1
  private var nextReport = 0L
  private var nextNotice = 1
  private var nextLensNotice = 1
  private var appliedTheme: Theme? = null
  private val savedTaskTexts = ArrayDeque<String>()
  private val soundLimit = SoundLimit()

  // Before the first workspace opens there is nothing to save, and saving then would write an empty layout over the one about to be restored.
  @Volatile
  private var hasOpened = false

  // Held while the kept terminals connect: a workspace made meanwhile would open the socket for nikol agent before the restored runs and their ids are back, and be saved alone over the layout.
  private var restoring = false
  // A press outside a popup closes it before the click it ends in reaches a button, and one that toggles the popup would open it again.
  private var popupPressedAway: Pair<String, Long>? = null
  private val waitingForRestore = ArrayList<Command>()

  val state: StateFlow<AppState> = mutableState.asStateFlow()

  init {
    applyTheme()
  }

  fun run(command: Command) {
    val saved = savesLayout()
    val previous = state.value
    handle(command)
    floatingAfter(previous, state.value).let { after -> if (after != state.value.overlays.floating) mutableState.update { it.withOverlays { it.copy(floating = after) } } }
    if (findAfter(previous, state.value) == null) closeFind()
    if (findRefocused(previous, state.value)) mutableState.update { it.withOverlays { it.copy(find = it.find?.let { find -> find.copy(focusRequest = find.focusRequest + 1) }) } }
    markActiveSeen()
    if (savesLayout() && (!saved || layoutChanged(previous, state.value))) layoutSaver.changed()
  }

  /** May be called from any thread. */
  fun snapshot(): SavedLayout? = if (savesLayout()) currentLayout() else null

  private fun handle(command: Command) {
    if (restoring && (command is Command.CreateWorkspace || command is Command.ResumeAgent)) {
      waitingForRestore += command
      return
    }
    when (command) {
      is Command.CreateWorkspace -> {
        createWorkspace(command.size, command.byUser, command.directory)
        runWaiting()
      }
      is Command.RestoreWorkspaces -> restore(command.layout, command.size)
      is Command.RestoreTabs -> restoreTabs(command.plan, command.size)
      is Command.OpenProjectForm -> changeProjectForm { open ->
        when {
          open == null -> projectForm(command.id)
          open.id == command.id -> open
          else -> open.copy(wanted = WantedProjectForm(command.id))
        }
      }
      is Command.CloseProjectForm -> changeProjectForm { open -> open?.wanted?.let { projectForm(it.id) } }
      is Command.KeepProjectForm -> changeProjectForm { it?.copy(wanted = null) }
      // Only from an open form: a second click on Create can come after the first has closed it, and would make a second project.
      is Command.CreateProject -> command.form.takeIf { state.value.overlays.projectForm?.let { it.id == null } == true }?.toProject(newProjectId())?.let { if (saveProject(it)) openProject(it.id) }
      is Command.EditProject -> state.value.projects.firstOrNull { it.id == command.id }?.let { command.form.toProject(it.id, it.done) }?.let(::saveProject)
      is Command.OpenProject -> openProject(command.id)
      is Command.SetProjectDone -> state.value.projects.firstOrNull { it.id == command.id && it.done != command.done }?.copy(done = command.done)?.let { project ->
        if (projectFiles.save(project)) mutableState.update { it.copy(projects = it.projects.with(project)) } else projectNotice("Nikol could not save ${project.title}")
      }
      is Command.SetProjectsBelow -> mutableState.update { it.copy(projectsBelow = command.below) }
      is Command.SetSidebarWidth -> mutableState.update { it.copy(sidebarWidth = sidebarWidth(command.width)) }
      is Command.SetPanelLensWidth -> mutableState.update { it.copy(panelLensWidth = command.width.coerceIn(PANEL_LENS_WIDTHS)) }
      is Command.SetSideLensWidth -> mutableState.update { it.copy(sideLensWidths = it.sideLensWidths + (command.id to command.width.coerceIn(SIDE_LENS_WIDTHS))) }
      is Command.SelectWorkspace -> select(command.id)
      is Command.SelectWorkspaceAt -> state.value.orderedWorkspaces().getOrNull(command.index)?.let { select(it.id) }
      is Command.NextWorkspace -> stepWorkspace(1)
      is Command.PreviousWorkspace -> stepWorkspace(-1)
      is Command.CloseWorkspace -> closeWorkspace(command.id)
      is Command.RenameWorkspace -> {
        val project = state.value.workspaces.firstOrNull { it.id == command.id }?.let(state.value::projectOf)
        if (project == null) mutableState.update { it.withWorkspaceRenamed(command.id, command.text) }
        else if (workspaceNameInput(command.text) != project.title) projectNotice("${project.title} is a project's title: change it with Edit Current… in the Project menu")
      }
      is Command.MoveWorkspace -> mutableState.update { it.withWorkspaceMoved(command.id, command.before) }
      is Command.MoveTab -> mutableState.update { it.withTabMoved(command.id, command.before) }
      is Command.SetLensFieldFocused -> mutableState.update { it.withOverlays { it.copy(focusedLensFields = if (command.focused) it.focusedLensFields + command.field else it.focusedLensFields - command.field) } }
      is Command.CreateTab -> createTab(command.tab, command.directory)
      is Command.ResumeAgent -> resumeAgent(command)
      is Command.OpenNewTabMenu -> {
        // Read outside update, which may run its block again when it races.
        val summary = orchestratorSummary(orchestratorFiles.read())
        mutableState.update { it.withOverlays { it.copy(floating = Floating.NewTabMenu(summary)) } }
      }
      is Command.CloseNewTabMenu -> mutableState.update { it.withOverlays { it.copy(floating = closeFloating(it.floating) { open -> open is Floating.NewTabMenu }) } }
      is Command.SelectTab -> selectTab(command.id)
      is Command.NextTab -> stepTab(1)
      is Command.PreviousTab -> stepTab(-1)
      is Command.NextWaitingTab -> state.value.nextWaitingTab()?.let(::selectTab)
      is Command.CloseTab -> requestCloseTab(command.id ?: state.value.shownWorkerTab?.id ?: state.value.currentWorkspace?.activeTab)
      is Command.StartRun -> startRun(command)
      is Command.SendToRun -> sendToRun(command.id, command.text, command.agentInFront)
      is Command.CloseRuns -> closeRuns(command.ids)
      is Command.CloseIdleWorkers -> closeRuns(state.value.idleWorkersOf(command.caller))
      is Command.AskRun -> changeRun(command.id) { it.asked(command.text) }
      is Command.AnswerRun -> changeRun(command.id) { it.answered(command.question, command.text) }
      is Command.TakeAnswer -> changeRun(command.id) { run -> if (run.question?.number == command.question) run.answerTaken() else run }
      is Command.HideWorker -> mutableState.update { it.copy(shownWorker = null) }
      is Command.ConfirmCloseTab -> state.value.overlays.pendingClose?.let {
        mutableState.update { it.withOverlays { it.copy(pendingClose = null) } }
        if (it.wholeTab) closeWholeTab(it.tab) else closeTab(it.tab)
      }
      is Command.CloseTabGroup -> requestClose(state.value.closeWholeTabRequest(command.id ?: state.value.currentWorkspace?.activeTab))
      is Command.SplitPane -> splitPane(command.axis, command.size)
      is Command.FocusPane -> state.value.currentWorkspace?.let { workspace ->
        workspace.splitOf(workspace.activeTab)?.let { neighbor(it.root, workspace.activeTab, command.direction) }?.let(::focusPane)
      }
      is Command.NextPane -> stepPane(1)
      is Command.PreviousPane -> stepPane(-1)
      is Command.ResizeSplit -> state.value.workspaceOf(command.id)?.let { replace(it.withSplitRoot(command.id) { root -> resized(root, command.path, command.ratio) }) }
      is Command.EqualizePanes -> state.value.currentWorkspace?.let { replace(it.withSplitRoot(it.activeTab, ::equalized)) }
      is Command.CancelCloseTab -> mutableState.update { it.withOverlays { it.copy(pendingClose = null) } }
      is Command.CloseTerminal -> if (command.id in state.value.terminals) host.close(command.id)
      is Command.Quit -> quit(keep = state.value.settings.keepProgramsOnQuit)
      is Command.QuitTheOtherWay -> quit(keep = !state.value.settings.keepProgramsOnQuit)
      is Command.ToggleShortcuts -> mutableState.update { it.withOverlays { it.copy(floating = toggleFloating(it.floating, Floating.Shortcuts)) } }
      is Command.HideShortcuts -> mutableState.update { it.withOverlays { it.copy(floating = closeFloating(it.floating) { open -> open == Floating.Shortcuts }) } }
      is Command.OpenSettings -> mutableState.update { it.withOverlays { it.copy(settingsWindow = command.page) } }
      is Command.CloseSettings -> mutableState.update { it.withOverlays { it.copy(settingsWindow = null) } }
      is Command.OpenAbout -> mutableState.update { it.withOverlays { it.copy(showingAbout = true) } }
      is Command.CloseAbout -> mutableState.update { it.withOverlays { it.copy(showingAbout = false) } }
      is Command.TogglePopup -> {
        val byThisClick = popupPressedAway?.let { (id, at) -> id == command.id && clock() - at < CLICK_MILLIS } == true
        popupPressedAway = null
        if (!byThisClick) mutableState.update { it.withOverlays { it.copy(floating = toggleFloating(it.floating, Floating.Popup(command.id))) } }
      }
      is Command.ClosePopupByPress -> {
        popupPressedAway = state.value.overlays.popupLens?.let { it to clock() }
        handle(Command.ClosePopup)
      }
      is Command.ClosePopup -> mutableState.update { it.withOverlays { it.copy(floating = closeFloating(it.floating) { open -> open is Floating.Popup || open is Floating.ActionQuestion }) } }
      is Command.RunAction -> Unit
      is Command.ShowActionQuestion -> mutableState.update { it.withOverlays { it.copy(floating = Floating.ActionQuestion(command.run)) } }
      is Command.HideActionQuestion -> mutableState.update { it.withOverlays { it.copy(floating = closeFloating(it.floating) { open -> open == Floating.ActionQuestion(command.run) }) } }
      is Command.TogglePanel -> mutableState.update { it.copy(panelHidden = !it.panelHidden) }
      is Command.WriteClipboard -> clipboard.write(command.text)
      is Command.ToggleSide -> mutableState.update { it.copy(sideLens = togglePopup(it.sideLens, command.id)) }
      is Command.ShowSide -> mutableState.update { it.copy(sideLens = command.id) }
      is Command.HideSide -> mutableState.update { it.copy(sideLens = closePopup(it.sideLens, command.id)) }
      is Command.SetFontFamily -> changeSettings { it.copy(fontFamily = command.family) }
      is Command.SetFontSize -> changeSettings { it.copy(fontSize = command.size) }
      is Command.SetInterfaceFontFamily -> changeSettings { it.copy(interfaceFontFamily = command.family) }
      is Command.SetInterfaceLetterSpacing -> changeSettings { it.copy(interfaceLetterSpacing = command.percent) }
      is Command.SetTheme -> {
        changeSettings { it.copy(theme = command.theme) }
        applyTheme()
      }
      is Command.SystemAppearance -> if (command.dark != state.value.systemDark) {
        mutableState.update { it.copy(systemDark = command.dark) }
        if (state.value.settings.theme == THEME_SYSTEM) applyTheme()
      }
      is Command.SetCopyOnSelect -> changeSettings { it.copy(copyOnSelect = command.on) }
      is Command.SetDockBadgeWaitingAgents -> changeSettings { it.copy(dockBadge = it.dockBadge.copy(waitingAgents = command.on)) }
      is Command.SetDockBadgeLenses -> changeSettings { it.copy(dockBadge = it.dockBadge.copy(lenses = command.on)) }
      is Command.SetSidebarLayout -> changeSettings { it.copy(sidebar = it.sidebar.copy(layout = command.layout)) }
      is Command.SetWorkspaceOrder -> changeSettings { it.copy(workspaceOrder = command.order) }
      is Command.SetWorkerPermission -> changeSettings { it.copy(workerPermissions = it.workerPermissions.orEmpty() + (command.agent to command.permission)) }
      is Command.SetRestoreWorkspaces -> setRestoreWorkspaces(command.on)
      is Command.SetKeepProgramsOnQuit -> changeSettings { it.copy(keepProgramsOnQuit = command.on) }
      is Command.SetKey -> changeSettings { it.copy(keys = setKey(it.keys, command.action, command.chord)) }
      is Command.ResetKey -> changeSettings { it.copy(keys = resetKey(it.keys, command.action)) }
      is Command.SetNotice -> changeSettings { it.copy(notices = it.notices.with(command.kind, it.notices[command.kind].copy(enabled = command.on))) }
      is Command.SetWorkerDoneNotice -> changeSettings { it.copy(notices = it.notices.copy(workerDone = command.on)) }
      is Command.SetSaveWorkerHistory -> changeSettings { it.copy(workers = it.workers.copy(saveHistory = command.on)) }
      is Command.SetSaveSchedulerHistory -> changeSettings { it.copy(scheduler = it.scheduler.copy(saveHistory = command.on)) }
      is Command.SchedulerFileRead -> readTasks(command.text, command.failure)
      is Command.OpenTaskForm -> changeTaskForm { open ->
        when {
          open == null -> taskForm(command.task)
          open.base == command.task -> open
          else -> open.copy(wanted = WantedTaskForm(command.task))
        }
      }
      is Command.CloseTaskForm -> closeTaskForm(state.value.overlays.taskForm?.base)
      is Command.KeepTaskForm -> changeTaskForm { it?.copy(wanted = null) }
      // Checked here as well as in the form, since the file can be read again between the two. The form goes only with a save that is taken: closed after one that is refused, it would drop what was typed with nothing kept.
      is Command.SchedulerSave -> if (state.value.scheduler.taskFormProblem(command.base, command.form) == null && saveTasks { it.withTask(command.base, command.form) }) closeTaskForm(command.base)
      is Command.SchedulerToggle -> saveTasks { file -> file.tasks.firstOrNull { it.name == command.task }?.let { file.withEnabled(it.name, !it.enabled) } ?: file }
      is Command.SchedulerRemove -> removeTask(command.task)
      is Command.SchedulerSaveFailed -> {
        changeScheduler { it.copy(saveFailure = command.message) }
        // The pane lists it; without the pane it would go unseen, as a task's form is saved from a window of its own.
        if (state.value.sideLens != SCHEDULER_SIDE) handle(Command.ShowLensNotice(SCHEDULER_NAME, command.message))
      }
      is Command.SchedulerFire -> command.names.forEach { fireTask(it, byHand = false) }
      is Command.SchedulerRunNow -> fireTask(command.task, byHand = true)
      is Command.ToggleScheduler -> mutableState.update { it.copy(sideLens = togglePopup(it.sideLens, SCHEDULER_SIDE)) }
      is Command.SetIdleWorkerLimit -> {
        changeSettings { it.copy(workers = it.workers.copy(idleLimit = command.limit)) }
        state.value.workers.keys.forEach(::closeIdleOverLimit)
      }
      is Command.SetNoticeSound -> {
        changeSettings { it.copy(notices = it.notices.with(command.kind, it.notices[command.kind].copy(sound = command.sound))) }
        command.sound?.let(sounds::play)
      }
      is Command.DismissNotice -> mutableState.update { state -> state.copy(notices = state.notices.filterNot { it.id == command.id }) }
      is Command.ShowLensNotice -> {
        val notice = LensNotice(NoticeId(nextLensNotice++), command.lens, command.text, command.label)
        mutableState.update { it.copy(lensNotices = (it.lensNotices + notice).takeLast(MAX_NOTICES)) }
      }
      is Command.DismissLensNotice -> mutableState.update { state -> state.copy(lensNotices = state.lensNotices.filterNot { it.id == command.id }) }
      is Command.OpenNotice -> state.value.notices.firstOrNull { it.id == command.id }?.let { notice ->
        mutableState.update { state -> state.copy(notices = state.notices - notice) }
        selectTab(notice.tab)
      }
      is Command.OpenFind -> openFind()
      is Command.SetFindQuery -> setFindQuery(command.query)
      is Command.FindNext -> stepFind(older = true)
      is Command.FindPrevious -> stepFind(older = false)
      is Command.CloseFind -> closeFind()
      is Command.TerminalFound -> state.value.overlays.find?.takeIf { it.terminal == command.id && it.query.isNotEmpty() }?.let { find ->
        mutableState.update { it.withOverlays { it.copy(find = find.copy(count = command.count)) } }
      }
      is Command.Copy -> state.value.active?.let(host::selectedText)?.let(clipboard::write)
      is Command.SelectionFinished -> if (state.value.settings.copyOnSelect) copySelection()
      is Command.Paste -> paste()
      is Command.ConfirmPaste -> state.value.overlays.pendingPaste?.let {
        mutableState.update { it.withOverlays { it.copy(pendingPaste = null) } }
        if (host.paste(it.id, it.text, allowUnsafe = true) == PasteResult.PASTED) mutableState.update { state -> state.withTypedIn(it.id) }
      }
      is Command.DropFiles -> dropFiles(command.id, command.paths)
      is Command.CancelPaste -> mutableState.update { it.withOverlays { it.copy(pendingPaste = null) } }
      is Command.TerminalExited -> exited(command.id)
      is Command.TerminalStatus -> reportStatus(command.id, command.status, command.shellInFront)
      is Command.TerminalTitle -> retitle(command.id, command.title)
      is Command.TerminalDirectory -> change(command.id) {
        it.copy(directory = workingDirectory(command.reported), directoryHost = directoryHost(command.reported))
      }
      is Command.TerminalPlaces -> placed(command.places)
      is Command.TerminalTyped -> mutableState.update { it.withTypedIn(command.id) }
      is Command.TerminalPrompt -> change(command.id) { it.copy(agent = it.agent.programEnded()) }
      is Command.TerminalReplay -> replay(command.id, command.events)
      is Command.TerminalForeground -> foregroundChanged(command.id, command.process, command.isShell, clock())
      is Command.WindowFocus -> mutableState.update { it.copy(windowFocused = command.focused) }
    }
  }

  private fun savesLayout(): Boolean = hasOpened && state.value.let { !it.quitting && it.settings.restoreWorkspaces }

  private fun currentLayout(): SavedLayout {
    val state = state.value.withoutSchedulerWorkspace()
    return savedLayout(state) { id ->
      val probe = host.probe(id)
      state.terminals[id]?.let { it.unreachable ?: savedTab(it, probe, hostName, agentSessions).copy(live = probe?.live) } ?: SavedTab()
    }
  }

  private fun markActiveSeen() {
    val state = state.value
    if (!state.windowFocused) return
    val workspace = state.currentWorkspace
    val panes = state.shownPanes.toHashSet()
    val shown = workspace?.tabs.orEmpty().filter { it.id in panes }.map { it.terminal } + listOfNotNull(state.active)
    shown.distinct().filter { state.terminals[it]?.agent?.hasUnread == true }.forEach { id -> change(id) { it.copy(agent = it.agent.seen()) } }
  }

  private fun createWorkspace(size: GridSize?, byUser: Boolean = true, directory: String? = null) {
    val tab = Tab(TabId(nextTab++), startTerminal(size, directory))
    val workspace = Workspace(WorkspaceId(nextWorkspace++), listOf(tab), tab.id, updateRank = if (byUser) state.value.nextUpdateRank() else 0)
    mutableState.update { it.copy(workspaces = it.workspaces + workspace, activeWorkspace = workspace.id, shownWorker = null) }
    hasOpened = true
  }

  private fun saveProject(project: Project): Boolean {
    if (!projectFiles.save(project)) {
      val failed = "Nikol could not save ${project.title}"
      changeProjectForm { it?.copy(problem = failed) }
      return false
    }
    changeProjectForm { null }
    mutableState.update { it.copy(projects = it.projects.with(project)) }
    return true
  }

  // A line break in a folder that OSC 7 reported would add a repository to the form out of the user's sight, so only a folder the form would take as one is used.
  private fun projectForm(id: ProjectId?): OpenProjectForm = OpenProjectForm(id, folder = if (id == null) shownFolder() else null)

  /** The folder of the terminal on screen for a form to start with, or null when it is not known to be one on this Mac that a form would take. */
  fun shownFolder(): String? {
    val shown = state.value.active ?: return null
    return state.value.terminals[shown]?.let { tabDirectoryFrom(it, host.directory(shown), hostName) }?.takeIf(::isRepositoryPath)
  }

  private fun changeProjectForm(change: (OpenProjectForm?) -> OpenProjectForm?) = mutableState.update { it.withOverlays { it.copy(projectForm = change(it.projectForm)) } }

  private fun projectNotice(text: String) = handle(Command.ShowLensNotice(PROJECTS_NAME, text))

  private fun openProject(id: ProjectId) {
    // Before the saved workspaces are back, the project may be in one of them: opened now, it would have two orchestrators writing the same notes.
    if (restoring || !hasOpened) {
      waitingForRestore += Command.OpenProject(id)
      return
    }
    val open = state.value.workspaceOfProject(id)
    if (open != null && state.value.hasOrchestrator(open, clock())) return select(open.id)
    val project = state.value.projects.firstOrNull { it.id == id } ?: return
    val input = projectInput(project, projectFiles.role()) ?: return
    val directory = folderOf(project.repositories.first(), projectFiles.folders(id).home)
    val tab = Tab(TabId(nextTab++), startTerminal(null, directory, input = input))
    val opened = WorkspaceProject(id, tab.id, clock())
    if (open != null) {
      replace(open.withTab(tab).copy(project = opened))
      select(open.id)
    } else {
      val workspace = Workspace(WorkspaceId(nextWorkspace++), listOf(tab), tab.id, updateRank = state.value.nextUpdateRank(), project = opened)
      mutableState.update { it.copy(workspaces = it.workspaces + workspace, activeWorkspace = workspace.id) }
    }
    mutableState.update { it.copy(shownWorker = null) }
  }

  // Null when the orchestrator cannot start, and then a notice says why.
  private fun projectInput(project: Project, role: ProjectRole): String? {
    val reason = when (role) {
      is ProjectRole.Unreadable -> role.reason
      is ProjectRole.Found -> when (val plan = projectLaunch(project, role.role, projectFiles.folders(project.id))) {
        is OrchestratorPlan.Refused -> plan.reason
        is OrchestratorPlan.Ready -> if (projectFiles.writeLaunch(project.id, plan.launch.files)) return plan.launch.input else "Nikol could not write the files it starts the orchestrator with"
      }
    }
    projectNotice("Could not start ${project.title}: $reason")
    return null
  }

  // A project whose file is gone leaves an ordinary workspace.
  private fun SavedLayout.withKnownProjects(): SavedLayout {
    val known = state.value.projects.mapTo(HashSet()) { it.id.value }
    return copy(workspaces = workspaces.map { if (it.project == null || it.project.id in known) it else it.copy(project = null) })
  }

  private fun restore(saved: SavedLayout, size: GridSize?) {
    val normalized = saved.normalized().withKnownProjects()
    normalized.sidebarWidth?.let { width -> mutableState.update { it.copy(sidebarWidth = width) } }
    mutableState.update { it.copy(projectsBelow = normalized.projectsBelow) }
    val agents = state.value.settings.workerAgents()
    val claimed = state.value.runs.keys.mapTo(HashSet()) { it.value }
    // Read once for all projects, and only when one comes back.
    val role by lazy { projectFiles.role() }
    val plan = restorePlan(
      normalized,
      normalized.keptTabs(host.kept()),
      claimed,
      resumeScripts::isRunFolder,
      workerInput = { workerResumeInput(it, agents, resumeScripts) },
      projectInput = { id -> state.value.projects.firstOrNull { it.id.value == id }?.let { projectInput(it, role) } },
    )
    host.discard(plan.discard)
    if (plan.reattach.isEmpty()) return restoreTabs(plan, size)
    // Tabs are made once every attach has ended rather than each waiting for its own here, on the UI thread, where a slow server would hold the window.
    restoring = true
    host.prepare(plan.reattach, size) { post { run(Command.RestoreTabs(plan, size)) } }
  }

  private fun restoreTabs(plan: RestorePlan, size: GridSize?) {
    restoring = false
    // A quit while the attaches ran leaves the kept programs and the saved layout for the next launch.
    if (state.value.quitting) return
    openRestoredTabs(plan, size)
    runWaiting()
  }

  private fun runWaiting() = waitingForRestore.toList().also { waitingForRestore.clear() }.forEach(::handle)

  private fun openRestoredTabs(plan: RestorePlan, size: GridSize?) {
    if (plan.layout.workspaces.isEmpty()) return createWorkspace(size)
    val agents = state.value.settings.workerAgents()
    val runs = ArrayList<AgentRun>()
    val workspaces = plan.layout.workspaces.zip(plan.tabs) { workspace, planned ->
      val tabs = planned.map { Tab(TabId(nextTab++), restoredTerminal(it, size), it.saved.updateRank) }
      val ids = tabs.map { it.id }
      val restored = Workspace(WorkspaceId(nextWorkspace++), tabs, tabs[workspace.activeOrCaller()].id, workspace.name, workspace.splits.mapNotNull { it.toSplit(ids) }, workspace.updateRank, workspace.project?.let { open -> WorkspaceProject(ProjectId(open.id), open.orchestratorTab?.takeIf { planned[it].start.runsOrchestrator }?.let(ids::get), clock()) }).let { it.focusing(it.activeTab) }
      planned.forEachIndexed { index, tab ->
        tab.run?.let { run -> runs += restoredRun(run, tabs[index], restored, tabs[run.callerTab], agents, running = tab.start is TabStart.Reattach) }
      }
      restored
    }
    val nextRun = maxOf(plan.layout.nextRun ?: 1, (runs.maxOfOrNull { it.id.value } ?: 0) + 1)
    mutableState.update { state ->
      state.copy(
        workspaces = state.workspaces + workspaces,
        activeWorkspace = workspaces[plan.layout.activeWorkspace].id,
        runs = state.runs + runs.associateBy { it.id },
        nextRun = maxOf(state.nextRun, nextRun),
      )
    }
    hasOpened = true
    // Restored workers come back idle without becoming idle, so until another of their caller's workers does, nothing else would close the ones over the limit.
    runs.mapNotNull { it.caller }.distinct().forEach(::closeIdleOverLimit)
  }

  private fun restoredTerminal(tab: RestoredTab, size: GridSize?): TerminalId {
    val saved = tab.saved
    return when (val start = tab.start) {
      is TabStart.Reattach -> startTerminal(size, saved.directory, input = null, worker = saved.worker, live = start.live)
      TabStart.Unreachable -> startTerminal(size, saved.directory, input = null, worker = saved.worker, unreachable = saved)
      is TabStart.Project -> startTerminal(size, saved.directory, input = start.input)
      is TabStart.Fresh -> startTerminal(size, saved.directory, saved.agent, input = start.input, worker = saved.worker)
    }
  }

  // A worker that kept running is not restored: its agent never stopped, and it reports and is sent to as before the quit.
  private fun restoredRun(run: SavedRun, tab: Tab, workspace: Workspace, caller: Tab, agents: Map<String, AgentDefinition>, running: Boolean) = AgentRun(
    RunId(run.id),
    run.agent,
    tab.id,
    tab.terminal,
    run.folder,
    agents[run.agent]?.reportsStatus ?: true,
    phaseSince = clock(),
    workspace = workspace.id,
    caller = caller.id,
    model = run.model,
    effort = run.effort,
    directory = run.directory,
    restored = !running,
    role = run.role,
    timed = false,
  )

  private fun createTab(launch: NewTab, given: String? = null) {
    mutableState.update { it.withOverlays { it.copy(floating = closeFloating(it.floating) { open -> open is Floating.NewTabMenu }) } }
    val workspace = state.value.currentWorkspace ?: return
    val shown = workspace.activeTerminal
    // The directory alone: a full probe also asks a kept tab's server for its foreground program, a round trip the window would wait for.
    val directory = given ?: state.value.terminals[shown]?.let { tabDirectoryFrom(it, host.directory(shown), hostName) }
    val input = if (launch == NewTab.Orchestrator) orchestratorInput() ?: return else launchInput(launch)
    val tab = Tab(TabId(nextTab++), startTerminal(null, directory, input = input))
    replace(workspace.withTab(tab))
    mutableState.update { it.copy(shownWorker = null) }
  }

  private fun resumeAgent(command: Command.ResumeAgent) {
    val tab = Tab(TabId(nextTab++), startTerminal(null, command.directory, agent = command.agent))
    val workspace = command.workspace?.let { id -> state.value.workspaces.firstOrNull { it.id == id } }
    if (workspace == null) {
      val opened = Workspace(WorkspaceId(nextWorkspace++), listOf(tab), tab.id, updateRank = state.value.nextUpdateRank())
      mutableState.update { it.copy(workspaces = it.workspaces + opened, activeWorkspace = opened.id, shownWorker = null) }
      return
    }
    replace(workspace.withTab(tab))
    select(workspace.id)
    mutableState.update { it.copy(shownWorker = null) }
  }

  // Null when nothing opens, and then the menu comes back with the reason under Orchestrate with Agents.
  private fun orchestratorInput(): String? {
    val reason = when (val plan = orchestratorLaunch(state.value.settings, orchestratorFiles.read(), orchestratorFiles.folder)) {
      is OrchestratorPlan.Refused -> plan.reason
      is OrchestratorPlan.Ready -> if (orchestratorFiles.write(plan.launch.files)) return plan.launch.input else
        "Nikol could not write the orchestrator's files in ${orchestratorFiles.folder}"
    }
    mutableState.update { it.withOverlays { it.copy(floating = Floating.NewTabMenu(reason)) } }
    return null
  }

  private fun startRun(command: Command.StartRun) {
    val workspace = state.value.workspaceOfTerminal(command.caller) ?: return
    val after = workspace.tabs.first { it.terminal == command.caller }.id
    val input = workerInput(command.script) ?: return
    val tab = Tab(TabId(nextTab++), startTerminal(null, command.directory, input = input, worker = true))
    replace(workspace.withTabAfter(tab, after))
    val run = AgentRun(
      command.id,
      command.agent,
      tab.id,
      tab.terminal,
      command.folder,
      command.reportsStatus,
      phaseSince = clock(),
      workspace = workspace.id,
      caller = after,
      model = command.model,
      effort = command.effort,
      directory = command.directory,
      savesSession = command.savesSession,
      role = command.role?.takeIf(::isSavedRoleName),
      task = command.task?.let(::taskSummary),
      startedAt = wallClock(),
    )
    mutableState.update { it.copy(runs = it.runs + (run.id to run)) }
  }

  // Typed into a shell, the text would run as a command.
  // The system is asked as well as the state, which learns that the agent has exited up to a second late: by the sender rather than here on the UI thread,
  // since for a kept tab it is a round trip to the terminal server, and by the host again before it types.
  private fun sendToRun(id: RunId, text: String, agentInFront: Boolean) {
    val run = state.value.runs[id] ?: return
    if (!state.value.runAgentInFront(run)) return
    if (!agentInFront) return
    host.submit(run.terminal, text)
    mutableState.update { it.copy(runs = it.runs + (id to run.sent(clock(), wallClock(), taskSummary(text)))) }
  }

  private fun changeRun(id: RunId, transform: (AgentRun) -> AgentRun) {
    val run = state.value.runs[id] ?: return
    mutableState.update { it.copy(runs = it.runs + (id to transform(run))) }
  }

  private fun changeRuns(terminal: TerminalId, checksIdle: Boolean = true, transform: (AgentRun) -> AgentRun) {
    if (state.value.runs.values.none { it.terminal == terminal }) return
    val before = state.value.runs.values.filter { it.terminal == terminal }
    mutableState.update { state -> state.copy(runs = state.runs.mapValues { (_, run) -> if (run.terminal == terminal) transform(run) else run }) }
    if (checksIdle) before.filter { !it.idle && state.value.runs[it.id]?.idle == true }.mapNotNull { it.caller }.distinct().forEach(::closeIdleOverLimit)
  }

  // Checked when a worker becomes idle rather than on every change of state: only then can the count of idle workers grow.
  private fun closeIdleOverLimit(caller: TabId) {
    val over = state.value.idleWorkersOverLimit(caller, state.value.settings.workers.idleLimit)
    if (over.isNotEmpty()) closeRuns(over)
  }

  private fun startTerminal(
    size: GridSize?,
    directory: String?,
    agent: SavedAgent? = null,
    input: String? = agent?.resumeInput(),
    worker: Boolean = false,
    live: String? = null,
    unreachable: SavedTab? = null,
  ): TerminalId {
    val id = TerminalId(nextTerminal++)
    val info = TerminalInfo(
      restoredAgent = agent?.takeIf { input != null },
      restoredTitle = agent?.title?.takeIf { input != null }?.let { RestoredTitle(it, agent.app) },
      worker = worker,
      unreachable = unreachable,
    )
    mutableState.update { it.copy(terminals = it.terminals + (id to info)) }
    val waiting = TerminalEventQueue()
    host.create(id, size, directory, input, live) { event ->
      if (waiting.add(event)) post { runAll(waiting.take().map { commandOf(id, it) }) }
    }
    return id
  }

  // A command that throws must not take the ones after it along, the terminal's exit among them, which would leave a tab that never closes; the first failure is still thrown, as when each had a call of its own.
  private fun runAll(commands: List<Command>) {
    var failure: RuntimeException? = null
    for (command in commands) {
      try {
        run(command)
      } catch (e: RuntimeException) {
        if (failure == null) failure = e
      }
    }
    failure?.let { throw it }
  }

  private fun commandOf(id: TerminalId, event: TerminalEvent): Command = when (event) {
    is TerminalEvent.Exited -> Command.TerminalExited(id, event.code)
    is TerminalEvent.StatusReported -> Command.TerminalStatus(id, event.status, event.shellInFront)
    is TerminalEvent.TitleChanged -> Command.TerminalTitle(id, event.title)
    is TerminalEvent.DirectoryChanged -> Command.TerminalDirectory(id, event.reported)
    is TerminalEvent.PromptStarted -> Command.TerminalPrompt(id)
    is TerminalEvent.ForegroundChanged -> Command.TerminalForeground(id, event.process, event.isShell)
    is TerminalEvent.FindCounted -> Command.TerminalFound(id, event.count)
    is TerminalEvent.Replayed -> Command.TerminalReplay(id, event.events)
  }

  // shellInFront comes from the system rather than the state, which learns of a new foreground up to a second late.
  private fun reportStatus(id: TerminalId, status: ProgramStatus, shellInFront: Boolean) {
    val before = state.value.terminals[id]?.agent ?: return
    val clears = status.state == ProgramStatus.State.CLEAR
    if (!takesStatus(clears, shellInFront = !clears && shellInFront)) return
    takeStatus(id, status, wallClock(), clock())
    val after = state.value.terminals.getValue(id).agent
    // Not in takeStatus, which also takes the reports replayed at a launch: those would move workspaces at every launch.
    if (agentStopped(before, after)) mutableState.update { it.withAgentStopped(id) }
    notify(id, noticesBetween(before, after))
  }

  private fun takeStatus(id: TerminalId, status: ProgramStatus, wallTime: Long, time: Long, checksIdle: Boolean = true) {
    val order = nextReport++
    val stoppedBeforeRestart = state.value.terminals[id]?.restoredAgent?.since?.takeIf { status.state != ProgramStatus.State.WORKING }
    change(id) {
      it.copy(
        agent = it.agent.report(status, order, stoppedBeforeRestart ?: wallTime),
        restoredAgent = null,
        // Also checked against the state: a program that ends before nikol sees it in the foreground would never reset the mark.
        agentReportedSinceShell = it.agentReportedSinceShell || (status.state != ProgramStatus.State.CLEAR && !it.foregroundIsShell),
      )
    }
    changeRuns(id, checksIdle) { it.reported(status, order, time) }
  }

  private fun foregroundChanged(id: TerminalId, process: String, isShell: Boolean, time: Long, replayed: Boolean = false, closesWorkers: Boolean = true) {
    val before = state.value.terminals[id]
    change(id) {
      it.copy(
        process = process,
        foregroundIsShell = isShell,
        agentReportedSinceShell = it.agentReportedSinceShell && !isShell,
        agent = if (isShell) it.agent.programEnded() else it.agent,
      )
    }
    changeRuns(id, checksIdle = !replayed) { it.foreground(isShell, time) }
    if (id in state.value.scheduler.terminals) changeScheduler { scheduler -> scheduler.copy(runs = scheduler.runs.map { if (it.terminal == id) it.foreground(isShell, wallClock()) else it }) }
    // Only an agent heard from before the shell came back counts: nikol typed into the shell, and a restored tab before its resume, also go back to it.
    if (closesWorkers && isShell && before?.agentReportedSinceShell == true) {
      closeWorkersOf(id)
    }
    if (closesWorkers && before != null) mutableState.update { it.withForegroundOfProject(id, before, isShell, time) }
  }

  // The server took reports only while a program was in front, as reportStatus does, so they are not checked again; the program in front now says nothing of then.
  // What came before nikol last showed the terminal is marked seen and makes no notice; what came after makes the notices it would have made, once.
  private fun replay(id: TerminalId, events: List<PastEvent>) {
    if (id !in state.value.terminals) return
    val seenUntil = events.indexOfLast { it is PastEvent.Detached }
    var before = state.value.terminals.getValue(id).agent
    events.forEachIndexed { index, event ->
      val time = clock() - event.ageMillis
      when (event) {
        is PastEvent.Status -> takeStatus(id, event.status, wallClock() - event.ageMillis, time, checksIdle = false)
        is PastEvent.Prompt -> change(id) { it.copy(agent = it.agent.programEnded()) }
        is PastEvent.Foreground -> foregroundChanged(id, event.process, event.isShell, time, replayed = true, closesWorkers = index > seenUntil)
        is PastEvent.Detached -> Unit
      }
      if (index == seenUntil) {
        change(id) { it.copy(agent = it.agent.seen()) }
        before = state.value.terminals[id]?.agent ?: return
      }
    }
    state.value.terminals[id]?.let { notify(id, noticesBetween(before, it.agent)) }
    // Only where the runs stand after the whole log counts toward the idle limit, as it would have had nikol watched.
    state.value.runs.values.filter { it.terminal == id && it.idle }.mapNotNull { it.caller }.distinct().forEach(::closeIdleOverLimit)
  }

  private fun notify(terminal: TerminalId, found: List<FoundNotice>) {
    if (found.isEmpty()) return
    val shown = terminalNotices(state.value, terminal, found, nextNotice) ?: return
    nextNotice += shown.notices.size
    mutableState.update { it.copy(notices = (it.notices + shown.notices).takeLast(MAX_NOTICES)) }
    val kind = shown.sound ?: return
    val sound = state.value.settings.notices[kind].sound ?: return
    if (soundLimit.plays(terminal, kind, clock())) sounds.play(sound)
  }


  private fun select(id: WorkspaceId) {
    if (state.value.workspaces.any { it.id == id }) mutableState.update { it.copy(activeWorkspace = id, shownWorker = it.shownWorker.takeIf { _ -> it.activeWorkspace == id }) }
  }

  private fun stepWorkspace(by: Int) {
    stepped(state.value.orderedWorkspaces().map { it.id }, state.value.activeWorkspace, by)?.let(::select)
  }

  private fun selectTab(id: TabId) {
    val workspace = state.value.workspaceOf(id) ?: return
    val caller = if (id in state.value.workerTabs) state.value.runs.values.first { it.tab == id }.caller else null
    replace(workspace.focusing(caller ?: id))
    select(workspace.id)
    mutableState.update { it.copy(shownWorker = if (caller != null) id else null) }
  }

  private fun stepTab(by: Int) {
    val workspace = state.value.currentWorkspace ?: return
    val items = state.value.barItems(workspace)
    val current = items.firstOrNull { workspace.activeTab in it.panes }?.focused
    stepped(items.map { it.focused }, current, by)?.let { tab ->
      replace(workspace.focusing(tab))
      mutableState.update { it.copy(shownWorker = null) }
    }
  }

  private fun requestCloseTab(id: TabId?) = requestClose(state.value.closeRequest(id))

  private fun requestClose(request: CloseRequest) {
    when (request) {
      is CloseRequest.Ignored -> Unit
      is CloseRequest.Ask -> mutableState.update { it.withOverlays { it.copy(pendingClose = PendingClose(request.tab, request.wholeTab)) } }
      is CloseRequest.Close -> if (request.wholeTab) closeWholeTab(request.tab) else closeTab(request.tab)
    }
  }

  private fun closeWholeTab(id: TabId) {
    state.value.workspaceOf(id)?.panesOf(id)?.forEach(::closeTab)
  }

  private fun splitPane(axis: Axis, given: GridSize?) {
    val workspace = state.value.currentWorkspace ?: return
    val size = given ?: host.size(workspace.activeTerminal)
    if (size == null || !canSplit(size, axis, MINIMUM_PANE)) return
    val target = workspace.activeTab
    if (target in state.value.workerTabs) return
    val terminal = workspace.activeTerminal
    val directory = state.value.terminals[terminal]?.let { tabDirectoryFrom(it, host.directory(terminal), hostName) }
    val half = if (axis == Axis.HORIZONTAL) GridSize(size.cols / 2, size.rows) else GridSize(size.cols, size.rows / 2)
    val pane = Tab(TabId(nextTab++), startTerminal(half, directory))
    replace(state.value.currentWorkspace!!.withPane(target, axis, pane))
    mutableState.update { it.copy(shownWorker = null) }
  }

  private fun focusPane(id: TabId) {
    val workspace = state.value.workspaceOf(id) ?: return
    replace(workspace.focusing(id))
    mutableState.update { it.copy(shownWorker = null) }
  }

  private fun stepPane(by: Int) {
    val workspace = state.value.currentWorkspace ?: return
    val split = workspace.splitOf(workspace.activeTab) ?: return
    stepped(split.root.leaves, workspace.activeTab, by)?.let(::focusPane)
  }

  // The workers leave the state with their caller rather than at their own exit, so that none is an ordinary tab in between, to be shown or saved.
  private fun closeTab(id: TabId) {
    val terminal = state.value.workspaceOf(id)?.tabs?.first { it.id == id }?.terminal ?: return
    val workers = state.value.workersOf(id)
    mutableState.update { it.withoutTabs(workers).withoutTab(id) }
    quitIfEmpty()
    (workers.map { it.terminal } + terminal).forEach { run(Command.CloseTerminal(it)) }
  }

  // Without the confirmation Cmd+W asks for: the agent that started the runs decided, and a dialog nobody watches would hold its close.
  // The runs stay in the state, so that a wait still prints their reports.
  private fun closeRuns(ids: List<RunId>) {
    val terminals = ids.mapNotNullTo(HashSet()) { state.value.runs[it]?.terminal }
    val workers = state.value.workspaces.flatMap { workspace -> workspace.tabs.filter { it.terminal in terminals } }
    if (workers.isEmpty()) return
    mutableState.update { it.withoutTabs(workers) }
    workers.forEach { run(Command.CloseTerminal(it.terminal)) }
  }

  private fun closeWorkersOf(caller: TerminalId) {
    val tab = state.value.tabOf(caller) ?: return
    val workers = state.value.workersOf(tab)
    if (workers.isEmpty()) return
    mutableState.update { it.withoutTabs(workers) }
    workers.forEach { run(Command.CloseTerminal(it.terminal)) }
  }

  private fun replace(workspace: Workspace) {
    mutableState.update { state -> state.copy(workspaces = state.workspaces.map { if (it.id == workspace.id) workspace else it }) }
  }

  private fun closeWorkspace(id: WorkspaceId) {
    val workspace = state.value.workspaces.firstOrNull { it.id == id } ?: return
    mutableState.update { it.withoutWorkspace(workspace) }
    quitIfEmpty()
    workspace.tabs.forEach { run(Command.CloseTerminal(it.terminal)) }
  }

  // The scheduler's workspace does not count: its runs are Nikol's, and with every workspace of the user's closed Nikol quits as it did before.
  private fun quitIfEmpty() {
    val scheduler = state.value.scheduler.workspace
    if (state.value.workspaces.none { it.id != scheduler }) quit(keep = false)
  }

  private fun setRestoreWorkspaces(on: Boolean) {
    if (on == state.value.settings.restoreWorkspaces) return
    changeSettings { it.copy(restoreWorkspaces = on) }
    if (on) layoutSaver.changed() else layoutSaver.discard()
  }

  private fun changeSettings(transform: (Settings) -> Settings) {
    val current = state.value.settings
    val next = transform(current).normalized()
    if (next == current) return
    mutableState.update { it.copy(settings = next) }
    if (state.value.settingsLoad != SettingsLoad.UNREADABLE) saveSettings(next)
  }

  // Not cached: choosing a theme file again is how edits made to it are picked up.
  private fun applyTheme() {
    val current = state.value
    val resolved = resolveTheme(current.settings.theme, current.systemDark, themeFiles::read)
    mutableState.update { it.copy(theme = resolved.theme, themeProblem = resolved.problem) }
    if (resolved.theme !== appliedTheme) {
      appliedTheme = resolved.theme
      host.setTheme(resolved.theme)
    }
  }

  private fun openFind() {
    val terminal = state.value.active ?: return
    val open = state.value.overlays.find
    val find = if (open?.terminal == terminal) open.copy(focusRequest = open.focusRequest + 1) else FindBar(terminal)
    mutableState.update { it.withOverlays { it.copy(find = find) } }
  }

  private fun setFindQuery(query: String) {
    val find = state.value.overlays.find?.takeIf { it.query != query } ?: return
    mutableState.update { it.withOverlays { it.copy(find = find.copy(query = query, count = FindCount.NONE)) } }
    host.find(find.terminal, query)
  }

  private fun stepFind(older: Boolean) {
    state.value.overlays.find?.takeIf { it.query.isNotEmpty() }?.let { host.findStep(it.terminal, older) }
  }

  private fun closeFind() {
    val find = state.value.overlays.find ?: return
    mutableState.update { it.withOverlays { it.copy(find = null) } }
    host.find(find.terminal, null)
  }

  // A blank selection is skipped so that a stray click never wipes what another app put on the clipboard.
  private fun copySelection() {
    state.value.active?.let(host::selectedText)?.takeIf { it.isNotBlank() }?.let(clipboard::write)
  }

  // Ignored while one waits, as a close is: the alert shows a moment after the key, and a paste in between would replace the one
  // the first alert answers for.
  private fun paste() {
    if (state.value.overlays.pendingPaste != null) return
    val id = state.value.active ?: return
    val text = clipboard.read()?.takeIf { it.isNotEmpty() } ?: return
    pasteInto(id, text)
  }

  // Nothing is typed when one path cannot be: typing the rest would leave a command line that looks whole and is not.
  // The host's own check is not enough for a file's name, chosen by whoever made the file: it stops only a line end outside a bracketed paste
  // and the sequence that ends one, and lets Escape or Ctrl+C through.
  private fun dropFiles(id: TerminalId, paths: List<String>) {
    if (id !in state.value.terminals || !paths.all(::isTypablePath)) return
    val text = droppedPathsText(paths).ifEmpty { return }
    pasteInto(id, text)
  }

  private fun pasteInto(id: TerminalId, text: String) {
    if (state.value.overlays.pendingPaste != null) return
    when (host.paste(id, text, allowUnsafe = false)) {
      PasteResult.PASTED -> mutableState.update { it.withTypedIn(id) }
      PasteResult.REJECTED -> mutableState.update { it.withOverlays { it.copy(pendingPaste = PendingPaste(id, text)) } }
      PasteResult.NOTHING -> Unit
    }
  }

  private fun exited(id: TerminalId) {
    if (id !in state.value.terminals) return
    val workers = state.value.tabOf(id)?.let { state.value.workersOf(it) }.orEmpty()
    mutableState.update { it.withoutTabs(workers).afterExit(id) }
    if (id in state.value.scheduler.terminals) changeScheduler { scheduler -> scheduler.copy(runs = scheduler.runs.filter { it.terminal != id }) }
    quitIfEmpty()
    host.release(id)
    soundLimit.forget(id)
    workers.forEach { run(Command.CloseTerminal(it.terminal)) }
  }

  // Saved before the terminals close: agent sessions can only be found while the agents run, and each exit that follows removes a tab.
  // Programs are kept only with the layout saved: without it no tab would come back to them, and they would be ended at the next launch.
  private fun quit(keep: Boolean) {
    if (state.value.quitting) return
    val saves = savesLayout()
    if (saves) layoutSaver.saveNow(currentLayout())
    mutableState.update { it.copy(quitting = true) }
    // Scheduled runs end with Nikol also when other programs are kept: their tabs are not saved, so nothing would come back to them.
    if (keep && saves) {
      state.value.scheduler.terminals.forEach(host::close)
      host.keepOnQuit()
    } else {
      state.value.terminals.keys.forEach(host::close)
    }
  }

  private fun placed(places: Map<TerminalId, PanePlace?>) {
    mutableState.update { state ->
      val known = places.filterKeys { it in state.terminals }
      if (known.isEmpty()) return@update state
      state.copy(terminals = state.terminals + known.mapValues { (id, place) -> state.terminals.getValue(id).copy(place = place) })
    }
  }

  // Every reader of a terminal's title takes it through titleTopic, so a title that differs only in an agent's spinner glyph changes nothing shown
  // and is not stored: storing it would make a new state several times a second for each working agent, and wake everything that follows the state.
  private fun retitle(id: TerminalId, title: String) {
    val before = state.value.terminals[id]?.title ?: return
    if (before == title || titleTopic(before) == titleTopic(title)) return
    change(id) { it.copy(title = title) }
  }

  private fun change(id: TerminalId, transform: (TerminalInfo) -> TerminalInfo) {
    mutableState.update { state ->
      val info = state.terminals[id] ?: return@update state
      state.copy(terminals = state.terminals + (id to transform(info).followingRestoredTitle(info)))
    }
  }

  private fun changeScheduler(transform: (SchedulerState) -> SchedulerState) {
    mutableState.update { it.copy(scheduler = transform(it.scheduler)) }
  }

  // Not written while the file could not be read or is not a task list: the write would replace what the user has there with the tasks Nikol knows.
  private fun saveTasks(transform: (TaskFile) -> TaskFile): Boolean {
    val before = state.value.scheduler
    if (before.unchangeable != null) return false
    val next = transform(before.file)
    if (next == before.file) return true
    changeScheduler { it.copy(file = next, saveFailure = null) }
    val text = next.text()
    savedTaskTexts.addLast(text)
    // Bounded for saves that failed, whose text is never read back.
    if (savedTaskTexts.size > MAX_UNREAD_SAVES) savedTaskTexts.removeFirst()
    schedulerFiles.save(text)
    return true
  }

  // Not for a file that cannot be changed or a task that is gone: the form could save nothing, or would add the task again under a name the user never typed.
  private fun taskForm(base: String?): OpenTaskForm? {
    val scheduler = state.value.scheduler
    if (scheduler.unchangeable != null || (base != null && scheduler.file.tasks.none { it.name == base })) return null
    return OpenTaskForm(base, folder = if (base == null) shownFolder()?.let { shortFolder(it, schedulerFiles.home) } else null)
  }

  /** Closes the form of [base] when that is the one open; the form another task waits for opens in its place. */
  private fun closeTaskForm(base: String?) = changeTaskForm { open -> if (open == null || open.base != base) open else open.wanted?.let { taskForm(it.base) } }

  private fun changeTaskForm(change: (OpenTaskForm?) -> OpenTaskForm?) = mutableState.update { it.withOverlays { it.copy(taskForm = change(it.taskForm)) } }

  // A read of what Nikol saved itself is skipped, also of a save that a later one has replaced: taken, it would bring back the tasks as they were before the later save.
  private fun readTasks(text: String?, failure: String?) {
    val own = text?.let(savedTaskTexts::indexOf) ?: -1
    if (own >= 0) return repeat(own + 1) { savedTaskTexts.removeFirst() }
    changeScheduler {
      if (failure != null) return@changeScheduler it.copy(readFailure = failure)
      val file = TaskFile.parse(text)
      val names = file.tasks.mapTo(HashSet()) { task -> task.name }
      it.copy(file = file, readFailure = null, fired = it.fired.filterKeys(names::contains))
    }
  }

  private fun removeTask(name: String) {
    saveTasks { it.withoutTask(name) }
    if (state.value.scheduler.file.tasks.any { it.name == name }) return
    closeTaskForm(name)
    val terminals = state.value.scheduler.runs.filter { it.task == name }.mapTo(HashSet()) { it.terminal }
    closeTerminalTabs(terminals)
    changeScheduler { it.copy(fired = it.fired - name) }
  }

  private fun closeTerminalTabs(terminals: Set<TerminalId>) {
    val tabs = state.value.workspaces.flatMap { workspace -> workspace.tabs.filter { it.terminal in terminals } }
    if (tabs.isEmpty()) return
    mutableState.update { it.withoutTabs(tabs) }
    tabs.forEach { run(Command.CloseTerminal(it.terminal)) }
  }

  private fun fireTask(name: String, byHand: Boolean) {
    val scheduler = state.value.scheduler
    val task = scheduler.file.tasks.firstOrNull { it.name == name } ?: return
    if (!byHand && !task.enabled) return
    val live = liveRun(scheduler.runs, name)
    when (val decision = fireDecision(live, live?.let { state.value.terminals[it.terminal] }, wallClock())) {
      is FireDecision.Skip -> return fired(name, Fired(FireOutcome.SKIPPED, wallClock(), decision.reason))
      // Left while on screen: the user may be talking with the agent that finished, and SIGTERM would end it under their typing.
      is FireDecision.EndThenStart -> if (isOnScreen(decision.terminal)) return fired(name, Fired(FireOutcome.SKIPPED, wallClock(), "open on screen")) else host.endForeground(decision.terminal)
      is FireDecision.StartAfterFailed -> changeScheduler { scheduler -> scheduler.copy(runs = scheduler.runs.map { if (it.terminal == decision.terminal) it.copy(endedAt = wallClock()) else it }) }
      FireDecision.Start -> Unit
    }
    val settings = state.value.settings
    val agent = scheduledAgent(task.agent, settings.agents, settings.scheduler.saveHistory) ?: return fired(name, Fired(FireOutcome.FAILED, wallClock(), "no agent ${task.agent}"))
    val directory = folderOf(task.folder, schedulerFiles.home)
    val script = schedulerFiles.writeLaunch(name, task.prompt, startScript(agent, schedulerFiles.runFolder(name), directory))
    val input = script?.let(::workerInput) ?: return fired(name, Fired(FireOutcome.FAILED, wallClock(), "the start script could not be written"))
    val tab = Tab(TabId(nextTab++), startTerminal(null, directory, input = input))
    placeRun(tab)
    changeScheduler { it.copy(runs = it.runs + ScheduledRun(name, tab.terminal, wallClock())) }
    fired(name, Fired(FireOutcome.STARTED, wallClock()))
    closeTerminalTabs(runsToClose(state.value.scheduler.runs, name).toSet())
  }

  // Added without being shown: a run every quarter hour must not take the screen from what the user is doing.
  private fun placeRun(tab: Tab) {
    val existing = state.value.scheduler.workspace?.let { id -> state.value.workspaces.firstOrNull { it.id == id } }
    if (existing != null) return replace(existing.withTabAfter(tab, existing.tabs.last().id))
    val workspace = Workspace(WorkspaceId(nextWorkspace++), listOf(tab), tab.id, name = SCHEDULER_NAME)
    mutableState.update { it.copy(workspaces = it.workspaces + workspace, scheduler = it.scheduler.copy(workspace = workspace.id)) }
  }

  private fun isOnScreen(terminal: TerminalId): Boolean {
    val state = state.value
    if (!state.windowFocused) return false
    val shown = state.shownTabs()
    return state.currentWorkspace?.tabs.orEmpty().any { it.terminal == terminal && it.id in shown }
  }

  private fun fired(name: String, fired: Fired) = changeScheduler { it.copy(fired = it.fired + (name to fired)) }
}
