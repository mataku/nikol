package io.github.mataku.nikol.app.git

import io.github.mataku.nikol.app.state.AppState
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.terminal.runtime.isThisMachine

/**
 * The directory each terminal last reported, kept only when it came from this Mac and is a whole path:
 * another machine's path would name a repository here that it is not in, and a relative one would be read from nikol's own folder.
 * It is only a candidate: [placeDirectory] decides what is read.
 */
fun AppState.placeDirectories(hostName: String): Map<TerminalId, String?> =
  terminals.mapValues { (_, info) -> info.directory.takeIf { it.startsWith("/") && isThisMachine(info.directoryHost, hostName) } }

/**
 * The directory whose repository a pane names, given the one its terminal [reported] (OSC 7) and the shell's working directory as the system has it.
 * Any program's output can carry OSC 7, one over ssh included, so the report counts only at or under [system], and the folders [gitFolderOf] reads
 * never lie under an automounted root: reading `/net/host/x/.git` would mount another machine's share, or block on one that stopped answering.
 * The cost is accepted: a nested shell that leaves the outer shell's folder shows the outer one's repository, and a folder reached through a link shows by its real path.
 */
fun placeDirectory(reported: String, system: String?, automounted: (String) -> Boolean): String? {
  if (system == null) return null
  val directory = reported.takeIf { isPlain(it) && isInside(it, system) } ?: system
  return directory.takeIf { isPlain(it) && !automounted(it) }
}

private fun isInside(path: String, folder: String): Boolean {
  val base = folder.trimEnd('/')
  return path.trimEnd('/') == base || path.startsWith("$base/")
}

// A `..` or `.` would let a path that starts under the shell's folder reach any other, and the walk up in [gitFolderOf] would not see where it goes.
private fun isPlain(path: String): Boolean = path.startsWith("/") && path.split('/').none { it == "." || it == ".." }


/**
 * Follows the place of each terminal's directory, and reports the terminals whose place changed, all of one call's together.
 * Every call must come from one thread; [system], [read] and [watch] may block it, so that thread must not be the UI's.
 * [system] gives a terminal's working directory as the system has it, or null when it is not known.
 * [automounted] tells a path under a root the system mounts on first use, which differs by OS.
 */
class PanePlaces(
  private val home: String,
  private val system: (TerminalId) -> String?,
  private val automounted: (String) -> Boolean,
  private val read: (String) -> String?,
  private val watch: (Set<String>) -> Unit,
  private val report: (Map<TerminalId, PanePlace?>) -> Unit,
) {
  private class Known(val directory: String?, val git: String?, val place: PanePlace?)

  private var known = emptyMap<TerminalId, Known>()
  private var watched = emptySet<String>()

  /** [directories] holds every terminal, with null where its directory is not known. */
  fun follow(directories: Map<TerminalId, String?>) {
    val before = known
    val changed = mutableMapOf<TerminalId, PanePlace?>()
    known = directories.mapValues { (id, directory) ->
      val old = before[id]
      old?.takeIf { it.directory == directory } ?: located(directory, id).also { if (it.place != old?.place) changed[id] = it.place }
    }
    if (changed.isNotEmpty()) report(changed)
    watchFolders()
  }

  /** Reads HEAD again in every repository followed, after HEAD changed in one of the folders given to [watch]. */
  fun headsChanged() {
    val branches = known.values.mapNotNullTo(mutableSetOf()) { it.git }.associateWith { branchOf(read("$it/HEAD")) }
    val changed = mutableMapOf<TerminalId, PanePlace?>()
    known = known.mapValues { (id, old) ->
      val place = old.place ?: return@mapValues old
      val git = old.git ?: return@mapValues old
      val branch = branches[git]
      if (branch == place.branch) return@mapValues old
      Known(old.directory, git, place.copy(branch = branch)).also { changed[id] = it.place }
    }
    if (changed.isNotEmpty()) report(changed)
  }

  // [Known.directory] keeps the report, so that the system is asked again only when the report changes, as after a cd.
  // Not when the system did not know the folder yet, as right after the shell starts: kept, the pane would show no place until the next cd.
  private fun located(reported: String?, id: TerminalId): Known {
    if (reported == null) return Known(null, null, null)
    val system = system(id) ?: return Known(null, null, null)
    val directory = placeDirectory(reported, system, automounted) ?: return Known(reported, null, null)
    val folder = gitFolderOf(directory, read)
    return Known(reported, folder?.git, placeOf(directory, folder, home, read))
  }

  private fun watchFolders() {
    val folders = known.values.mapNotNullTo(mutableSetOf()) { it.git }
    if (folders == watched) return
    watched = folders
    watch(folders)
  }
}
