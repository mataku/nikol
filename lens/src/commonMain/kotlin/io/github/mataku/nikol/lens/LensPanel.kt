package io.github.mataku.nikol.lens

/** [error] shows under the tree only while there is a tree: opening the panel for an error would resize the terminal under the user. */
data class LensPanel(
  val name: String,
  val tree: LensNode?,
  val error: String?,
  val id: String = "",
  val popup: LensPopup? = null,
  val button: LensButton? = null,
) {
  val isShown: Boolean get() = tree != null
}
