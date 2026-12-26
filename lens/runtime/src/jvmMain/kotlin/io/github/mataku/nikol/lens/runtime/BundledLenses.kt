package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.platform.file.nikolSupportFolder
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText

/** The lenses shipped in the app's resources under `lenses/`, by folder name, with their files. */
val BUNDLED_LENSES: Map<String, List<String>> = mapOf(
  "footer" to listOf("manifest.json", "main.js"),
  "header" to listOf("manifest.json", "main.js"),
  "projects" to listOf("manifest.json", "main.js"),
  "sidebar" to listOf("manifest.json", "main.js", "list.svg"),
)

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

/** What sits in the lenses folder under a bundled lens's name: a folder, which Nikol lists as a lens, or anything else, such as a file or a link that leads nowhere, which only keeps the name from being exported to. */
enum class LensCopy { FOLDER, NOT_A_FOLDER }

/** Which of the bundled lenses' names [lensesDir] already holds, and as what. */
fun bundledLensCopies(lensesDir: Path): Map<String, LensCopy> = buildMap {
  for (id in BUNDLED_LENSES.keys) {
    val path = lensesDir.resolve(id)
    if (Files.exists(path, LinkOption.NOFOLLOW_LINKS)) put(id, if (Files.isDirectory(path)) LensCopy.FOLDER else LensCopy.NOT_A_FOLDER)
  }
}

/**
 * Copies the bundled lens [id] into [lensesDir], where Nikol then runs the copy in place of its own; null when done, or why not.
 * Only for the user's click in the settings. The files come from the app's own resources rather than the folder [installBundledLenses] fills, which any program of the user's can change.
 * What is already at that name is kept, never replaced or written through, so that a lens the user wrote, or a link into a dotfiles folder, stays as it is.
 */
fun exportBundledLens(id: String, lensesDir: Path): String? {
  val names = BUNDLED_LENSES[id] ?: return "Nikol has no lens of its own named ${id.take(MAX_SHOWN_ID)}"
  val files = names.associateWith { shippedLensFile(id, it) ?: return "$it of the $id lens is missing from the app" }
  val target = lensesDir.resolve(id)
  if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) return "$target is already there"
  return try {
    Files.createDirectories(lensesDir)
    // Filled beside the lenses folder and moved in whole: a folder of that name without its manifest yet would hide Nikol's own lens while no lens of the user's runs,
    // and a folder filled inside the lenses folder under another name would run as a second lens of that slot.
    // When the lenses folder is a link into a dotfiles folder, that is the folder beside its target: the move must stay on one volume to be atomic.
    val staging = Files.createTempDirectory(lensesDir.toRealPath().parent ?: lensesDir, ".nikol-lens-")
    try {
      for ((name, text) in files) Files.writeString(staging.resolve(name), text)
      Files.move(staging, target, StandardCopyOption.ATOMIC_MOVE)
      null
    } finally {
      // By name rather than recursively, which would follow a link put in the folder and delete what it leads to.
      for (name in files.keys) Files.deleteIfExists(staging.resolve(name))
      Files.deleteIfExists(staging)
    }
  } catch (e: IOException) {
    "could not write $target: ${e.message.orEmpty().take(MAX_SHOWN_PROBLEM)}"
  }
}

private const val MAX_SHOWN_ID = 40

private const val MAX_SHOWN_PROBLEM = 200

/** The text of a bundled lens's file as the app ships it, or null when the app has no such file. */
fun shippedLensFile(id: String, name: String): String? =
  if (name in BUNDLED_LENSES[id].orEmpty()) BundledLenses::class.java.classLoader.getResourceAsStream("lenses/$id/$name")?.use { it.readBytes().decodeToString() } else null

private object BundledLenses
