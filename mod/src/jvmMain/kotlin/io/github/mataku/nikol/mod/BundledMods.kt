package io.github.mataku.nikol.mod

import java.io.IOException
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText

/** The mods shipped in the app's resources under `mods/`, by folder name, with their files. */
val BUNDLED_MODS: Map<String, List<String>> = mapOf("footer" to listOf("manifest.json", "main.js"), "sidebar" to listOf("manifest.json", "main.js"))

fun defaultBundledModsPath(): Path = Path(System.getProperty("user.home"), "Library", "Application Support", "nikol", "bundled-mods")

// Written out rather than read from the jar, so that ModRuntime loads them as it loads any mod folder.
// A file is written only when its text differs: a new modified time alone would make the running mod load again.
fun installBundledMods(target: Path, log: (String) -> Unit = System.err::println) {
  for ((id, names) in BUNDLED_MODS) {
    for (name in names) {
      val text = BundledMods::class.java.classLoader.getResourceAsStream("mods/$id/$name")?.use { it.readBytes().decodeToString() }
      if (text == null) {
        log("bundled mod $id: $name is missing from the app")
        continue
      }
      val file = target.resolve(id).resolve(name)
      try {
        if (file.exists() && file.readText() == text) continue
        file.parent.createDirectories()
        file.writeText(text)
      } catch (e: IOException) {
        log("bundled mod $id: could not write $file: ${e.message}")
      }
    }
  }
}

private object BundledMods
