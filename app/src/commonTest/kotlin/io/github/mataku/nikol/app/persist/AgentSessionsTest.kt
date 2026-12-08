package io.github.mataku.nikol.app.persist

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AgentSessionsTest {
  private val id = "7a9412ae-d34d-4fa9-9053-1dcc88c96070"
  private val other = "01a21855-399d-7ae2-ba97-7d4f8abc1a93"

  private fun claude(pid: Int = 53101, startedAt: Long = 2_000, kind: String = "interactive", session: String = id) =
    """{"pid":$pid,"sessionId":"$session","cwd":"/Users/me/nikol","startedAt":$startedAt,"kind":"$kind","version":"2.1.332","status":"idle"}"""

  @Test
  fun claudeRecordOfTheProcessGivesItsSessionAndDirectory() {
    assertEquals(AgentSession("/Users/me/nikol", id), claudeSession(claude(), pid = 53101, startedMillis = 1_500))
  }

  @Test
  fun claudeRecordWrittenBeforeTheProcessStartedIsFromAnEarlierProcess() {
    assertNull(claudeSession(claude(startedAt = 1_000), pid = 53101, startedMillis = 1_500))
  }

  @Test
  fun claudeRecordOfAnotherPidIsNotUsed() {
    assertNull(claudeSession(claude(pid = 1), pid = 53101, startedMillis = 1_500))
  }

  @Test
  fun claudeRecordThatIsNotInteractiveIsNotUsed() {
    assertNull(claudeSession(claude(kind = "print"), pid = 53101, startedMillis = 1_500))
  }

  @Test
  fun claudeRecordWithASessionThatIsNotAUuidKeepsOnlyTheDirectory() {
    assertEquals(AgentSession("/Users/me/nikol", null), claudeSession(claude(session = "abc"), pid = 53101, startedMillis = 1_500))
  }

  @Test
  fun claudeRecordThatCannotBeReadGivesNothing() {
    assertNull(claudeSession("{", pid = 53101, startedMillis = 1_500))
    assertNull(claudeSession("""{"pid":53101}""", pid = 53101, startedMillis = 1_500))
  }

  @Test
  fun codexRolloutGivesTheThreadDirectory() {
    val line = """{"timestamp":"2026-11-26T14:49:37.035Z","type":"session_meta","payload":{"id":"$other","cwd":"/Users/me/dotfiles"}}"""
    assertEquals("/Users/me/dotfiles", codexThreadDirectory(line))
  }

  @Test
  fun codexRolloutThatIsNotSessionMetaGivesNothing() {
    assertNull(codexThreadDirectory("""{"type":"response_item","payload":{"cwd":"/x"}}"""))
    assertNull(codexThreadDirectory("not json"))
  }

  @Test
  fun codexThreadIsTheOnlyOneOpenedSinceTheStartInTheSameDirectory() {
    val threads = listOf(
      CodexThread(id, touchedMillis = 900, directory = "/a"),
      CodexThread(other, touchedMillis = 1_200, directory = "/a"),
      CodexThread("01a21858-7020-7153-9a4f-a19bfd79f7bf", touchedMillis = 1_300, directory = "/b"),
    )
    assertEquals(other, codexThread(threads, startedMillis = 1_000, directory = "/a"))
  }

  @Test
  fun codexThreadIsUnknownWhenSeveralMatch() {
    val threads = listOf(CodexThread(id, 1_100, "/a"), CodexThread(other, 1_200, "/a"))
    assertNull(codexThread(threads, startedMillis = 1_000, directory = "/a"))
  }

  @Test
  fun codexThreadIsUnknownWhenNoneMatch() {
    assertNull(codexThread(listOf(CodexThread(id, 900, "/a")), startedMillis = 1_000, directory = "/a"))
    assertNull(codexThread(listOf(CodexThread(id, 1_100, null)), startedMillis = 1_000, directory = "/a"))
  }
}
