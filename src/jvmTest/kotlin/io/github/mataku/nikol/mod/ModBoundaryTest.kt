package io.github.mataku.nikol.mod

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The mod machinery stays free of the app, so that it can become its own module once a second user needs it,
 * such as a helper process that runs mods outside nikol. Only `mod.app` may know the app's types.
 */
class ModBoundaryTest {
  private val allowed = listOf("import io.github.mataku.nikol.mod.", "import io.github.mataku.nikol.terminal.visibleText", "import io.github.mataku.nikol.files.readAtMost", "import io.github.mataku.nikol.files.FolderWatcher")

  @Test
  fun theMachineryImportsNothingFromTheApp() {
    val sources = listOf("src/commonMain", "src/jvmMain")
      .map { File(it, "kotlin/io/github/mataku/nikol/mod") }
      .flatMap { folder -> folder.listFiles { file -> file.extension == "kt" }.orEmpty().toList() }
    check(sources.isNotEmpty()) { "no sources found from ${File(".").absolutePath}" }

    val reaching = sources.flatMap { file ->
      file.readLines()
        .filter { it.startsWith("import io.github.mataku.nikol.") && (allowed.none(it::startsWith) || it.startsWith("import io.github.mataku.nikol.mod.app.")) }
        .map { "${file.name}: $it" }
    }
    assertEquals(emptyList(), reaching)
  }
}
