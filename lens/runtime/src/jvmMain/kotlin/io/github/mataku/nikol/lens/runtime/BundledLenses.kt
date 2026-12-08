package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.platform.file.nikolSupportFolder
import java.io.IOException
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText

/** The lenses shipped in the app's resources under `lenses/`, by folder name, with their files. */
val BUNDLED_LENSES: Map<String, List<String>> = mapOf("footer" to listOf("manifest.json", "main.js"), "header" to listOf("manifest.json", "main.js"), "sidebar" to listOf("manifest.json", "main.js"))

fun defaultBundledLensesPath(): Path = nikolSupportFolder().resolve("bundled-lenses")

// Written out rather than read from the jar, so that LensRuntime loads them as it loads any lens folder.
// A file is written only when its text differs: a new modified time alone would make the running lens load again.
fun installBundledLenses(target: Path, log: (String) -> Unit = System.err::println) {
  for ((id, names) in BUNDLED_LENSES) {
    for (name in names) {
      val text = shippedLensFile(id, name)
      if (text == null) {
        log("bundled lens $id: $name is missing from the app")
        continue
      }
      val file = target.resolve(id).resolve(name)
      try {
        if (file.exists() && file.readText() == text) continue
        file.parent.createDirectories()
        file.writeText(text)
      } catch (e: IOException) {
        log("bundled lens $id: could not write $file: ${e.message}")
      }
    }
  }
}

/** The text of a bundled lens's file as the app ships it, or null when the app has no such file. */
fun shippedLensFile(id: String, name: String): String? =
  if (name in BUNDLED_LENSES[id].orEmpty()) BundledLenses::class.java.classLoader.getResourceAsStream("lenses/$id/$name")?.use { it.readBytes().decodeToString() } else null

private object BundledLenses
