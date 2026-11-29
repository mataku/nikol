package io.github.mataku.nikol.control

import io.github.mataku.nikol.run.MAX_ROLE_BYTES
import io.github.mataku.nikol.run.ROLE_EXTENSION
import io.github.mataku.nikol.run.Role
import io.github.mataku.nikol.run.isRoleName
import io.github.mataku.nikol.run.isWorkerRoleName
import io.github.mataku.nikol.run.parseRole
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.isDirectory

/** The role files in [folder], read again on each call so that an edited file counts at once. */
class RoleFiles(val folder: Path) {
  sealed interface Read {
    data class Found(val role: Role) : Read

    data object Missing : Read

    data object TooLong : Read

    data class Unreadable(val reason: String?) : Read
  }

  /** The names of the workers' roles, sorted; the orchestrator's is left out. */
  fun workerNames(): List<String> {
    if (!folder.isDirectory()) return emptyList()
    return Files.list(folder).use { files ->
      files.map { it.fileName.toString() }
        .filter { it.endsWith(ROLE_EXTENSION) }
        .map { it.removeSuffix(ROLE_EXTENSION) }
        .filter(::isWorkerRoleName)
        .toList()
    }.sorted()
  }

  // Links are followed, since a dotfiles setup may link the folder or each file; the name check keeps the path inside the folder.
  fun read(name: String): Read {
    if (!isRoleName(name)) return Read.Missing
    val path = folder.resolve("$name$ROLE_EXTENSION")
    if (!Files.isRegularFile(path)) return Read.Missing
    return try {
      val bytes = Files.newInputStream(path).use { it.readNBytes(MAX_ROLE_BYTES + 1) }
      if (bytes.size > MAX_ROLE_BYTES) Read.TooLong else Read.Found(parseRole(name, bytes.decodeToString()))
    } catch (e: IOException) {
      Read.Unreadable(e.message)
    }
  }
}
