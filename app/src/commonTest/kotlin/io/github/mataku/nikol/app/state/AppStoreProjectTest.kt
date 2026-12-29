package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.app.delegation.PROJECT_ROLE
import io.github.mataku.nikol.app.delegation.ResumeScripts
import io.github.mataku.nikol.app.delegation.Role
import io.github.mataku.nikol.app.persist.SavedAgent
import io.github.mataku.nikol.app.persist.SavedLayout
import io.github.mataku.nikol.app.persist.SavedProject
import io.github.mataku.nikol.app.persist.SavedRun
import io.github.mataku.nikol.app.persist.SavedTab
import io.github.mataku.nikol.app.persist.SavedWorkspace
import io.github.mataku.nikol.app.project.Project
import io.github.mataku.nikol.app.project.ProjectForm
import io.github.mataku.nikol.app.project.ProjectId
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppStoreProjectTest {
  private val ruby = Project(ProjectId("a".repeat(32)), "Ruby 4.1", "", "", listOf("~/src/app"))
  private val auth = Project(ProjectId("b".repeat(32)), "Auth", "", "", listOf("/src/auth"))
  private val session = "7a9412ae-d34d-4fa9-9053-1dcc88c96070"
  private val host = FakeHost()
  private val files = FakeProjects(listOf(auth, ruby))
  private val scripts = object : ResumeScripts {
    override fun isRunFolder(folder: String) = true

    override fun write(run: Int, script: String): String = "/resume/$run.sh"
  }
  private var time = 0L
  private val store = AppStore(host, FakeClipboard(), projectFiles = files, resumeScripts = scripts, clock = { time }) { it() }
  private val state get() = store.state.value

  private class FakeProjects(private val loaded: List<Project>) : ProjectFiles {
    val saved = ArrayList<Project>()
    val launched = ArrayList<ProjectId>()
    var writes = true
    var role: ProjectRole = ProjectRole.Found(null)

    override fun load() = loaded

    override fun save(project: Project) = writes.also { if (it) saved += project }

    override fun folders(id: ProjectId) = ProjectFolders("/Users/me", "/p/${id.value}/state", "/p/${id.value}/launch")

    override fun writeLaunch(id: ProjectId, files: Map<String, String>) = writes.also { if (it) launched += id }

    override fun role() = role
  }

  /** The window as it is once its first workspace is there, without that workspace in the way. */
  private fun open(project: Project) {
    if (state.workspaces.isEmpty()) {
      store.run(Command.CreateWorkspace())
      val first = state.activeWorkspace!!
      store.run(Command.OpenProject(project.id))
      if (state.workspaces.size > 1) store.run(Command.CloseWorkspace(first))
    } else store.run(Command.OpenProject(project.id))
  }

  private fun line(project: Project) = "sh '/p/${project.id.value}/launch/start.sh'\r"

  @Test
  fun openingAProjectStartsItsOrchestratorInAWorkspaceOfItsOwn() {
    store.run(Command.CreateWorkspace())
    open(ruby)
    assertEquals(2, state.workspaces.size)
    val workspace = state.currentWorkspace!!
    assertEquals("Ruby 4.1", state.workspaceName(workspace))
    assertEquals(line(ruby), host.inputs[state.active])
    assertEquals("/Users/me/src/app", host.directories[state.active])
    assertTrue(state.isProjectOrchestrator(state.active!!))
  }

  @Test
  fun openingAnOpenProjectShowsItsWorkspace() {
    open(ruby)
    val first = state.activeWorkspace
    open(auth)
    open(ruby)
    assertEquals(first, state.activeWorkspace)
    assertEquals(2, state.workspaces.size)
    assertEquals(listOf(ruby.id, auth.id), files.launched)
  }

  @Test
  fun anOpenProjectWhoseOrchestratorTabClosedGetsANewOne() {
    open(ruby)
    val orchestrator = state.currentWorkspace!!.activeTab
    store.run(Command.CreateTab())
    store.run(Command.CloseTab(orchestrator))
    open(ruby)
    assertEquals(1, state.workspaces.size)
    assertEquals(2, state.currentWorkspace!!.tabs.size)
    assertEquals(line(ruby), host.inputs[state.active])
    assertTrue(state.isProjectOrchestrator(state.active!!))
  }

  @Test
  fun aProjectOpenedAgainAfterItsWorkspaceClosedStartsAnew() {
    store.run(Command.CreateWorkspace())
    open(ruby)
    val first = state.active
    store.run(Command.CloseWorkspace(state.activeWorkspace!!))
    open(ruby)
    assertNotEquals(first, state.active)
    assertEquals(line(ruby), host.inputs[state.active])
  }

  @Test
  fun aNewProjectIsSavedAndOpened() {
    store.run(Command.CreateWorkspace())
    store.run(Command.OpenProjectForm())
    store.run(Command.CreateProject(ProjectForm("Bump gems", repositories = "/src/app")))
    val project = files.saved.single()
    assertEquals(listOf("Auth", "Bump gems", "Ruby 4.1"), state.projects.map { it.title })
    assertEquals(project.id, state.currentWorkspace?.project?.id)
  }

  @Test
  fun theFormClosesOnceItsProjectIsSaved() {
    store.run(Command.OpenProjectForm())
    assertEquals(OpenProjectForm(null), state.overlays.projectForm)
    store.run(Command.CreateProject(ProjectForm("Bump gems", repositories = "/src/app")))
    assertNull(state.overlays.projectForm)
    store.run(Command.OpenProjectForm(ruby.id))
    store.run(Command.EditProject(ruby.id, ProjectForm.of(ruby)))
    assertNull(state.overlays.projectForm)
    store.run(Command.OpenProjectForm(ruby.id))
    store.run(Command.CloseProjectForm)
    assertNull(state.overlays.projectForm)
  }

  @Test
  fun theShownFolderIsTheShellsOwnRatherThanOneOutputReported() {
    store.run(Command.CreateWorkspace())
    assertNull(store.shownFolder())
    host.listeners.getValue(state.active!!)(TerminalEvent.DirectoryChanged("file:///tmp/reported"))
    host.probes[state.active!!] = TerminalProbe("/src/app", null, null)
    assertEquals("/src/app", store.shownFolder())
    host.probes[state.active!!] = TerminalProbe("/src/a\nb", null, null)
    assertNull(store.shownFolder())
  }

  @Test
  fun aNewProjectsFormStartsWithTheFolderOnScreen() {
    store.run(Command.CreateWorkspace())
    host.probes[state.active!!] = TerminalProbe("/src/app", null, null)
    store.run(Command.OpenProjectForm())
    assertEquals(ProjectForm(repositories = "/src/app"), state.projectFormStart(state.overlays.projectForm!!))
    store.run(Command.CloseProjectForm)
    store.run(Command.OpenProjectForm(ruby.id))
    assertEquals(ProjectForm.of(ruby), state.projectFormStart(state.overlays.projectForm!!))
  }

  // OSC 7 is text any program prints: a line break in it would add a repository, out of sight in the field, that agents could then write.
  @Test
  fun aFolderATerminalMadeUpDoesNotFillTheForm() {
    store.run(Command.CreateWorkspace())
    val terminal = state.active!!
    listOf("file:///src/app%0A%0A%0A~/.ssh", "file:///src/a%E2%80%AEpp", "file://elsewhere/src/app").forEach { reported ->
      host.listeners.getValue(terminal)(TerminalEvent.DirectoryChanged(reported))
      store.run(Command.OpenProjectForm())
      assertEquals(ProjectForm(), state.projectFormStart(state.overlays.projectForm!!), reported)
      store.run(Command.CloseProjectForm)
    }
  }

  @Test
  fun anotherProjectsFormWaitsUntilTheOpenOneCloses() {
    store.run(Command.OpenProjectForm())
    store.run(Command.OpenProjectForm(ruby.id))
    assertEquals(OpenProjectForm(null, wanted = WantedProjectForm(ruby.id)), state.overlays.projectForm)
    store.run(Command.KeepProjectForm)
    assertEquals(OpenProjectForm(null), state.overlays.projectForm)
    store.run(Command.OpenProjectForm(ruby.id))
    store.run(Command.CloseProjectForm)
    assertEquals(OpenProjectForm(ruby.id), state.overlays.projectForm)
    store.run(Command.OpenProjectForm(ruby.id))
    assertEquals(OpenProjectForm(ruby.id), state.overlays.projectForm)
  }

  // What was typed is only in the form, so it stays until it is saved.
  @Test
  fun theFormStaysAndSaysWhyWhenItsProjectCannotBeSaved() {
    files.writes = false
    store.run(Command.OpenProjectForm())
    store.run(Command.CreateProject(ProjectForm("Bump gems", repositories = "/src/app")))
    assertEquals(OpenProjectForm(null, "Nikol could not save Bump gems"), state.overlays.projectForm)
    assertTrue(state.workspaces.isEmpty())
  }

  @Test
  fun aFormWithAProblemMakesNothing() {
    store.run(Command.CreateProject(ProjectForm()))
    assertTrue(files.saved.isEmpty() && state.workspaces.isEmpty())
  }

  @Test
  fun aNewTitleShowsOnTheOpenWorkspaceAndRenamingItDoesNothing() {
    open(ruby)
    store.run(Command.EditProject(ruby.id, ProjectForm.of(ruby).copy(title = "Ruby 4.2")))
    store.run(Command.RenameWorkspace(state.activeWorkspace!!, "other"))
    assertEquals("Ruby 4.2", state.workspaceName(state.currentWorkspace!!))
    assertNull(state.currentWorkspace!!.name)
  }

  @Test
  fun aProjectThatCannotStartOpensNothingAndSaysWhy() {
    files.role = ProjectRole.Unreadable("roles/project.md is longer than 256 KiB")
    open(ruby)
    assertEquals(1, state.workspaces.size)
    assertContains(state.lensNotices.single().text, "longer than 256 KiB")
    files.role = ProjectRole.Found(Role(PROJECT_ROLE, "gemini", null, null, null, ""))
    open(ruby)
    files.role = ProjectRole.Found(null)
    files.writes = false
    open(ruby)
    assertEquals(1, state.workspaces.size)
    assertContains(state.lensNotices[1].text, "roles/project.md names gemini")
    assertContains(state.lensNotices[2].text, "could not write")
  }

  @Test
  fun aProjectChosenBeforeTheWorkspacesAreBackOpensOnceInItsOwn() {
    store.run(Command.OpenProject(ruby.id))
    assertTrue(state.workspaces.isEmpty())
    store.run(Command.RestoreWorkspaces(saved(orchestrator)))
    assertEquals(1, state.workspaces.size)
    assertEquals(listOf(ruby.id), files.launched)
  }

  @Test
  fun aProjectMadeBeforeTheWorkspacesAreBackIsSavedAtOnceAndOpensAfter() {
    store.run(Command.OpenProjectForm())
    store.run(Command.CreateProject(ProjectForm("Bump gems", repositories = "/src/app")))
    assertNull(state.overlays.projectForm)
    assertEquals(1, files.saved.size)
    store.run(Command.CreateWorkspace())
    assertEquals(files.saved.single().id, state.currentWorkspace?.project?.id)
  }

  // As when the repository's folder is gone: the script ends before anything but the shell is seen in front.
  @Test
  fun anOrchestratorThatNeverStartedIsStartedAgainButNotByASecondClick() {
    open(ruby)
    open(ruby)
    assertEquals(1, state.currentWorkspace!!.tabs.size)
    time += START_MILLIS
    open(ruby)
    assertEquals(2, state.currentWorkspace!!.tabs.size)
    assertEquals(line(ruby), host.inputs[state.active])
  }

  @Test
  fun aProjectThatCouldNotStartAtARestartStartsOnceOpened() {
    files.role = ProjectRole.Unreadable("roles/project.md is longer than 256 KiB")
    store.run(Command.RestoreWorkspaces(saved(orchestrator)))
    assertNull(host.inputs[state.active])
    files.role = ProjectRole.Found(null)
    open(ruby)
    assertEquals(line(ruby), host.inputs[state.active])
  }

  @Test
  fun renamingAProjectsWorkspaceSaysWhereItsTitleIsChanged() {
    open(ruby)
    store.run(Command.RenameWorkspace(state.activeWorkspace!!, "Ruby 4.1"))
    assertTrue(state.lensNotices.isEmpty())
    store.run(Command.RenameWorkspace(state.activeWorkspace!!, "other"))
    assertContains(state.lensNotices.single().text, "Edit Current…")
  }

  private fun saved(vararg tabs: SavedTab, project: SavedProject? = SavedProject(ruby.id.value, 0)) =
    SavedLayout(workspaces = listOf(SavedWorkspace(tabs = tabs.toList(), project = project)))

  private val orchestrator = SavedTab("/src/app", SavedAgent("claude-code", session, title = "Old talk"))
  private val worker = SavedTab("/src/app", SavedAgent("claude-code", session), worker = true, run = SavedRun(4, "claude", "/runs/4", 0, directory = "/src/app"))

  @Test
  fun afterARestartTheOrchestratorStartsAnewAndItsWorkersDoNotComeBack() {
    store.run(Command.RestoreWorkspaces(saved(orchestrator, worker, SavedTab("/src/app"))))
    val workspace = state.workspaces.single()
    assertEquals(2, workspace.tabs.size)
    assertEquals(line(ruby), host.inputs[workspace.tabs[0].terminal])
    assertNull(state.terminals.getValue(workspace.tabs[0].terminal).restoredAgent)
    assertTrue(state.isProjectOrchestrator(workspace.tabs[0].terminal))
    assertTrue(state.runs.isEmpty())
  }

  // Nikol starts an agent only where the user left one running.
  @Test
  fun anOrchestratorTheUserQuitIsNotStartedAtTheNextLaunch() {
    open(ruby)
    val send = host.listeners.getValue(state.active!!)
    send(TerminalEvent.ForegroundChanged("claude", isShell = false))
    assertEquals(SavedProject(ruby.id.value, 0), store.snapshot()?.workspaces?.single()?.project)
    time += START_MILLIS
    send(TerminalEvent.ForegroundChanged("fish", isShell = true))
    assertEquals(SavedProject(ruby.id.value, null), store.snapshot()?.workspaces?.single()?.project)
  }

  @Test
  fun aProgramOfTheShellsStartupFilesIsNotTakenForTheOrchestrator() {
    open(ruby)
    val send = host.listeners.getValue(state.active!!)
    send(TerminalEvent.ForegroundChanged("direnv", isShell = false))
    send(TerminalEvent.ForegroundChanged("fish", isShell = true))
    assertTrue(state.isProjectOrchestrator(state.active!!))
  }

  // The user's own agent there must come back as itself, not as a new orchestrator.
  @Test
  fun whatTheUserRunsWhereTheOrchestratorNeverStartedIsNotTheProjects() {
    open(ruby)
    val first = state.active!!
    time += START_MILLIS
    host.listeners.getValue(first)(TerminalEvent.ForegroundChanged("claude", isShell = false))
    assertTrue(!state.isProjectOrchestrator(first))
    open(ruby)
    assertNotEquals(first, state.active)
  }

  // It still runs in the terminal server, and a second one would write the same notes.
  @Test
  fun anOrchestratorOutOfReachStaysTheProjects() {
    host.kept = KeptTerminals.UNREACHABLE
    store.run(Command.RestoreWorkspaces(saved(orchestrator.copy(live = "c".repeat(32)))))
    time += START_MILLIS
    open(ruby)
    assertEquals(1, state.currentWorkspace!!.tabs.size)
    assertTrue(files.launched.isEmpty())
    assertEquals(SavedProject(ruby.id.value, 0), store.snapshot()?.workspaces?.single()?.project)
  }

  @Test
  fun aSecondClickOnCreateMakesNoSecondProject() {
    store.run(Command.CreateWorkspace())
    store.run(Command.OpenProjectForm())
    repeat(2) { store.run(Command.CreateProject(ProjectForm("Bump gems", repositories = "/src/app"))) }
    assertEquals(1, files.saved.size)
  }

  @Test
  fun openingAProjectWhoseOrchestratorExitedStartsANewOneInItsWorkspace() {
    open(ruby)
    val first = state.active!!
    val send = host.listeners.getValue(first)
    send(TerminalEvent.ForegroundChanged("claude", isShell = false))
    send(TerminalEvent.StatusReported(ProgramStatus(ProgramStatus.State.WORKING, ProgramStatus.Kind.NONE, null, "", "claude-code", "", "")))
    open(ruby)
    assertEquals(first, state.active)
    send(TerminalEvent.ForegroundChanged("fish", isShell = true))
    open(ruby)
    assertNotEquals(first, state.active)
    assertEquals(1, state.workspaces.size)
    assertTrue(state.isProjectOrchestrator(state.active!!))
  }

  @Test
  fun anOrchestratorThatKeptRunningIsNotStartedAgain() {
    val live = "c".repeat(32)
    host.kept = KeptTerminals(setOf(live), emptyMap())
    store.run(Command.RestoreWorkspaces(saved(orchestrator.copy(live = live))))
    val terminal = state.workspaces.single().tabs.single().terminal
    assertEquals(live, host.lives[terminal])
    assertNull(host.inputs[terminal])
    assertTrue(state.isProjectOrchestrator(terminal))
  }

  @Test
  fun aWorkspaceWhoseOrchestratorTabHadClosedStaysTheProjects() {
    store.run(Command.RestoreWorkspaces(saved(SavedTab("/src/app"), project = SavedProject(ruby.id.value))))
    assertEquals("Ruby 4.1", state.workspaceName(state.currentWorkspace!!))
    open(ruby)
    assertEquals(1, state.workspaces.size)
    assertEquals(line(ruby), host.inputs[state.active])
  }

  @Test
  fun aProjectThatIsGoneLeavesAnOrdinaryWorkspace() {
    store.run(Command.RestoreWorkspaces(saved(orchestrator, project = SavedProject("f".repeat(32), 0))))
    assertNull(state.currentWorkspace!!.project)
    assertEquals("claude --resume $session\r", host.inputs[state.active])
  }

  @Test
  fun theOpenProjectIsSavedWithItsOrchestratorsPlace() {
    open(ruby)
    assertEquals(SavedProject(ruby.id.value, 0), store.snapshot()?.workspaces?.single()?.project)
    store.run(Command.CreateTab())
    store.run(Command.CloseTab(state.currentWorkspace!!.project!!.orchestrator!!))
    assertEquals(SavedProject(ruby.id.value, null), store.snapshot()?.workspaces?.single()?.project)
  }

  @Test
  fun theOrderOfTheSectionsIsSavedAndComesBack() {
    store.run(Command.CreateWorkspace())
    store.run(Command.SetProjectsBelow(true))
    val saved = store.snapshot()!!
    assertTrue(saved.projectsBelow)
    val next = AppStore(FakeHost(), FakeClipboard()) { it() }
    next.run(Command.RestoreWorkspaces(saved))
    assertTrue(next.state.value.projectsBelow)
  }

  @Test
  fun aProjectIsMarkedDoneAndBackOnceThatIsSaved() {
    store.run(Command.SetProjectDone(ruby.id, true))
    assertEquals(listOf(ruby.copy(done = true)), files.saved)
    assertTrue(state.projects.single { it.id == ruby.id }.done)
    files.writes = false
    store.run(Command.SetProjectDone(ruby.id, false))
    assertTrue(state.projects.single { it.id == ruby.id }.done)
    assertContains(state.lensNotices.single().text, "could not save")
  }

  // The mark is set from the list while the form may hold something typed.
  @Test
  fun markingAProjectDoneLeavesTheOpenFormAlone() {
    store.run(Command.OpenProjectForm(ruby.id))
    store.run(Command.SetProjectDone(auth.id, true))
    assertEquals(OpenProjectForm(ruby.id), state.overlays.projectForm)
  }
}
