package io.github.mataku.nikol.mod

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class ModSkillTest {
  private val skill = File("plugins/nikol/skills/nikol-mod")
  private val stale = "the nikol-mod skill is out of date; run scripts/sync-mod-skill.sh"

  @Test
  fun theSkillCarriesTheGuide() {
    assertEquals(File("docs/mods/README.md").readText(), skill.resolve("references/mods.md").readText(), stale)
  }

  @Test
  fun theSkillCarriesTheExampleMods() {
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
    val list = Regex("""`examples/mods/` holds the example mods the guide names \(([^)]*)\)""").find(text)?.groupValues?.get(1)
      ?: error("SKILL.md no longer lists the example mods")
    val named = Regex("`([^`]+)`").findAll(list).map { it.groupValues[1] }.sorted().toList()
    val examples = trackedExamples().map { it.split('/')[2] }.distinct().sorted()
    assertEquals(examples, named, "SKILL.md's list of example mods differs from examples/mods/")
    val paths = Regex("examples/mods/([a-z0-9-]+)").findAll(text).map { it.groupValues[1] }.toSet()
    assertEquals(emptySet(), paths - examples.toSet(), "SKILL.md points to examples that are not in examples/mods/")
  }

  private fun trackedExamples(): List<String> {
    val git = ProcessBuilder("git", "ls-files", "examples/mods").redirectErrorStream(true).start()
    val out = git.inputStream.bufferedReader().readText()
    assertEquals(0, git.waitFor(), out)
    return out.lines().filter { it.isNotEmpty() }.sorted()
  }
}
