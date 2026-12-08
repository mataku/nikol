package io.github.mataku.nikol.app.delegation

import io.github.mataku.nikol.app.persist.AgentApp
import io.github.mataku.nikol.app.persist.SavedTab
import io.github.mataku.nikol.settings.core.delegation.AgentDefinition

/** Where the scripts that resume workers after a restart go; outside common code, since both calls are file system work. */
interface ResumeScripts {
  /** Whether [folder] is a run folder nikol made that is still there, checked without following links. */
  fun isRunFolder(folder: String): Boolean

  /** Writes [script] for run [run] where no worker can write, and returns its path, or null when it cannot be written. */
  fun write(run: Int, script: String): String?

  companion object {
    val NONE = object : ResumeScripts {
      override fun isRunFolder(folder: String) = false

      override fun write(run: Int, script: String): String? = null
    }
  }
}

/** What to type into a restored worker's tab so that it resumes with its rights, or null when its run cannot come back. */
fun workerResumeInput(tab: SavedTab, agents: Map<String, AgentDefinition>, scripts: ResumeScripts): String? {
  val run = tab.run ?: return null
  val app = tab.agent?.app?.let(AgentApp::of) ?: return null
  val session = tab.agent.session ?: return null
  val directory = run.directory ?: return null
  if (!scripts.isRunFolder(run.folder)) return null
  val script = resumeScript(run, app, session, directory, agents) ?: return null
  return scripts.write(run.id, script)?.let(::workerInput)
}
