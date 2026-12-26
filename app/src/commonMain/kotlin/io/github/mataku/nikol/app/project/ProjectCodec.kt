package io.github.mataku.nikol.app.project

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class SavedProjectFile(
  val version: Int,
  val title: String,
  val description: String = "",
  val instructions: String = "",
  val repositories: List<String>,
  val done: Boolean = false,
)

private const val VERSION = 1

/** The text of a project's `project.json`. */
object ProjectCodec {
  private val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    prettyPrint = true
  }

  fun encode(project: Project): String =
    json.encodeToString(SavedProjectFile.serializer(), SavedProjectFile(VERSION, project.title, project.description, project.instructions, project.repositories, project.done)) + "\n"

  // Goes through the form, so that a file an agent changed gives no more than what the user could have typed.
  /** Null when [text] holds no project this version can read. */
  fun decode(id: ProjectId, text: String): Project? {
    val file = try {
      json.decodeFromString(SavedProjectFile.serializer(), text)
    } catch (_: IllegalArgumentException) {
      return null
    }
    if (file.version != VERSION) return null
    return ProjectForm(file.title, file.description, file.instructions, file.repositories.joinToString("\n")).toProject(id, file.done)
  }
}
