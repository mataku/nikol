package io.github.mataku.nikol.app.acknowledgements

private const val ROOT = "acknowledgements"

object AcknowledgementResources {
  fun load(): List<Acknowledgement> = Acknowledgements.merged(
    read("artifacts.json")?.let(Acknowledgements::fromArtifacts).orEmpty(),
    read("native.json")?.let(Acknowledgements::fromNative).orEmpty(),
  )

  fun text(path: String): String? = read(path)

  private fun read(path: String): String? =
    AcknowledgementResources::class.java.classLoader.getResourceAsStream("$ROOT/$path")?.use { it.readBytes().decodeToString() }
}
