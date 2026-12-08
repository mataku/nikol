package io.github.mataku.nikol.app.git

import io.github.mataku.nikol.app.terminal.directoryName

/** What a pane's header names: the repository, or the folder outside one, and the branch checked out there. */
data class PanePlace(val name: String, val branch: String?)

/** [git] holds HEAD; [root] is the folder whose `.git` led there, the top of the repository's files. */
data class GitFolder(val git: String, val root: String)

/** [read] gives a regular file's text, or null for anything else. */
fun panePlace(directory: String, home: String, read: (String) -> String?): PanePlace = placeOf(directory, gitFolderOf(directory, read), home, read)

/** The place of [directory] whose repository, found by [gitFolderOf], is [folder]. */
fun placeOf(directory: String, folder: GitFolder?, home: String, read: (String) -> String?): PanePlace {
  if (folder == null) return PanePlace(folderName(directory, home), null)
  return PanePlace(repositoryName(folder, read), branchOf(read("${folder.git}/HEAD")))
}

/** The folder that holds HEAD for the repository around [directory]: its `.git` folder, or the folder a `.git` file names, as in a worktree. */
fun gitFolderOf(directory: String, read: (String) -> String?): GitFolder? {
  var dir = directory.trimEnd('/')
  while (dir.isNotEmpty()) {
    if (read("$dir/.git/HEAD") != null) return GitFolder("$dir/.git", dir)
    // A folder named by a `.git` file counts only with a HEAD in it, as git has it, so that a repository's `.git` file cannot have any folder watched.
    val target = read("$dir/.git")?.let { GITDIR.find(it) }?.groupValues?.get(1)?.trim()?.ifEmpty { null }?.let { resolved(dir, it) }
    if (target != null && read("$target/HEAD") != null) return GitFolder(target, dir)
    dir = dir.substringBeforeLast('/', "")
  }
  return null
}

/** The branch name, or the first 7 characters of the commit when no branch is checked out. */
fun branchOf(head: String?): String? {
  val text = head?.trim() ?: return null
  BRANCH.matchEntire(text)?.let { return it.groupValues[1] }
  return text.takeIf { COMMIT.matches(it) }?.take(SHORT_COMMIT)
}

// A worktree's git folder names the repository's own in `commondir`; a submodule's has none and is named after its folder.
private fun repositoryName(folder: GitFolder, read: (String) -> String?): String {
  val common = read("${folder.git}/commondir")?.trim()?.ifEmpty { null }?.let { resolved(folder.git, it) } ?: return directoryName(folder.root)
  val main = if (directoryName(common) == ".git") common.substringBeforeLast('/') else common
  val name = directoryName(main).removeSuffix(".git")
  val inside = folder.root.removePrefix("$main/").takeIf { it != folder.root }
  return "$name/${inside ?: directoryName(folder.root)}"
}

private fun folderName(directory: String, home: String): String {
  val trimmed = directory.trimEnd('/')
  return when {
    trimmed.isEmpty() -> "/"
    trimmed == home.trimEnd('/') -> "~"
    else -> directoryName(trimmed)
  }
}

private fun resolved(base: String, path: String): String {
  val parts = ArrayDeque<String>()
  val joined = if (path.startsWith("/")) path else "$base/$path"
  for (part in joined.split('/')) {
    when (part) {
      "", "." -> Unit
      ".." -> parts.removeLastOrNull()
      else -> parts.addLast(part)
    }
  }
  return "/" + parts.joinToString("/")
}

private val GITDIR = Regex("^gitdir: (.+)$", RegexOption.MULTILINE)
private val BRANCH = Regex("^ref: refs/heads/(.+)$")
private val COMMIT = Regex("^[0-9a-f]{7,}$")
private const val SHORT_COMMIT = 7
