package io.github.mataku.nikol.app.git

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PanePlaceTest {
  private val home = "/Users/me"

  private fun place(directory: String, vararg files: Pair<String, String>): PanePlace = panePlace(directory, home, mapOf(*files)::get)

  @Test
  fun aRepositoryShowsItsFolderNameAndBranch() {
    assertEquals(PanePlace("nikol", "develop"), place("/Users/me/src/nikol", "/Users/me/src/nikol/.git/HEAD" to "ref: refs/heads/develop\n"))
  }

  @Test
  fun aFolderInsideARepositoryShowsTheRepositoryOnly() {
    assertEquals(PanePlace("nikol", "develop"), place("/Users/me/src/nikol/src/main/", "/Users/me/src/nikol/.git/HEAD" to "ref: refs/heads/develop"))
  }

  @Test
  fun aWorktreeInsideTheMainCheckoutShowsItsPathFromTheRepository() {
    val worktree = "/Users/me/src/nikol/.claude/worktrees/pane-header"
    val files = arrayOf(
      "/Users/me/src/nikol/.git/HEAD" to "ref: refs/heads/develop",
      "$worktree/.git" to "gitdir: /Users/me/src/nikol/.git/worktrees/pane-header\n",
      "/Users/me/src/nikol/.git/worktrees/pane-header/HEAD" to "ref: refs/heads/feature/pane-header",
      "/Users/me/src/nikol/.git/worktrees/pane-header/commondir" to "../..\n",
    )
    assertEquals(PanePlace("nikol/.claude/worktrees/pane-header", "feature/pane-header"), place("$worktree/src", *files))
  }

  @Test
  fun aWorktreeOutsideTheMainCheckoutShowsTheRepositoryAndItsFolderName() {
    val files = arrayOf(
      "/Users/me/work/pane-header/.git" to "gitdir: ../../src/nikol/.git/worktrees/pane-header",
      "/Users/me/src/nikol/.git/worktrees/pane-header/HEAD" to "ref: refs/heads/feature/pane-header",
      "/Users/me/src/nikol/.git/worktrees/pane-header/commondir" to "/Users/me/src/nikol/.git",
    )
    assertEquals(PanePlace("nikol/pane-header", "feature/pane-header"), place("/Users/me/work/pane-header", *files))
  }

  @Test
  fun aWorktreeOfABareRepositoryNamesTheRepositoryWithoutItsSuffix() {
    val files = arrayOf(
      "/Users/me/work/main/.git" to "gitdir: /Users/me/repos/nikol.git/worktrees/main",
      "/Users/me/repos/nikol.git/worktrees/main/HEAD" to "ref: refs/heads/main",
      "/Users/me/repos/nikol.git/worktrees/main/commondir" to "../..",
    )
    assertEquals(PanePlace("nikol/main", "main"), place("/Users/me/work/main", *files))
  }

  @Test
  fun aSubmoduleShowsItsOwnFolderName() {
    val files = arrayOf(
      "/Users/me/src/app/vendor/lib/.git" to "gitdir: ../../.git/modules/lib",
      "/Users/me/src/app/.git/modules/lib/HEAD" to "0123456789abcdef0123456789abcdef01234567",
    )
    assertEquals(PanePlace("lib", "0123456"), place("/Users/me/src/app/vendor/lib", *files))
  }

  @Test
  fun aDetachedHeadShowsTheFirstSevenCharactersOfTheCommit() {
    assertEquals("abcdef0", branchOf("abcdef0123456789\n"))
  }

  @Test
  fun aHeadThatIsNeitherABranchNorACommitShowsNoBranch() {
    assertNull(branchOf("ref: refs/remotes/origin/main"))
    assertNull(branchOf("not a head"))
    assertNull(branchOf(null))
  }

  @Test
  fun aFolderOutsideAnyRepositoryShowsItsNameWithoutABranch() {
    assertEquals(PanePlace("Downloads", null), place("/Users/me/Downloads"))
  }

  @Test
  fun theHomeFolderShowsATilde() {
    assertEquals(PanePlace("~", null), place("/Users/me/"))
  }

  @Test
  fun theRootFolderShowsASlash() {
    assertEquals(PanePlace("/", null), place("/"))
  }

  @Test
  fun aGitFileThatNamesNoFolderIsPassedOver() {
    assertEquals(
      PanePlace("src", "main"),
      place("/Users/me/src/broken", "/Users/me/src/broken/.git" to "nothing here", "/Users/me/src/.git/HEAD" to "ref: refs/heads/main"),
    )
  }

  @Test
  fun theGitFolderOfAWorktreeIsFoundForWatching() {
    val files = mapOf(
      "/Users/me/w/.git" to "gitdir: ../src/nikol/.git/worktrees/w",
      "/Users/me/src/nikol/.git/worktrees/w/HEAD" to "ref: refs/heads/w",
    )
    assertEquals("/Users/me/src/nikol/.git/worktrees/w", gitFolderOf("/Users/me/w", files::get)?.git)
  }

  @Test
  fun aGitFileNamingAFolderWithoutHeadIsPassedOver() {
    val files = mapOf("/Users/me/w/.git" to "gitdir: /private/tmp")
    assertNull(gitFolderOf("/Users/me/w", files::get))
  }
}
