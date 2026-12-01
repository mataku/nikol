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

  private fun trackedExamples(): List<String> {
    val git = ProcessBuilder("git", "ls-files", "examples/mods").redirectErrorStream(true).start()
    val out = git.inputStream.bufferedReader().readText()
    assertEquals(0, git.waitFor(), out)
    return out.lines().filter { it.isNotEmpty() }.sorted()
  }
}
