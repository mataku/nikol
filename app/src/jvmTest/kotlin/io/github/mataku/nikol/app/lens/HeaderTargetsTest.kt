package io.github.mataku.nikol.app.lens

import io.github.mataku.nikol.lens.core.LensButton
import io.github.mataku.nikol.lens.runtime.LensHeaderItem
import io.github.mataku.nikol.lens.runtime.LensNode
import io.github.mataku.nikol.lens.runtime.ListedLens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HeaderTargetsTest {
  private val clock = LensButton(icon = "scheduler.svg", label = "Scheduler")

  @Test
  fun everyLensThatOpensComesByFolderNameAndTheSchedulerLast() {
    val targets = headerTargets(
      popups = listOf(ListedLens("containers", "Containers"), ListedLens("inbox", "Inbox")),
      panel = ListedLens("timeline", "Timeline", LensButton(label = "Plan")),
      sides = listOf(ListedLens("inbox", "Inbox", LensButton(label = "Inbox")), ListedLens("agents", "Agents")),
      schedulerButton = clock,
    )
    assertEquals(
      listOf(
        HeaderTarget("agents", "Agents", HeaderKind.SIDE, null),
        HeaderTarget("containers", "Containers", HeaderKind.POPUP, null),
        HeaderTarget("inbox", "Inbox", HeaderKind.SIDE, LensButton(label = "Inbox")),
        HeaderTarget("timeline", "Timeline", HeaderKind.PANEL, LensButton(label = "Plan")),
        HeaderTarget("scheduler", "Scheduler", HeaderKind.SCHEDULER, clock),
      ),
      targets,
    )
    assertEquals(LensHeaderItem("inbox", "Inbox", "side"), lensHeaderItem(targets[2]))
    assertEquals(LensHeaderItem("timeline", "Timeline", "panel", "Your plan"), lensHeaderItem(HeaderTarget("timeline", "Timeline", HeaderKind.PANEL, LensButton(label = "Plan", tooltip = "Your plan"))))
  }

  @Test
  fun aLensNamedLikeTheSchedulerIsLeftOut() {
    val targets = headerTargets(listOf(ListedLens("scheduler", "Mine")), null, emptyList(), clock)
    assertEquals(listOf(HeaderTarget("scheduler", "Scheduler", HeaderKind.SCHEDULER, clock)), targets)
  }

  @Test
  fun theHeaderLensReplacesWhatItGivesOfTheManifestsButton() {
    val manifest = LensButton(icon = "inbox.svg", label = "Inbox", tooltip = "Mail", svg = "<svg/>")
    assertEquals(manifest.copy(tooltip = null), headerButtonLook(manifest, LensNode.HeaderButton("inbox")))
    assertEquals(LensButton("play", "Inbox", "Read", null), headerButtonLook(manifest, LensNode.HeaderButton("inbox", icon = "play", tooltip = "Read")))
    assertEquals(LensButton("box.svg", "Box", "Docker", "<g/>"), headerButtonLook(null, LensNode.HeaderButton("c", icon = "box.svg", label = "Box", tooltip = "Docker", svg = "<g/>")))
    assertEquals(LensButton(null, "Box", null, null), headerButtonLook(null, LensNode.HeaderButton("c", label = "Box")))
  }

  @Test
  fun onlyButtonsTheHeaderShowsCountAsShown() {
    val buttons = mapOf("inbox" to LensButton(label = "Inbox"), "containers" to null, "scheduler" to clock)
    val tree = LensNode.Row(
      listOf(
        LensNode.HeaderButton("inbox"),
        LensNode.HeaderButton("containers"),
        LensNode.HeaderButton("gone", label = "Gone"),
        LensNode.Button("own", listOf(LensNode.HeaderButton("scheduler"))),
      ),
    )
    assertEquals(setOf("inbox", "scheduler"), shownHeaderButtons(tree, buttons))
    assertEquals(setOf("containers"), shownHeaderButtons(LensNode.HeaderButton("containers", label = "Box"), buttons))
    assertEquals(emptySet(), shownHeaderButtons(null, buttons))
  }

  @Test
  fun aButtonWithNeitherIconNorLabelShowsNothing() {
    assertNull(headerButtonLook(null, LensNode.HeaderButton("containers")))
    assertNull(headerButtonLook(LensButton(tooltip = "Only a tooltip"), LensNode.HeaderButton("containers", tooltip = "Still nothing")))
  }
}
