package io.github.mataku.nikol.app.persist

/** How a restored tab's terminal starts. */
sealed interface TabStart {
  /** Connects to [live], the program that kept running in the terminal server, and types nothing. */
  data class Reattach(val live: String) : TabStart

  /** Starts a shell that stays out of reach of the terminal server it was kept in, and resumes nothing. */
  data object Unreachable : TabStart

  /** Starts a new shell and types [input], which resumes its agent, or nothing when null. */
  data class Fresh(val input: String?) : TabStart

  /** Starts a new shell and types [input], which starts a project's orchestrator anew, or nothing when it cannot start. */
  data class Project(val input: String?) : TabStart
}

/** Whether a project's orchestrator runs in a tab that starts this way; one out of reach still runs in the terminal server. */
val TabStart.runsOrchestrator: Boolean get() = this is TabStart.Reattach || this is TabStart.Unreachable || (this is TabStart.Project && input != null)

/** A tab that comes back: how its terminal starts, and the run it resumes when it is a worker whose run comes back. */
data class RestoredTab(val saved: SavedTab, val start: TabStart, val run: SavedRun?)

/** What a restart opens from a saved layout: the tabs that come back, by workspace, and the kept terminals to end and to prepare. */
data class RestorePlan(val layout: SavedLayout, val tabs: List<List<RestoredTab>>, val discard: Set<String>, val reattach: Set<String>)

/**
 * The plan for [layout], already normalized, given how each tab's kept terminal fared ([kept]) and the run ids other tabs hold ([claimed]).
 * [isRunFolder] tells whether a run's folder is still one nikol made, [workerInput] writes what a worker types to resume with its rights, and [projectInput] what a project's orchestrator, by the project's id, types to start.
 */
// Decided before any tab starts: a worker resumed with its rights must have a run, or nothing would stop it from starting runs of its own.
// A worker whose run does not come back is left out rather than opened as a shell: nothing would list it under its caller, and resumed by hand it would run with the user's own defaults, which may give it more than it was started with.
fun restorePlan(
  layout: SavedLayout,
  kept: KeptTabs,
  claimed: Set<Int>,
  isRunFolder: (String) -> Boolean,
  workerInput: (SavedTab) -> String?,
  projectInput: (String) -> String? = { null },
): RestorePlan {
  val claims = claimed.toHashSet()
  val workerInputs = HashMap<Int, String>()
  val resuming = HashSet<Pair<Int, Int>>()
  layout.workspaces.forEachIndexed { w, workspace ->
    workspace.tabs.forEachIndexed { index, tab ->
      when (kept.outcome(w, index)) {
        TabReturn.REATTACH -> if (tab.run == null || (isRunFolder(tab.run.folder) && claims.add(tab.run.id))) resuming += w to index
        TabReturn.ENDED, TabReturn.SHELL -> Unit
        TabReturn.RESTORE -> {
          val run = tab.run?.takeIf { workspace.callerResumes(it, index) && claims.add(it.id) }
          run?.let { workerInput(tab) }?.let { input ->
            workerInputs[run.id] = input
            resuming += w to index
          }
        }
      }
    }
  }
  val restored = layout.keepingTabs { w, index ->
    val tab = layout.workspaces[w].tabs[index]
    kept.outcome(w, index) != TabReturn.ENDED && (!tab.worker || (w to index) in resuming)
  }
  val shells = kept.shell.mapNotNullTo(HashSet()) { (w, index) -> layout.workspaces[w].tabs[index].live }
  val named = kept.reattach.mapNotNullTo(HashSet()) { (w, index) -> layout.workspaces[w].tabs[index].live }
  // A kept worker left out after all, whose run another tab claimed, is ended with the terminals no tab names.
  val reattach = restored.workspaces.flatMap { it.tabs }.mapNotNullTo(HashSet()) { it.live?.takeIf(named::contains) }
  val tabs = restored.workspaces.map { workspace ->
    workspace.tabs.mapIndexed { index, saved ->
      val run = saved.run?.takeIf { saved.worker }
      val live = saved.live?.takeIf { it in reattach }
      val start = when {
        live != null -> TabStart.Reattach(live)
        saved.live != null && saved.live in shells -> TabStart.Unreachable
        workspace.project?.orchestratorTab == index -> TabStart.Project(projectInput(workspace.project.id))
        saved.worker -> TabStart.Fresh(run?.let { workerInputs[it.id] })
        else -> TabStart.Fresh(saved.agent?.resumeInput())
      }
      RestoredTab(saved, start, run?.takeIf { live != null || workerInputs[it.id] != null })
    }
  }
  return RestorePlan(restored, tabs, kept.discard + (named - reattach), reattach)
}
