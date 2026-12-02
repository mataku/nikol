package io.github.mataku.nikol.git

import io.github.mataku.nikol.state.AppState
import io.github.mataku.nikol.state.TerminalId
import io.github.mataku.nikol.state.TerminalInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PanePlacesTest {
  private val files = mutableMapOf(
    "/Users/me/a/.git/HEAD" to "ref: refs/heads/main",
    "/Users/me/b/.git/HEAD" to "ref: refs/heads/develop",
  )
  private val reads = mutableListOf<String>()
  private val reported = mutableListOf<Map<TerminalId, PanePlace?>>()
  private var watched: Set<String> = emptySet()
  private val places = PanePlaces(
    home = "/Users/me",
    read = { path ->
      reads += path
      files[path]
    },
    watch = { watched = it },
    report = { reported += it },
  )

  @Test
  fun onlyDirectoriesFromThisMacAreFollowed() {
    val state = AppState(
      terminals = mapOf(
        TerminalId(1) to TerminalInfo(directory = "/Users/me/a", directoryHost = "mac.local"),
        TerminalId(2) to TerminalInfo(directory = "/home/me/a", directoryHost = "server"),
        TerminalId(3) to TerminalInfo(),
        TerminalId(4) to TerminalInfo(directory = "foo/bar"),
      ),
    )
    assertEquals(
      mapOf(TerminalId(1) to "/Users/me/a", TerminalId(2) to null, TerminalId(3) to null, TerminalId(4) to null),
      state.placeDirectories("mac.local"),
    )
  }

  @Test
  fun aNewDirectoryIsReportedWithItsRepositoryAndWatched() {
    places.follow(mapOf(TerminalId(1) to "/Users/me/a"))

    assertEquals(listOf<Map<TerminalId, PanePlace?>>(mapOf(TerminalId(1) to PanePlace("a", "main"))), reported)
    assertEquals(setOf("/Users/me/a/.git"), watched)
  }

  @Test
  fun anUnchangedDirectoryIsNotReadAgain() {
    places.follow(mapOf(TerminalId(1) to "/Users/me/a"))
    reads.clear()

    places.follow(mapOf(TerminalId(1) to "/Users/me/a", TerminalId(2) to "/Users/me/b"))

    assertTrue(reads.none { it.startsWith("/Users/me/a/") })
    assertEquals(listOf<Map<TerminalId, PanePlace?>>(mapOf(TerminalId(1) to PanePlace("a", "main")), mapOf(TerminalId(2) to PanePlace("b", "develop"))), reported)
  }

  @Test
  fun aCheckoutIsReportedForEveryPaneAtOnceAndReadOnceForTheirRepository() {
    places.follow(mapOf(TerminalId(1) to "/Users/me/a", TerminalId(2) to "/Users/me/a/src"))
    reported.clear()
    reads.clear()
    files["/Users/me/a/.git/HEAD"] = "ref: refs/heads/feature"

    places.headsChanged()

    assertEquals(listOf("/Users/me/a/.git/HEAD"), reads)
    assertEquals(listOf<Map<TerminalId, PanePlace?>>(mapOf(TerminalId(1) to PanePlace("a", "feature"), TerminalId(2) to PanePlace("a", "feature"))), reported)
  }

  @Test
  fun aChangeInTheGitFolderThatKeepsTheBranchReportsNothing() {
    places.follow(mapOf(TerminalId(1) to "/Users/me/a"))
    reported.clear()

    places.headsChanged()

    assertTrue(reported.isEmpty())
  }

  @Test
  fun aClosedTerminalsRepositoryIsNoLongerWatched() {
    places.follow(mapOf(TerminalId(1) to "/Users/me/a", TerminalId(2) to "/Users/me/b"))

    places.follow(mapOf(TerminalId(2) to "/Users/me/b"))

    assertEquals(setOf("/Users/me/b/.git"), watched)
  }

  @Test
  fun aDirectoryThatGoesAwayIsReportedAsUnknown() {
    places.follow(mapOf(TerminalId(1) to "/Users/me/a"))
    reported.clear()

    places.follow(mapOf(TerminalId(1) to null))

    assertEquals(listOf(mapOf<TerminalId, PanePlace?>(TerminalId(1) to null)), reported)
    assertEquals(emptySet<String>(), watched)
  }
}
