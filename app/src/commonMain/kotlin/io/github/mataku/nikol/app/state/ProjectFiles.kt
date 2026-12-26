package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.app.delegation.Role
import io.github.mataku.nikol.app.project.Project
import io.github.mataku.nikol.app.project.ProjectId

/** The folders a project's launch names: [home] for `~`, [state] which its orchestrator writes, and [launch] which only Nikol writes. */
data class ProjectFolders(val home: String, val state: String, val launch: String)

sealed interface ProjectRole {
  /** [role] is null when the user has neither `project.md` nor `orchestrator.md`. */
  data class Found(val role: Role?) : ProjectRole

  data class Unreadable(val reason: String) : ProjectRole
}

/** Where projects are kept, in a folder of Nikol's own; outside common code, since it is file system work. */
interface ProjectFiles {
  fun load(): List<Project>

  /** False when the project could not be written. */
  fun save(project: Project): Boolean

  fun folders(id: ProjectId): ProjectFolders

  fun writeLaunch(id: ProjectId, files: Map<String, String>): Boolean

  /** The role a project's orchestrator follows, read again on each call so that an edited file counts at once. */
  fun role(): ProjectRole

  companion object {
    val NONE = object : ProjectFiles {
      override fun load(): List<Project> = emptyList()

      override fun save(project: Project) = false

      override fun folders(id: ProjectId) = ProjectFolders("", "", "")

      override fun writeLaunch(id: ProjectId, files: Map<String, String>) = false

      override fun role(): ProjectRole = ProjectRole.Found(null)
    }
  }
}
