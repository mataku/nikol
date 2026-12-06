package io.github.mataku.nikol.lens

import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LensServersTest {
  private val host = object : LensHost {
    override fun readTextFile(path: String): String? = null

    override fun listFolder(path: String): String? = null

    override fun watchFolder(path: String) {}

    override fun timerAfter(millis: Long, id: String) {}

    override fun run(name: String, argsJson: String) {}
  }
  private val started = CopyOnWriteArrayList<Process>()
  private var now = 0L
  private val servers = LensServers(start = { TestLensServers.process().also(started::add) }, log = {}, nanos = { now })
  private val engines = mutableListOf<LensEngine>()

  private val text = """nikol.register({ render() { return nikol.ui.text("ok"); } });"""

  @AfterTest
  fun cleanUp() {
    engines.forEach { it.close() }
    servers.close()
  }

  private fun engine(servers: LensServers = this.servers, bundled: Boolean = false, onServerEnded: () -> Unit = {}): LensEngine =
    servers.create(host, LensLimits(), bundled, onServerEnded).also { engines += it }

  private fun assertDraws(engine: LensEngine) {
    assertIs<LensResult.Reply>(engine.load(text), (engine.load(text) as? LensResult.Failed)?.message)
    assertEquals("""{"tree":{"type":"text","text":"ok"}}""", assertIs<LensResult.Reply>(engine.dispatch("""{"state":{}}""")).json)
  }

  private fun endServer(index: Int) {
    val process = started[index]
    process.destroyForcibly()
    assertTrue(process.waitFor(5, TimeUnit.SECONDS))
  }

  @Test
  fun lensesRunInOneServer() {
    val a = engine()
    val b = engine()
    assertIs<LensServerEngine>(a)
    assertIs<LensServerEngine>(b)
    assertDraws(a)
    assertDraws(b)
    assertEquals(1, started.size)
    assertNull(servers.reason)
  }

  @Test
  fun aLensHearsThatItsServerEndedAndTheNextLensGetsANewServer() {
    val ended = CountDownLatch(1)
    assertDraws(engine { ended.countDown() })
    endServer(0)
    assertTrue(ended.await(5, TimeUnit.SECONDS))
    assertDraws(engine())
    assertEquals(2, started.size)
  }

  @Test
  fun afterThreeEndsInAMinuteNikolsOwnLensesRunInTheAppAndTheUsersStop() {
    repeat(3) { round ->
      val ended = CountDownLatch(1)
      assertDraws(engine { ended.countDown() })
      endServer(round)
      assertTrue(ended.await(5, TimeUnit.SECONDS))
      now += TimeUnit.SECONDS.toNanos(10)
    }
    assertIs<QuickJsEngine>(engine(bundled = true))
    val failed = assertIs<LensResult.Failed>(engine().load(text))
    assertTrue(failed.stopped && "3 times within a minute" in failed.message, failed.message)
    assertEquals(3, started.size)
  }

  @Test
  fun endsFurtherApartThanAMinuteStartTheServerAgain() {
    repeat(4) { round ->
      val ended = CountDownLatch(1)
      assertDraws(engine { ended.countDown() })
      endServer(round)
      assertTrue(ended.await(5, TimeUnit.SECONDS))
      now += TimeUnit.SECONDS.toNanos(40)
    }
    assertIs<LensServerEngine>(engine())
    assertNull(servers.reason)
  }

  // A server killed because one lens's call did not come back stopped that lens; it does not say the server is broken, so it is not counted.
  @Test
  fun serversEndedForALensDoNotCountTowardGivingUp() {
    repeat(4) { round ->
      val slow = engine()
      assertIs<LensServerEngine>(slow)
      assertIs<LensResult.Reply>(slow.load(text))
      ProcessBuilder("kill", "-STOP", started[round].pid().toString()).start().waitFor()
      val failed = assertIs<LensResult.Failed>(slow.dispatch("""{"state":{}}""", 200))
      assertTrue(failed.stopped && !failed.serverEnded, failed.toString())
    }
    assertIs<LensServerEngine>(engine())
    assertNull(servers.reason)
  }

  @Test
  fun closingDoesNotWaitForAServerThatIsStarting() {
    val starting = CountDownLatch(1)
    val silent = LensServers(start = { ProcessBuilder("sleep", "10").start().also { starting.countDown() } }, log = {})
    silent.startEarly()
    // The start runs under the lock and now waits for a hello that never comes.
    assertTrue(starting.await(5, TimeUnit.SECONDS))
    val started = System.nanoTime()
    silent.close()
    assertTrue(System.nanoTime() - started < TimeUnit.MILLISECONDS.toNanos(500))
  }

  @Test
  fun aServerThatDoesNotStartLeavesNikolsOwnLensesInTheApp() {
    val broken = LensServers(start = { throw IOException("no such file") }, log = {})
    try {
      val bundled = engine(broken, bundled = true)
      assertIs<QuickJsEngine>(bundled)
      assertDraws(bundled)
      val failed = assertIs<LensResult.Failed>(engine(broken).load(text))
      assertTrue(failed.stopped && "no such file" in failed.message, failed.message)
      assertTrue("no such file" in broken.reason.orEmpty())
    } finally {
      broken.close()
    }
  }
}
