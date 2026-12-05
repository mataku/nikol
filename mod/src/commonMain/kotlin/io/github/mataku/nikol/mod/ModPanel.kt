package io.github.mataku.nikol.mod

/** [error] shows under the tree only while there is a tree: opening the panel for an error would resize the terminal under the user. */
data class ModPanel(
  val name: String,
  val tree: ModNode?,
  val error: String?,
  val id: String = "",
  val popup: ModPopup? = null,
  val button: ModButton? = null,
) {
  val isShown: Boolean get() = tree != null
}
