package io.github.mataku.nikol.app.lens

import io.github.mataku.nikol.lens.core.LensButton
import io.github.mataku.nikol.lens.runtime.LensHeaderItem
import io.github.mataku.nikol.lens.runtime.LensNode
import io.github.mataku.nikol.lens.runtime.ListedLens

/** How a header button opens what it names. */
enum class HeaderKind(val id: String) { POPUP("popup"), SIDE("side"), PANEL("panel"), SCHEDULER("scheduler") }

/** Something a header button can open and close: a popup, side or panel lens, by its folder name, or Nikol's Scheduler; [button] is its manifest's, if any. */
data class HeaderTarget(val id: String, val name: String, val kind: HeaderKind, val button: LensButton?)

/** The id a header lens names the Scheduler by. */
const val SCHEDULER_HEADER_ID = "scheduler"

/**
 * Everything a header button can open, in the order the tab bar showed them before the header became a lens: the lenses by folder name, then the Scheduler.
 * [panel] is the panel lens running, which alone the panel shows; [schedulerButton] is the Scheduler's, which [SCHEDULER_BUTTON] gives in the app.
 */
// A lens in a folder named like the Scheduler's id is left out rather than shown under the same id, where ui.headerButton could not tell the two apart.
fun headerTargets(popups: List<ListedLens>, panel: ListedLens?, sides: List<ListedLens>, schedulerButton: LensButton? = SCHEDULER_BUTTON): List<HeaderTarget> = buildList {
  // A side lens with a popup section is listed among the popups too, but its button opens the side.
  val sideIds = sides.mapTo(HashSet()) { it.id }
  popups.filter { it.id !in sideIds }.forEach { add(HeaderTarget(it.id, it.name, HeaderKind.POPUP, it.button)) }
  panel?.takeIf { it.id.isNotEmpty() }?.let { add(HeaderTarget(it.id, it.name, HeaderKind.PANEL, it.button)) }
  sides.forEach { add(HeaderTarget(it.id, it.name, HeaderKind.SIDE, it.button)) }
}.filter { it.id != SCHEDULER_HEADER_ID }.sortedBy { it.id } + HeaderTarget(SCHEDULER_HEADER_ID, "Scheduler", HeaderKind.SCHEDULER, schedulerButton)

fun lensHeaderItem(target: HeaderTarget): LensHeaderItem = LensHeaderItem(target.id, target.name, target.kind.id, target.button?.tooltip)

val SCHEDULER_BUTTON = LensButton(
  icon = "scheduler.svg",
  label = "Scheduler",
  tooltip = "Tasks that start an agent on a schedule",
  svg = object {}.javaClass.getResource("/icon/scheduler.svg")?.readText(),
)

/**
 * How a header button looks: the header lens's [node] overrides its manifest's [button], an icon with its file as one; null when it has neither an icon nor a label to show.
 * Only the header lens gives a tooltip, so that the buttons show none unless the user's header asks for them, with the manifest's from `state.header.items` or one of its own.
 */
fun headerButtonLook(button: LensButton?, node: LensNode.HeaderButton): LensButton? {
  val icon = node.icon ?: button?.icon
  val svg = if (node.icon != null) node.svg else button?.svg
  val label = node.label ?: button?.label
  if (icon == null && label == null) return null
  return LensButton(icon, label, node.tooltip, svg)
}

/** The ids whose button the header lens's [tree] shows, which [buttons] names and which has an icon or a label to show. */
fun shownHeaderButtons(tree: LensNode?, buttons: Map<String, LensButton?>): Set<String> = buildSet {
  fun visit(node: LensNode) {
    when (node) {
      is LensNode.HeaderButton -> if (node.id in buttons && headerButtonLook(buttons[node.id], node) != null) add(node.id)
      is LensNode.Row -> node.children.forEach(::visit)
      is LensNode.Button -> node.children.forEach(::visit)
      else -> Unit
    }
  }
  tree?.let(::visit)
}
