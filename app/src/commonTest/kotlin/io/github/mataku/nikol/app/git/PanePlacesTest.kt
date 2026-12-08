package io.github.mataku.nikol.app.git

import io.github.mataku.nikol.app.state.AppState
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.state.TerminalInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PanePlacesTest {
  private val files = mutableMapOf(
    "/Users/me/a/.git/HEAD" to "ref: refs/heads/main",
    "/Users/me/b/.git/HEAD" to "ref: refs/heads/develop",
  )
  private val reads = mutableListOf<String>()
  private val reported = mutableListOf<Map<TerminalId, PanePlace?>>()
  private var watched: Set<String> = emptySet()
  private val shells = mutableMapOf<TerminalId, String?>()
  private val places = PanePlaces(
    home = "/Users/me",
    system = { if (it in shells) shells[it] else "/Users/me" },
    automounted = ::underNet,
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

  @Test
  fun aReportUnderAnAutomountedRootIsNeverRead() {
    shells[TerminalId(1)] = "/"

    places.follow(mapOf(TerminalId(1) to "/net/server/share/repo"))

    assertTrue(reads.isEmpty())
    assertEquals(emptySet<String>(), watched)
  }

  @Test
  fun aReportOutsideTheShellsFolderGivesWayToTheShells() {
    shells[TerminalId(1)] = "/Users/me/b"

    places.follow(mapOf(TerminalId(1) to "/Users/me/a"))

    assertTrue(reads.none { it.startsWith("/Users/me/a/") })
    assertEquals(listOf<Map<TerminalId, PanePlace?>>(mapOf(TerminalId(1) to PanePlace("b", "develop"))), reported)
  }

  @Test
  fun nothingIsReadWhileTheShellsFolderIsUnknown() {
    shells[TerminalId(1)] = null

    places.follow(mapOf(TerminalId(1) to "/Users/me/a"))

    assertTrue(reads.isEmpty())
  }

  @Test
  fun aShellsFolderLearnedLaterIsAskedForAgainWithoutACd() {
    shells[TerminalId(1)] = null
    places.follow(mapOf(TerminalId(1) to "/Users/me/a"))
    shells[TerminalId(1)] = "/Users/me/a"

    places.follow(mapOf(TerminalId(1) to "/Users/me/a", TerminalId(2) to null))

    assertEquals("main", reported.last()[TerminalId(1)]?.branch)
  }

  @Test
  fun aPlaceDirectoryIsTheReportOnlyAtOrUnderTheShellsFolder() {
    assertEquals("/Users/me/a/src", placeDirectory("/Users/me/a/src", "/Users/me/a", ::underNet))
    assertEquals("/Users/me/a", placeDirectory("/Users/me/a", "/Users/me/a/", ::underNet))
    assertEquals("/Users/me/a", placeDirectory("/Users/me/ab", "/Users/me/a", ::underNet))
    assertEquals("/Users/me/a", placeDirectory("/Users/me/a/../../../net/server", "/Users/me/a", ::underNet))
    assertNull(placeDirectory("/Users/me/a", null, ::underNet))
  }

  @Test
  fun aPathTheSystemWouldMountIsNotRead() {
    assertNull(placeDirectory("/net/server/x", "/", ::underNet))
    assertEquals("/Users/me/a", placeDirectory("/Users/me/a", "/", ::underNet))
  }

  private fun underNet(path: String) = path == "/net" || path.startsWith("/net/")
}
