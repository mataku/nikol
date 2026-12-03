package io.github.mataku.nikol.git

import io.github.mataku.nikol.state.AppState
import io.github.mataku.nikol.state.TerminalId
import io.github.mataku.nikol.terminal.isThisMachine

/**
 * The directory each terminal last reported, kept only when it came from this Mac and is a whole path:
 * another machine's path would name a repository here that it is not in, and a relative one would be read from nikol's own folder.
 */
fun AppState.placeDirectories(hostName: String): Map<TerminalId, String?> =
  terminals.mapValues { (_, info) -> info.directory.takeIf { it.startsWith("/") && isThisMachine(info.directoryHost, hostName) } }

/**
 * Follows the place of each terminal's directory, and reports the terminals whose place changed, all of one call's together.
 * Every call must come from one thread; [read] and [watch] may block it, so that thread must not be the UI's.
 */
class PanePlaces(
  private val home: String,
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
      old?.takeIf { it.directory == directory } ?: located(directory).also { if (it.place != old?.place) changed[id] = it.place }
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

  private fun located(directory: String?): Known {
    if (directory == null) return Known(null, null, null)
    val folder = gitFolderOf(directory, read)
    return Known(directory, folder?.git, placeOf(directory, folder, home, read))
  }

  private fun watchFolders() {
    val folders = known.values.mapNotNullTo(mutableSetOf()) { it.git }
    if (folders == watched) return
    watched = folders
    watch(folders)
  }
}
