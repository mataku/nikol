package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.core.LensSlot
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LensSkillTest {
  private val skill = File("plugins/nikol/skills/nikol-lens")
  private val stale = "the nikol-lens skill is out of date; run scripts/sync-lens-skill.sh"

  @Test
  fun theSkillCarriesEveryPageOfTheGuideButItsContents() {
    val pages = File("docs/lenses").listFiles { file -> file.name.endsWith(".md") && file.name != "README.md" }.orEmpty().map { it.name }.sorted()
    assertEquals(pages, skill.resolve("references").list().orEmpty().sorted(), stale)
    for (page in pages) {
      assertEquals(File("docs/lenses/$page").readText(), skill.resolve("references/$page").readText(), "$page: $stale")
    }
  }

  // SKILL.md is the agent's table of contents, so a page it does not name would never be read.
  @Test
  fun theSkillNamesEveryPageItCarries() {
    val text = skill.resolve("SKILL.md").readText()
    for (page in skill.resolve("references").list().orEmpty()) {
      assertTrue("references/$page" in text, "SKILL.md does not name references/$page")
    }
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
    // The files right in examples/lenses/, such as the API's types, are not lenses.
    val (files, folders) = trackedExamples().map { it.split('/') }.partition { it.size == 3 }
    val examples = folders.map { it[2] }.distinct().sorted()
    assertEquals(examples, named, "SKILL.md's list of example lenses differs from examples/lenses/")
    val paths = Regex("examples/lenses/([a-z0-9-]+)").findAll(text).map { it.groupValues[1] }.toSet()
    assertEquals(emptySet(), paths - examples.toSet() - files.map { it[2].substringBefore('.') }.toSet(), "SKILL.md points to examples that are not in examples/lenses/")
  }

  // SKILL.md tells the agent to pick a slot, so one it does not name would never be picked.
  @Test
  fun theSkillNamesEverySlot() {
    val text = skill.resolve("SKILL.md").readText()
    for (slot in LensSlot.entries) {
      assertTrue("`${slot.id}`" in text, "SKILL.md does not name the slot ${slot.id}")
    }
  }

  private fun trackedExamples(): List<String> {
    val git = ProcessBuilder("git", "ls-files", "examples/lenses").redirectErrorStream(true).start()
    val out = git.inputStream.bufferedReader().readText()
    assertEquals(0, git.waitFor(), out)
    return out.lines().filter { it.isNotEmpty() }.sorted()
  }
}
