package io.github.mataku.nikol.lens

import kotlin.test.AfterTest
import kotlin.test.assertFalse

/** The bad lenses again, in a lens server. A crashed server also comes back as a failure, so each test also checks that the server is still running. */
class LensServerBadLensTest : BadLensContractTest() {
  private val client = TestLensServers.start()

  override fun newEngine(host: LensHost, limits: LensLimits): LensEngine = LensServerEngine(client, host, limits)

  @AfterTest
  fun theServerStillRuns() {
    assertFalse(client.isEnded, "the lens server ended")
    client.close()
  }
}
