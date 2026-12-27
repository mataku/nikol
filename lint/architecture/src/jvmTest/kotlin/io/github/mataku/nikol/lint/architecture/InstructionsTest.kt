package io.github.mataku.nikol.lint.architecture

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val INSTRUCTIONS = "AGENTS.md"
private const val PAGES = "docs/development"
private val SPAN = Regex("`([^`\n]+)`")
private val PATH = Regex("""[\w.-]+(/[\w.-]+)+/?""")
private val PAGE = Regex("""[\w-]+\.md""")
private val NAME = Regex("""[\w.]+(\(\))?""")
private val WORD = Regex("""[A-Za-z_]\w*""")
private val SEVERAL_WORDS = Regex("""[A-Z][A-Z0-9]*(_[A-Z0-9]+)+|([A-Z][a-z0-9]+){2,}|[a-z]+([A-Z][a-z0-9]+)+""")
private const val ACKNOWLEDGEMENTS = "app/src/jvmMain/resources/acknowledgements/native.json"
private val SECTION = Regex("""`([\w/-]+\.md)`, "([^"]+)"""")

// An agent follows what these files name without a person noticing that it leads nowhere, so a rename has to fail here.
class InstructionsTest {
  private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { it.resolve("settings.gradle.kts").isFile }

  // Git's list rather than the folder's, so that what a build writes does not make a path exist on one machine only.
  private val files = git("ls-files", "-z", "--cached", "--others", "--exclude-standard").filter { root.resolve(it).isFile }.toSet()
  private val pages = files.filter { it.startsWith("$PAGES/") && it.endsWith(".md") }
  private val documents = (pages + INSTRUCTIONS).associateWith { root.resolve(it).readText() }

  @Test
  fun `a path the instructions name exists`() {
    val folders = files.flatMap { file -> generateSequence(file.substringBeforeLast('/', "")) { it.substringBeforeLast('/', "") }.takeWhile { it.isNotEmpty() } }.toSet()
    val missing = documents.flatMap { (document, text) ->
      SPAN.findAll(text).map { it.groupValues[1].trimEnd('/') }
        .filter { PATH.matches(it) && "/build/" !in it && it !in GENERATED && it.substringBefore('/') !in OUTSIDE }
        .filterNot { path -> named(path).let { name -> files.any(name::matches) || folders.any(name::matches) } }
        .map { "$document names `$it`" }
    }
    assertEquals(emptyList(), missing, "Correct the path where it is named, or list it in GENERATED or OUTSIDE when it is not a file of the repository.")
  }

  @Test
  fun `a page the instructions name exists`() {
    val names = files.map { it.substringAfterLast('/') }.toSet()
    val missing = documents.flatMap { (document, text) ->
      SPAN.findAll(text).map { it.groupValues[1] }.filter { PAGE.matches(it) && it !in names && it !in GENERATED }.map { "$document names `$it`" }
    }
    assertEquals(emptyList(), missing, "Name the page as its file is named.")
  }

  @Test
  fun `a section the instructions name exists`() {
    val missing = documents.flatMap { (document, text) ->
      SECTION.findAll(text).map { it.groupValues[1] to it.groupValues[2].trimEnd(',', '.') }
        .filterNot { (page, section) ->
          val path = if ('/' in page || page == INSTRUCTIONS) page else "$PAGES/$page"
          (if (path in files) root.resolve(path).readText() else "").lines().any { it.startsWith("#") && it.trimStart('#').trim() == section }
        }
        .map { (page, section) -> "$document names \"$section\" in $page" }
    }
    assertEquals(emptyList(), missing, "Name the section as its heading does.")
  }

  // This file is left out of what the code holds, since it names the names it looks for.
  // A name made of several words, such as `LensServers`, `readFifo` or `MAX_LENSES`: one word alone may be anything.
  @Test
  fun `a class, a function or a constant the instructions name exists`() {
    val written = files.filter { it.endsWith(".gradle.kts") || "/src/" in it && it.endsWith(".kt") && !it.endsWith("/InstructionsTest.kt") }.flatMapTo(HashSet()) { file -> WORD.findAll(root.resolve(file).readText()).map { it.value } }
    // A name may also be a file's, a folder's or a source set's.
    val names = written + files.flatMap { file -> WORD.findAll(file).map { it.value } }
    val missing = documents.flatMap { (document, text) ->
      SPAN.findAll(text).map { it.groupValues[1] }.filter(NAME::matches)
        .filter { name -> WORD.findAll(name).map { it.value }.any { SEVERAL_WORDS.matches(it) && it !in names && it !in ELSEWHERE } }
        .map { "$document names `$it`" }
    }
    assertEquals(emptyList(), missing, "Name it as the code does now, or list it in ELSEWHERE when it is not Nikol's.")
  }

  @Test
  fun `the licenses are listed for the versions Nikol ships`() {
    val catalog = root.resolve("gradle/libs.versions.toml").readText()
    fun version(name: String) = checkNotNull(Regex("""(?m)^$name = "([^"]+)"""").find(catalog)) { "no $name in gradle/libs.versions.toml" }.groupValues[1]
    val licenses = documents.getValue("$PAGES/licenses.md")
    val behind = listOf("Compose Multiplatform ${version("composeMultiplatform")}", "quickjs-kt ${version("quickjsKt")}").filter { !Regex("As of .*" + Regex.escape(it) + """(?![\w.]*\d)""").containsMatchIn(licenses) }
    assertEquals(emptyList(), behind, "An upgrade can bring other native libraries: do what $PAGES/licenses.md says for it, then name the new version there.")

    val ghostty = checkNotNull(Regex("""(?m)^VERSION=(.+)$""").find(root.resolve("scripts/build-native.sh").readText())).groupValues[1]
    val listed = Regex(""""name": "libghostty-vt",\s*"version": "([^"]+)"""").find(root.resolve(ACKNOWLEDGEMENTS).readText())?.groupValues?.get(1)
    assertEquals(ghostty, listed, "scripts/build-native.sh pins another libghostty-vt than $ACKNOWLEDGEMENTS lists: update it and what it links in, as $PAGES/licenses.md says.")
  }

  @Test
  fun `AGENTS_md names every page for development`() {
    assertTrue(pages.isNotEmpty())
    val text = documents.getValue(INSTRUCTIONS)
    assertEquals(emptyList(), pages.filter { it !in text }, "An agent reads a page only when AGENTS.md says before which change: add that there.")
  }

  @Test
  fun `every excludes of detekt's config matches a file`() {
    val patterns = files.filter { it.startsWith("config/detekt") && it.endsWith(".yml") }
      .flatMap { Regex("""'(\*\*/[^']+)'""").findAll(root.resolve(it).readText()).map { match -> match.groupValues[1] } }.distinct()
    assertTrue(patterns.isNotEmpty())
    val unmatched = patterns.filter { pattern -> files.none { glob(pattern).matches("/$it") } }
    assertEquals(emptyList(), unmatched, "Point the pattern to where the code went, or remove it.")
  }

  // The pages also name a file from its package, such as `lens/runtime/ui/DiffView.kt`, so a path may start inside a module; `...` stands for the folders left out, and a class may be named without `.kt`.
  private fun named(path: String) = Regex("(.+/)?" + path.split("/.../").joinToString("/(.+/)?") { Regex.escape(it) } + "(\\.kt)?")

  private fun glob(pattern: String) = Regex(
    Regex("""\*\*/|\*\*|\*|[^*]+""").findAll(pattern).joinToString("") {
      when (it.value) {
        "**/" -> "(.*/)"
        "**" -> ".*"
        "*" -> "[^/]*"
        else -> Regex.escape(it.value)
      }
    },
  )

  private fun git(vararg arguments: String): List<String> {
    val process = ProcessBuilder("git", *arguments).directory(root).redirectError(ProcessBuilder.Redirect.INHERIT).start()
    val out = process.inputStream.bufferedReader().readText()
    assertEquals(0, process.waitFor(), "git ${arguments.joinToString(" ")}")
    return out.split('\u0000').filter { it.isNotEmpty() }
  }

  private companion object {
    // What scripts/build-native.sh writes, a folder of the published site, the report a worker writes, the user's own instructions, and a project's role and notes.
    val GENERATED = setOf("native/stamp", "lens/fonts", "result.md", "CLAUDE.md", "project.md", "state/now.md", "state/log.md")

    // Other toolkits' components and tools' own words.
    val ELSEWHERE = setOf(
      "CircularProgressIndicator", "HorizontalPager", "LazyRow", "ProgressRing",
      "coreDependencies", "ignoreDisabledTargets", "licenseeJvm", "RequiresAnalysisApi",
    )

    // Where a path of something else starts: the packaged app, the user's roles folder, and the repositories licenses.md reads.
    val OUTSIDE = setOf("Contents", "roles", "deps", "quickjs", "skiko")
  }
}
