package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.core.LensLimits
import kotlin.test.AfterTest
import kotlin.test.assertEquals

/**
 * The bad lenses again, in a lens server. A crashed server also comes back as a failure, so each test also checks that no server crashed;
 * one the app killed because a call ran past its deadline, as a slow machine can make a heavy case do, is not a crash.
 */
class LensServerBadLensTest : BadLensContractTest() {
  private val pool = TestServerPool()

  override fun newEngine(host: LensHost, limits: LensLimits): LensEngine = pool.engine(host, limits)

  @AfterTest
  fun noServerCrashed() {
    assertEquals(emptyList(), pool.crashes(), "lens servers that crashed, by exit value")
    pool.close()
  }
}
