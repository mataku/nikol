package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.core.LensLimits
import java.util.concurrent.CountDownLatch
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertTrue

class QuickJsEngineTest : EngineContractTest() {
  private val host = object : LensHost {
    override fun readTextFile(path: String): String? = null

    override fun listFolder(path: String): String? = null

    override fun watchFolder(path: String) {}

    override fun timerAfter(millis: Long, id: String) {}

    override fun run(name: String, argsJson: String) {}
  }

  override fun newEngine(host: LensHost, limits: LensLimits): LensEngine = QuickJsEngine(host, limits)

  override fun LensEngine.memoryBytes(): Long = (this as QuickJsEngine).memoryBytes()

  override fun LensEngine.awaitReleased(millis: Long): Boolean = (this as QuickJsEngine).awaitReleased(millis)

  // A start that runs out of time throws from the constructor, which leaves no engine to close: its thread must end on its own, the QuickJS it made late closed there.
  @Test
  fun aStartThatTimesOutLeavesNoThreadBehind() {
    val before = Thread.getAllStackTraces().keys.filter { it.name == "nikol-lens" }.toSet()
    // Held until the start has given up: with loadMillis = 0 alone, the worker can make QuickJS before the start looks, and the start then succeeds.
    val release = CountDownLatch(1)
    val failure = runCatching { QuickJsEngine(host, LensLimits(loadMillis = 0)) { release.await() } }.exceptionOrNull()
    release.countDown()
    assertIs<java.util.concurrent.TimeoutException>(failure)
    val started = Thread.getAllStackTraces().keys.filter { it.name == "nikol-lens" && it !in before }
    started.forEach { it.join(10_000) }
    assertTrue(started.none { it.isAlive }, "the engine's thread outlived a start that failed")
  }
}
