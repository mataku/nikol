package io.github.mataku.nikol.app.control

import io.github.mataku.nikol.app.persist.defaultLayoutPath
import io.github.mataku.nikol.app.delegation.ORCHESTRATOR_ROLE
import io.github.mataku.nikol.app.delegation.PROJECT_ROLE
import io.github.mataku.nikol.app.delegation.ROLE_EXTENSION
import io.github.mataku.nikol.app.delegation.parseRole
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

fun defaultRoleTemplatesFolder(): Path = defaultLayoutPath().parent.resolve("role-templates")

/**
 * The role templates that come with nikol, a set per folder, written to [folder], a folder of nikol's own, for the user to read.
 * nikol never writes a template into the roles folder by itself, so that no text reaches agents without the user's consent: only [copySet], run by the user's click on Add Template Set… in the settings, does.
 */
class RoleTemplates(val folder: Path) {
  /** False when the files could not be written. Written again each time, so that a newer nikol's templates replace the old ones. */
  // A folder that is a link is refused: one pointed at the roles folder would put the templates where agents read them without the user's consent.
  fun write(): Boolean {
    if (Files.isSymbolicLink(folder) || SETS.any { Files.isSymbolicLink(folder.resolve(it)) }) return false
    if (!removeSingleSet()) return false
    return SETS.all { set -> writeReplacingLinks(folder.resolve(set), NAMES.associate { "$it$ROLE_EXTENSION" to bundled(set, it) }) }
  }

  // Deleting a link removes the link, never what it points to.
  private fun removeSingleSet(): Boolean = try {
    SINGLE_SET.forEach { Files.deleteIfExists(folder.resolve("$it$ROLE_EXTENSION")) }
    true
  } catch (_: IOException) {
    false
  }

  companion object {
    val SETS = listOf("any-agent", "claude-and-codex")
    val NAMES = listOf(ORCHESTRATOR_ROLE, PROJECT_ROLE, "investigate", "architect", "implement", "bugfix", "perf", "refactor", "review")

    // What nikol wrote at the top of the folder before the templates came in sets.
    private val SINGLE_SET = listOf(ORCHESTRATOR_ROLE, "implement", "review")

    private val SUMMARIES = mapOf(
      "any-agent" to "Every worker runs on the entry's agent, whichever it is.",
      "claude-and-codex" to "Workers run on Claude Code and reviews on Codex, so that another model reviews each change. Needs both installed and logged in.",
    )

    fun summary(set: String): String = SUMMARIES.getValue(set)

    fun bundled(set: String, name: String): String =
      RoleTemplates::class.java.getResource("/role-templates/$set/$name$ROLE_EXTENSION")!!.readText()

    /** The set's files as the sheet lists them: each role's description, and whether the roles folder already has a file of that name. */
    fun files(set: String, into: RoleFiles): List<TemplateFile> =
      NAMES.map { TemplateFile(it, parseRole(it, bundled(set, it)).description, into.presence(it)) }

    /**
     * Adds the set's files that the roles folder lacks, from the app's own resources rather than the folder [write] fills, which any program of the user's can change.
     * Only for the user's click in the settings. A file already there is kept, never replaced, so that a role the user edited, or a link in a dotfiles folder, stays as it is.
     */
    fun copySet(set: String, into: RoleFiles): SetCopy {
      val added = ArrayList<String>()
      val kept = ArrayList<String>()
      for (name in NAMES) {
        val problem = into.createWith(name, bundled(set, name))
        when {
          problem == null -> added += name
          into.presence(name) != Presence.MISSING -> kept += name
          else -> return SetCopy(added, kept, problem)
        }
      }
      return SetCopy(added, kept, null)
    }
  }
}

// Each file is written beside its place and moved over it, so that a link left there is replaced rather than followed.
internal fun writeReplacingLinks(folder: Path, files: Map<String, String>): Boolean = try {
  Files.createDirectories(folder)
  for ((name, text) in files) {
    val temporary = Files.createTempFile(folder, ".$name", ".tmp")
    try {
      Files.writeString(temporary, text)
      Files.move(temporary, folder.resolve(name), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    } finally {
      Files.deleteIfExists(temporary)
    }
  }
  true
} catch (_: IOException) {
  false
}

data class TemplateFile(val name: String, val description: String?, val presence: Presence)

/** What [RoleTemplates.copySet] did: [problem] is why it stopped, with the files before it added or kept. */
data class SetCopy(val added: List<String>, val kept: List<String>, val problem: String?)
