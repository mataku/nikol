package io.github.mataku.nikol.app.control

import io.github.mataku.nikol.app.delegation.MAX_ROLE_BYTES
import io.github.mataku.nikol.app.delegation.ORCHESTRATOR_ROLE
import io.github.mataku.nikol.app.delegation.PROJECT_ROLE
import io.github.mataku.nikol.app.delegation.RoleFields
import io.github.mataku.nikol.app.delegation.roleFieldsProblem
import io.github.mataku.nikol.app.delegation.withFields
import io.github.mataku.nikol.app.delegation.fields
import io.github.mataku.nikol.app.settings.SettingsFile
import java.nio.file.FileAlreadyExistsException
import java.nio.file.StandardOpenOption
import io.github.mataku.nikol.app.delegation.ROLE_EXTENSION
import io.github.mataku.nikol.app.delegation.Role
import io.github.mataku.nikol.app.delegation.isRoleName
import io.github.mataku.nikol.app.delegation.isWorkerRoleName
import io.github.mataku.nikol.app.delegation.parseRole
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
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
  fun read(name: String): Read = when (val text = text(name)) {
    is Text.Found -> Read.Found(parseRole(name, text.text))
    Text.Missing -> Read.Missing
    Text.TooLong -> Read.TooLong
    is Text.Unreadable -> Read.Unreadable(text.reason)
  }

  /** The orchestrator's role and the projects' first, also while they have no file, then the workers' by name, for the settings. */
  fun entries(): List<RoleEntry> = (listOf(ORCHESTRATOR_ROLE, PROJECT_ROLE) + workerNames().take(MAX_SHOWN_ROLES)).map { name ->
    when (val read = read(name)) {
      is Read.Found -> RoleEntry(name, read.role, null)
      Read.Missing -> RoleEntry(name, null, null)
      Read.TooLong -> RoleEntry(name, null, "longer than ${MAX_ROLE_BYTES / 1024} KiB")
      is Read.Unreadable -> RoleEntry(name, null, "cannot be read (${read.reason})")
    }
  }

  /** Null when the frontmatter was written, or else why not. The file is read again first and [change] applied to its fields as they are then, so a body or a field edited elsewhere stays. */
  fun save(name: String, change: (RoleFields) -> RoleFields): String? {
    if (!isRoleName(name)) return "$name is not a role's name"
    val text = when (val read = text(name)) {
      is Text.Found -> read.text
      Text.Missing -> return "$name$ROLE_EXTENSION is gone"
      Text.TooLong -> return "$name$ROLE_EXTENSION is longer than ${MAX_ROLE_BYTES / 1024} KiB"
      is Text.Unreadable -> return "$name$ROLE_EXTENSION cannot be read (${read.reason})"
    }
    val fields = change(parseRole(name, text).fields)
    roleFieldsProblem(fields)?.let { return it }
    return try {
      SettingsFile(path(name)).write(withFields(text, fields))
      null
    } catch (e: IOException) {
      "$name$ROLE_EXTENSION cannot be written (${e.message})"
    }
  }

  /** Null when an empty role was made; an existing file is never replaced. Only for the user's own click in the settings. */
  fun create(name: String): String? = createWith(name, "")

  /** As [create], with [text] in the new file. A link already there, also one to nothing, counts as an existing file. */
  fun createWith(name: String, text: String): String? {
    if (!isRoleName(name)) return "a role's name is lowercase letters, digits and -, starting with a letter or a digit"
    try {
      Files.createDirectories(folder)
    } catch (e: IOException) {
      return "the roles folder cannot be made (${e.message})"
    }
    return try {
      Files.write(path(name), text.encodeToByteArray(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
      null
    } catch (_: FileAlreadyExistsException) {
      "$name$ROLE_EXTENSION already exists"
    } catch (e: IOException) {
      "$name$ROLE_EXTENSION cannot be made (${e.message})"
    }
  }

  /** Whether the role's file is there, and when it is, whether it has any instructions; a link to nothing is there, since it cannot be created over. */
  fun presence(name: String): Presence = when (val read = read(name)) {
    is Read.Found -> if (read.role.instructions.isBlank()) Presence.EMPTY else Presence.PRESENT
    Read.Missing -> if (Files.exists(path(name), LinkOption.NOFOLLOW_LINKS)) Presence.PRESENT else Presence.MISSING
    Read.TooLong, is Read.Unreadable -> Presence.PRESENT
  }

  /** Null when the role's file is gone; a link is removed, not the file it points to. */
  fun delete(name: String): String? {
    if (!isRoleName(name)) return "$name is not a role's name"
    return try {
      Files.deleteIfExists(path(name))
      null
    } catch (e: IOException) {
      "$name$ROLE_EXTENSION cannot be deleted (${e.message})"
    }
  }

  fun path(name: String): Path = folder.resolve("$name$ROLE_EXTENSION")

  private sealed interface Text {
    data class Found(val text: String) : Text

    data object Missing : Text

    data object TooLong : Text

    data class Unreadable(val reason: String?) : Text
  }

  private fun text(name: String): Text {
    if (!isRoleName(name)) return Text.Missing
    val path = path(name)
    if (!Files.isRegularFile(path)) return Text.Missing
    return try {
      val bytes = Files.newInputStream(path).use { it.readNBytes(MAX_ROLE_BYTES + 1) }
      if (bytes.size > MAX_ROLE_BYTES) Text.TooLong else Text.Found(bytes.decodeToString())
    } catch (e: IOException) {
      Text.Unreadable(e.message)
    }
  }

  private companion object {
    const val MAX_SHOWN_ROLES = 200
  }
}

enum class Presence { MISSING, PRESENT, EMPTY }

/** A role as the settings show it: [role] is null when its file is missing or [problem] says why it cannot be read. */
data class RoleEntry(val name: String, val role: Role?, val problem: String?)
