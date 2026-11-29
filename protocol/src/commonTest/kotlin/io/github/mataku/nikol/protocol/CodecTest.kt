package io.github.mataku.nikol.protocol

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
    val response = Codec.decodeResponse(Codec.success(WaitResult.serializer(), WaitResult(WaitOutcome.RESULT, "done")))
    assertTrue(response.ok)
    assertEquals(WaitResult(WaitOutcome.RESULT, "done"), Codec.result(response, WaitResult.serializer()))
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
    assertEquals(listOf(0, 3, 4, 5, 6), WaitOutcome.entries.map { it.exitCode })
  }
}
