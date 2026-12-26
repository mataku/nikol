package io.github.mataku.nikol.app.project

import io.github.mataku.nikol.app.terminal.singleLine
import io.github.mataku.nikol.lens.core.visibleText
import kotlin.jvm.JvmInline
import kotlin.random.Random

/** Names the project's folder, so only [isProjectId] values may become a path. */
@JvmInline
value class ProjectId(val value: String)

/** Work that goes on over days and several pull requests: what it is for, how its orchestrator should work, and the [repositories] it changes, the first of which the orchestrator runs in. */
data class Project(
  val id: ProjectId,
  val title: String,
  val description: String,
  val instructions: String,
  val repositories: List<String>,
  val done: Boolean = false,
)

const val MAX_PROJECT_TITLE = 100
const val MAX_PROJECT_DESCRIPTION = 200
const val MAX_PROJECT_INSTRUCTIONS = 32 * 1024
const val MAX_REPOSITORIES = 20

// macOS's PATH_MAX; a longer path names no folder.
private const val MAX_REPOSITORY_PATH = 1024
private const val MAX_SHOWN_PATH = 100
private const val ID_BYTES = 16

private val PROJECT_ID = Regex("[0-9a-f]{32}")

fun isProjectId(text: String): Boolean = PROJECT_ID.matches(text)

// Not the title: it may hold a slash or change later, and the folder must stay where the orchestrator's notes are.
fun newProjectId(): ProjectId = ProjectId(Random.nextBytes(ID_BYTES).joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') })

/** What the user types for a project; [repositories] holds one folder per line. */
data class ProjectForm(val title: String = "", val description: String = "", val instructions: String = "", val repositories: String = "") {
  private val folders: List<String>
    get() = repositories.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { it.trimEnd('/').ifEmpty { "/" } }.distinct()

  /** Null when the form can be saved, or else what is wrong. */
  fun problem(): String? {
    val folders = folders
    val wrong = folders.firstOrNull { !isRepositoryPath(it) }
    return when {
      singleLine(title, MAX_PROJECT_TITLE) == null -> "Give the project a title"
      folders.isEmpty() -> "Name at least one repository folder"
      wrong != null -> "A repository is a folder's path that starts with / or ~/, one per line: ${singleLine(wrong, MAX_SHOWN_PATH).orEmpty()}"
      folders.size > MAX_REPOSITORIES -> "A project has at most $MAX_REPOSITORIES repositories"
      instructions.length > MAX_PROJECT_INSTRUCTIONS -> "The instructions are longer than ${MAX_PROJECT_INSTRUCTIONS / 1024} thousand characters"
      else -> null
    }
  }

  fun toProject(id: ProjectId, done: Boolean = false): Project? {
    if (problem() != null) return null
    return Project(id, singleLine(title, MAX_PROJECT_TITLE) ?: return null, singleLine(description, MAX_PROJECT_DESCRIPTION).orEmpty(), visibleText(instructions).trim(), folders, done)
  }

  companion object {
    fun of(project: Project) = ProjectForm(project.title, project.description, project.instructions, project.repositories.joinToString("\n"))
  }
}

fun isRepositoryPath(path: String): Boolean =
  (path.startsWith("/") || path.startsWith("~/") || path == "~") && path.length <= MAX_REPOSITORY_PATH && path.none { it.isISOControl() } && visibleText(path) == path
