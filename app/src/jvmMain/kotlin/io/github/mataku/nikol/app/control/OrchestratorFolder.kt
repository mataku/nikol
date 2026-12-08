package io.github.mataku.nikol.app.control

import io.github.mataku.nikol.app.delegation.ORCHESTRATOR_ROLE
import io.github.mataku.nikol.app.delegation.Role
import io.github.mataku.nikol.app.state.OrchestratorFiles
import java.nio.file.Path

/** The orchestrator's role from [roles], and its launch files in [folder], a folder of nikol's own. */
class OrchestratorFolder(private val roles: RoleFiles, private val path: Path) : OrchestratorFiles {
  override val folder: String = path.toString()

  override fun read(): Role? = (roles.read(ORCHESTRATOR_ROLE) as? RoleFiles.Read.Found)?.role

  override fun write(files: Map<String, String>): Boolean = writeReplacingLinks(path, files)
}
