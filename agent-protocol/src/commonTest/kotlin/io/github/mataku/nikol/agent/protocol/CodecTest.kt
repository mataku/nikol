package io.github.mataku.nikol.agent.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CodecTest {
  @Test
  fun aRequestTravelsAsOneLineAndKeepsItsParams() {
    val line = Codec.request(Methods.START, StartParams.serializer(), StartParams("codex", "/src", "line one\nline two"))
    assertFalse('\n' in line)
    val request = Codec.decodeRequest(line)
    assertEquals(PROTOCOL_VERSION, request.version)
    assertEquals(Methods.START, request.method)
    assertEquals(StartParams("codex", "/src", "line one\nline two"), Codec.params(request, StartParams.serializer()))
  }

  @Test
  fun aSuccessCarriesItsResult() {
    val response = Codec.decodeResponse(Codec.success(WaitResult.serializer(), WaitResult(WaitOutcome.RESULT, "done", run = 4)))
    assertTrue(response.ok)
    assertEquals(WaitResult(WaitOutcome.RESULT, "done", run = 4), Codec.result(response, WaitResult.serializer()))
  }

  @Test
  fun aFailureCarriesItsCodeAndMessage() {
    val response = Codec.decodeResponse(Codec.failure(ErrorCodes.UNKNOWN_RUN, "no run 3"))
    assertFalse(response.ok)
    assertEquals(ErrorBody(ErrorCodes.UNKNOWN_RUN, "no run 3"), response.error)
  }

  @Test
  fun unknownFieldsFromANewerSideAreIgnored() {
    val request = Codec.decodeRequest("""{"version":1,"method":"agent.list","params":{},"extra":true}""")
    assertEquals(Methods.LIST, request.method)
  }

  @Test
  fun waitOutcomesHaveTheExitCodesTheGuideDocuments() {
    assertEquals(listOf(0, 3, 4, 5, 6, 7), WaitOutcome.entries.map { it.exitCode })
  }

  @Test
  fun aWaitCarriesTheRunsInTheOrderGiven() {
    val line = Codec.request(Methods.WAIT, WaitParams.serializer(), WaitParams(listOf(9, 7, 8), 30))
    assertEquals(WaitParams(listOf(9, 7, 8), 30), Codec.params(Codec.decodeRequest(line), WaitParams.serializer()))
  }

  @Test
  fun askOutcomesHaveTheExitCodesTheWorkerSentenceDocuments() {
    assertEquals(listOf(0, 3, 6), AskOutcome.entries.map { it.exitCode })
  }
}
