package io.github.mataku.nikol.control

import io.github.mataku.nikol.persist.defaultLayoutPath
import io.github.mataku.nikol.run.ORCHESTRATOR_ROLE
import io.github.mataku.nikol.run.ROLE_EXTENSION
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

fun defaultRoleTemplatesFolder(): Path = defaultLayoutPath().parent.resolve("role-templates")

/**
 * The role templates that come with nikol, written to [folder], a folder of nikol's own, for the user to copy into the roles folder.
 * They are never written into the roles folder: a template's text would then reach agents without the user having read it.
 */
class RoleTemplates(val folder: Path) {
  /** False when the files could not be written. Written again each time, so that a newer nikol's templates replace the old ones. */
  // A folder that is a link is refused: one pointed at the roles folder would put the templates where agents read them.
  fun write(): Boolean =
    !Files.isSymbolicLink(folder) && writeReplacingLinks(folder, NAMES.associate { "$it$ROLE_EXTENSION" to bundled(it) })

  companion object {
    val NAMES = listOf(ORCHESTRATOR_ROLE, "implement", "review")

    fun bundled(name: String): String =
      RoleTemplates::class.java.getResource("/role-templates/$name$ROLE_EXTENSION")!!.readText()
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
