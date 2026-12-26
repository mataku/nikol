package io.github.mataku.nikol.app.control

import io.github.mataku.nikol.app.delegation.ORCHESTRATOR_ROLE
import io.github.mataku.nikol.app.delegation.PROJECT_ROLE
import io.github.mataku.nikol.app.process.TerminalServers
import io.github.mataku.nikol.app.project.Project
import io.github.mataku.nikol.app.project.ProjectCodec
import io.github.mataku.nikol.app.project.ProjectId
import io.github.mataku.nikol.app.project.isProjectId
import io.github.mataku.nikol.app.state.PROJECT_ORDER
import io.github.mataku.nikol.app.state.ProjectFiles
import io.github.mataku.nikol.app.state.ProjectFolders
import io.github.mataku.nikol.app.state.ProjectRole
import io.github.mataku.nikol.platform.file.nikolSupportFolder
import io.github.mataku.nikol.platform.file.readUntrusted
import java.io.IOException
import java.io.UncheckedIOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path

private const val PROJECT_FILE = "project.json"
private const val STATE_FOLDER = "state"
private const val LAUNCH_FOLDER = "launch"
private const val MAX_PROJECTS = 500

// Over what the form's limits can write, with every character escaped.
internal const val MAX_PROJECT_BYTES = 512 * 1024

// A copy other than the installed app keeps its own, as it does its workspaces: trying out a change must not rewrite the projects in use.
fun defaultProjectsFolder(): Path = nikolSupportFolder().resolve(TerminalServers.copyTag()?.let { "projects-$it" } ?: "projects")

/** Projects in [path], a folder each: `project.json` and `launch/`, which only Nikol writes, and `state/`, which the project's orchestrator writes. */
class ProjectFolder(private val roles: RoleFiles, val path: Path, private val home: String = System.getProperty("user.home")) : ProjectFiles {
  override fun load(): List<Project> {
    if (!Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) return emptyList()
    val folders = try {
      Files.list(path).use { entries -> entries.filter { isProjectId(it.fileName.toString()) }.limit(MAX_PROJECTS.toLong()).toList() }
    } catch (e: IOException) {
      return unlisted(e)
    } catch (e: UncheckedIOException) {
      // An error met while the entries are read, rather than when the folder is opened.
      return unlisted(e)
    }
    return folders.mapNotNull(::read).sortedWith(PROJECT_ORDER)
  }

  private fun unlisted(e: Exception): List<Project> {
    System.err.println("nikol: could not list $path: $e")
    return emptyList()
  }

  // An agent can write here as it can anywhere in the home folder, so the file is read as a worker's report is.
  private fun read(folder: Path): Project? {
    if (!Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS)) return null
    val read = readUntrusted(folder.resolve(PROJECT_FILE), MAX_PROJECT_BYTES)?.takeIf { !it.cut }
    val project = read?.let { ProjectCodec.decode(ProjectId(folder.fileName.toString()), it.text) }
    if (project == null) System.err.println("nikol: no project could be read from $folder")
    return project
  }

  override fun save(project: Project): Boolean {
    val folder = own(project.id) ?: return false
    if (!writeReplacingLinks(folder, mapOf(PROJECT_FILE to ProjectCodec.encode(project)))) return false
    return try {
      Files.createDirectories(folder.resolve(STATE_FOLDER))
      true
    } catch (_: IOException) {
      false
    }
  }

  override fun folders(id: ProjectId): ProjectFolders = path.resolve(id.value).let { ProjectFolders(home, it.resolve(STATE_FOLDER).toString(), it.resolve(LAUNCH_FOLDER).toString()) }

  // A folder that is a link is refused, as for the workers' scripts: the script would be written, and run, wherever it points.
  override fun writeLaunch(id: ProjectId, files: Map<String, String>): Boolean {
    val folder = own(id) ?: return false
    val launch = folder.resolve(LAUNCH_FOLDER)
    val state = folder.resolve(STATE_FOLDER)
    if (Files.isSymbolicLink(launch) || Files.isSymbolicLink(state)) return false
    return try {
      Files.createDirectories(state)
      writeReplacingLinks(launch, files)
    } catch (_: IOException) {
      false
    }
  }

  private fun own(id: ProjectId): Path? {
    if (!isProjectId(id.value)) return null
    return path.resolve(id.value).takeIf { !Files.isSymbolicLink(path) && !Files.isSymbolicLink(it) }
  }

  override fun role(): ProjectRole = projectRole(roles)
}

/** `project.md`, or `orchestrator.md` when there is none. One that is there but cannot be read is not passed over: the orchestrator would follow other instructions without the user noticing. */
internal fun projectRole(roles: RoleFiles): ProjectRole {
  val own = roles.read(PROJECT_ROLE)
  // A link that leads nowhere is there, though it reads as missing.
  val absent = own == RoleFiles.Read.Missing && roles.presence(PROJECT_ROLE) == Presence.MISSING
  val name = if (absent) ORCHESTRATOR_ROLE else PROJECT_ROLE
  return when (val read = if (absent) roles.read(name) else own) {
    is RoleFiles.Read.Found -> ProjectRole.Found(read.role)
    RoleFiles.Read.Missing -> if (absent) ProjectRole.Found(null) else ProjectRole.Unreadable("roles/$name.md is not a file Nikol can read")
    RoleFiles.Read.TooLong -> ProjectRole.Unreadable("roles/$name.md is longer than 256 KiB")
    is RoleFiles.Read.Unreadable -> ProjectRole.Unreadable("roles/$name.md cannot be read (${read.reason})")
  }
}
