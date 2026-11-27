package io.github.mataku.nikol.session

import io.github.mataku.nikol.persist.AgentApp
import io.github.mataku.nikol.persist.AgentSession
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FileAgentSessionsTest {
  private val home: Path = Files.createTempDirectory("nikol-home")
  private val claudeId = "7a9412ae-d34d-4fa9-9053-1dcc88c96070"
  private val codexId = "01a21855-399d-7ae2-ba97-7d4f8abc1a93"
  private val otherCodexId = "01a21858-7020-7153-9a4f-a19bfd79f7bf"

  private class Processes(val start: Long, val directory: String?, val environment: Map<String, String>?) : ProcessLookup {
    override fun startMillis(pid: Int): Long? = start

    override fun directory(pid: Int): String? = directory

    override fun environment(pid: Int, names: Set<String>): Map<String, String>? = environment?.filterKeys { it in names }
  }

  private fun sessions(start: Long = 1_000_000, directory: String? = "/Users/me/dotfiles", environment: Map<String, String>? = emptyMap()) =
    FileAgentSessions(home, Processes(start, directory, environment))

  @AfterTest
  fun cleanUp() {
    home.toFile().deleteRecursively()
  }

  private fun claudeRecord(pid: Int, startedAt: Long, config: Path = home.resolve(".claude")) {
    config.resolve("sessions").createDirectories().resolve("$pid.json")
      .writeText("""{"pid":$pid,"sessionId":"$claudeId","cwd":"/Users/me/nikol","startedAt":$startedAt,"kind":"interactive"}""")
  }

  private fun codexThread(id: String, directory: String, touched: Long, day: String = "2026/11/26") {
    home.resolve(".codex/sessions/$day").createDirectories().resolve("rollout-2026-11-26T15-55-37-$id.jsonl")
      .writeText("""{"timestamp":"2026-11-26T14:49:37.035Z","type":"session_meta","payload":{"id":"$id","cwd":"$directory"}}""" + "\n{}\n")
    val reference = home.resolve(".codex/tui-thread-reference-capabilities").createDirectories().resolve(id)
    reference.writeText("")
    Files.setLastModifiedTime(reference, FileTime.fromMillis(touched))
  }

  @Test
  fun claudeSessionComesFromTheRecordOfThePid() {
    claudeRecord(53101, startedAt = 1_000_500)
    val tasks = home.resolve(".claude/tasks/$claudeId").toString()
    assertEquals(AgentSession("/Users/me/nikol", claudeId, tasks), sessions().find(AgentApp.CLAUDE_CODE, 53101))
  }

  @Test
  fun anOversizedClaudeRecordIsNotRead() {
    home.resolve(".claude/sessions").createDirectories().resolve("53101.json").writeText(" ".repeat(70_000) + "{}")
    assertNull(sessions().find(AgentApp.CLAUDE_CODE, 53101))
  }

  @Test
  fun claudeTasksAreInTheListOfTheSession() {
    claudeRecord(53101, startedAt = 1_000_500)
    assertEquals(home.resolve(".claude/tasks/$claudeId").toString(), sessions().find(AgentApp.CLAUDE_CODE, 53101)?.tasks)
  }

  @Test
  fun claudeWithAnotherConfigDirectoryKeepsItsFilesThere() {
    val config = home.resolve("work-claude")
    claudeRecord(53101, startedAt = 1_000_500, config = config)
    val session = sessions(environment = mapOf("CLAUDE_CONFIG_DIR" to config.toString(), "API_KEY" to "secret")).find(AgentApp.CLAUDE_CODE, 53101)
    assertEquals(AgentSession("/Users/me/nikol", claudeId, config.resolve("tasks/$claudeId").toString()), session)
    assertNull(sessions().find(AgentApp.CLAUDE_CODE, 53101))
  }

  @Test
  fun aNamedTaskListIsNotFollowed() {
    claudeRecord(53101, startedAt = 1_000_500)
    val session = sessions(environment = mapOf("CLAUDE_CODE_TASK_LIST_ID" to "shared-list")).find(AgentApp.CLAUDE_CODE, 53101)
    assertEquals(home.resolve(".claude/tasks/$claudeId").toString(), session?.tasks)
  }

  @Test
  fun claudeWhoseEnvironmentCannotBeReadUsesTheDefaults() {
    claudeRecord(53101, startedAt = 1_000_500)
    assertEquals(home.resolve(".claude/tasks/$claudeId").toString(), sessions(environment = null).find(AgentApp.CLAUDE_CODE, 53101)?.tasks)
  }

  @Test
  fun aClaudeRecordThatIsALinkIsNotFollowed() {
    claudeRecord(53101, startedAt = 1_000_500)
    val sessions = home.resolve(".claude/sessions")
    Files.move(sessions.resolve("53101.json"), home.resolve("elsewhere.json"))
    Files.createSymbolicLink(sessions.resolve("53101.json"), home.resolve("elsewhere.json"))
    assertNull(sessions().find(AgentApp.CLAUDE_CODE, 53101))
  }

  @Test
  fun claudeWithoutARecordHasNoSession() {
    assertNull(sessions().find(AgentApp.CLAUDE_CODE, 53101))
  }

  @Test
  fun claudeRecordLeftByAnEarlierProcessIsNotUsed() {
    claudeRecord(53101, startedAt = 999_000)
    assertNull(sessions().find(AgentApp.CLAUDE_CODE, 53101))
  }

  @Test
  fun codexSessionIsTheThreadOpenedSinceTheStartInTheSameDirectory() {
    codexThread(codexId, "/Users/me/dotfiles", touched = 1_000_100, day = "2026/10/01")
    codexThread(otherCodexId, "/Users/me/nikol", touched = 1_000_200)
    assertEquals(AgentSession("/Users/me/dotfiles", codexId), sessions().find(AgentApp.CODEX, 42))
  }

  @Test
  fun codexSessionIsUnknownWhenTwoThreadsCouldBeIt() {
    codexThread(codexId, "/Users/me/dotfiles", touched = 1_000_100)
    codexThread(otherCodexId, "/Users/me/dotfiles", touched = 1_000_200)
    assertEquals(AgentSession("/Users/me/dotfiles", null), sessions().find(AgentApp.CODEX, 42))
  }

  @Test
  fun codexWithoutItsFilesStillHasItsDirectory() {
    assertEquals(AgentSession("/Users/me/dotfiles", null), sessions().find(AgentApp.CODEX, 42))
  }

  @Test
  fun aProcessThatIsGoneHasNoSession() {
    assertNull(FileAgentSessions(home, Processes(1, null, null)).find(AgentApp.CODEX, 42))
  }
}
