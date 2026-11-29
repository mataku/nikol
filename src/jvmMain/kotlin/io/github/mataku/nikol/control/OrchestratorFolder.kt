package io.github.mataku.nikol.control

import io.github.mataku.nikol.run.ORCHESTRATOR_ROLE
import io.github.mataku.nikol.run.Role
import io.github.mataku.nikol.state.OrchestratorFiles
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/** The orchestrator's role from [roles], and its launch files in [folder], a folder of nikol's own. */
class OrchestratorFolder(private val roles: RoleFiles, private val path: Path) : OrchestratorFiles {
  override val folder: String = path.toString()

  override fun read(): Role? = (roles.read(ORCHESTRATOR_ROLE) as? RoleFiles.Read.Found)?.role

  // Each file is written beside its place and moved over it, so that a link left there is replaced rather than followed.
  override fun write(files: Map<String, String>): Boolean = try {
    Files.createDirectories(path)
    for ((name, text) in files) {
      val temporary = Files.createTempFile(path, ".$name", ".tmp")
      try {
        Files.writeString(temporary, text)
        Files.move(temporary, path.resolve(name), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
      } finally {
        Files.deleteIfExists(temporary)
      }
    }
    true
  } catch (_: IOException) {
    false
  }
}
