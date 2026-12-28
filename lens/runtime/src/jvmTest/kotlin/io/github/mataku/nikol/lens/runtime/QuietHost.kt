package io.github.mataku.nikol.lens.runtime

/** A host for a lens whose calls do not matter to the test. */
internal object QuietHost : LensHost {
  override fun readTextFile(path: String): String? = null

  override fun listFolder(path: String): String? = null

  override fun watchFolder(path: String) = Unit

  override fun timerAfter(millis: Long, id: String) = Unit

  override fun run(name: String, argsJson: String) = Unit
}
