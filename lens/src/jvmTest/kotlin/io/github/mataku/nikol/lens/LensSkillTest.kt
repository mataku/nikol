package io.github.mataku.nikol.lens

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class LensSkillTest {
  private val skill = File("plugins/nikol/skills/nikol-lens")
  private val stale = "the nikol-lens skill is out of date; run scripts/sync-lens-skill.sh"

  @Test
  fun theSkillCarriesTheGuide() {
    assertEquals(File("docs/lenses/README.md").readText(), skill.resolve("references/lenses.md").readText(), stale)
  }

  @Test
  fun theSkillCarriesTheExampleLenses() {
    val tracked = trackedExamples()
    val copies = skill.walkTopDown().filter { it.isFile && it.name != ".DS_Store" }
      .map { it.relativeTo(skill).path }.filter { it.startsWith("examples/") }.sorted().toList()
    assertEquals(tracked, copies, stale)
    for (path in tracked) {
      assertEquals(File(path).readText(), skill.resolve(path).readText(), "$path: $stale")
    }
  }

  // SKILL.md is written by hand rather than copied, so nothing else notices when an example is added, renamed or removed.
  @Test
  fun theSkillNamesEveryExampleItCarries() {
    val text = skill.resolve("SKILL.md").readText()
    val list = Regex("""`examples/lenses/` holds the example lenses the guide names \(([^)]*)\)""").find(text)?.groupValues?.get(1)
      ?: error("SKILL.md no longer lists the example lenses")
    val named = Regex("`([^`]+)`").findAll(list).map { it.groupValues[1] }.sorted().toList()
    val examples = trackedExamples().map { it.split('/')[2] }.distinct().sorted()
    assertEquals(examples, named, "SKILL.md's list of example lenses differs from examples/lenses/")
    val paths = Regex("examples/lenses/([a-z0-9-]+)").findAll(text).map { it.groupValues[1] }.toSet()
    assertEquals(emptySet(), paths - examples.toSet(), "SKILL.md points to examples that are not in examples/lenses/")
  }

  private fun trackedExamples(): List<String> {
    val git = ProcessBuilder("git", "ls-files", "examples/lenses").redirectErrorStream(true).start()
    val out = git.inputStream.bufferedReader().readText()
    assertEquals(0, git.waitFor(), out)
    return out.lines().filter { it.isNotEmpty() }.sorted()
  }
}
