package io.github.mataku.nikol.app.acknowledgements

import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer

data class Acknowledgement(
  val name: String,
  val version: String?,
  val url: String?,
  val licenses: List<String>,
  val texts: List<String>,
)

object Acknowledgements {
  private val json = Json { ignoreUnknownKeys = true }

  fun fromArtifacts(text: String): List<Acknowledgement> {
    val artifacts = decoded(text, serializer<Artifact>()) ?: return emptyList()
    return artifacts.groupBy { it.name ?: it.artifactId }.map { (name, group) ->
      val licenses = group.flatMap { it.spdxLicenses }.distinctBy { it.identifier }
      Acknowledgement(
        name = name,
        version = group.map { it.version }.distinct().sortedWith(versionOrder).joinToString(", "),
        url = group.firstNotNullOfOrNull { it.scm?.url },
        licenses = licenses.map { it.name },
        texts = licenses.map { "texts/${it.identifier}.txt" },
      )
    }
  }

  fun fromNative(text: String): List<Acknowledgement> {
    val entries = decoded(text, serializer<NativeEntry>()) ?: return emptyList()
    return entries.map { Acknowledgement(it.name, it.version, it.url, it.licenses, it.texts.filter(::isInside)) }
  }

  fun merged(vararg lists: List<Acknowledgement>): List<Acknowledgement> = lists.flatMap { it }.sortedBy { it.name.lowercase() }

  // The paths are read from the app's own resources, but a path that climbs out could still point a reader at any file.
  private fun isInside(path: String): Boolean = !path.startsWith("/") && path.split('/').none { it == ".." }

  private val versionOrder = compareBy<String>({ it.split('.').getOrNull(0)?.toIntOrNull() }, { it.split('.').getOrNull(1)?.toIntOrNull() }, { it })

  private fun <T> decoded(text: String, serializer: kotlinx.serialization.KSerializer<T>): List<T>? = try {
    json.decodeFromString(ListSerializer(serializer), text)
  } catch (_: SerializationException) {
    null
  } catch (_: IllegalArgumentException) {
    null
  }

  @Serializable
  private data class Artifact(
    val artifactId: String,
    val version: String,
    val name: String? = null,
    val spdxLicenses: List<SpdxLicense> = emptyList(),
    val scm: Scm? = null,
  )

  @Serializable
  private data class SpdxLicense(val identifier: String, val name: String)

  @Serializable
  private data class Scm(val url: String? = null)

  @Serializable
  private data class NativeEntry(
    val name: String,
    val version: String? = null,
    val url: String? = null,
    val licenses: List<String> = emptyList(),
    val texts: List<String> = emptyList(),
  )
}
