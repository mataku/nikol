package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.core.LensLimits
import io.github.mataku.nikol.test.support.macOnly
import java.io.IOException
import java.util.concurrent.CompletableFuture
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

  private fun engine(servers: LensServers = this.servers, bundled: Boolean = false, ownServer: String? = null, onServerEnded: () -> Unit = {}): LensEngine =
    servers.create(host, LensLimits(), bundled, ownServer, onServerEnded).also { engines += it }

  private fun assertDraws(engine: LensEngine) {
    val loaded = engine.load(text)
    assertIs<LensResult.Reply>(loaded, (loaded as? LensResult.Failed)?.message)
    assertEquals("""{"tree":{"type":"text","text":"ok"}}""", assertIs<LensResult.Reply>(engine.dispatch("""{"state":{}}""")).json)
  }

  private fun endServer(index: Int) {
    val process = started[index]
    process.destroyForcibly()
    assertTrue(process.waitFor(5, TimeUnit.SECONDS))
  }

  @Test
  fun lensesRunInOneServer() {
    macOnly(NEEDS_LENS_SERVER)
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
    macOnly(NEEDS_LENS_SERVER)
    val ended = CountDownLatch(1)
    assertDraws(engine(onServerEnded = { ended.countDown() }))
    endServer(0)
    assertTrue(ended.await(5, TimeUnit.SECONDS))
    assertDraws(engine())
    assertEquals(2, started.size)
  }

  @Test
  fun afterThreeEndsInAMinuteNikolsOwnLensesRunInTheAppAndTheUsersStop() {
    macOnly(NEEDS_LENS_SERVER)
    repeat(3) { round ->
      val ended = CountDownLatch(1)
      assertDraws(engine(onServerEnded = { ended.countDown() }))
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
    macOnly(NEEDS_LENS_SERVER)
    repeat(4) { round ->
      val ended = CountDownLatch(1)
      assertDraws(engine(onServerEnded = { ended.countDown() }))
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
    macOnly(NEEDS_LENS_SERVER)
    // As many as give up a server that ended by itself; the third is counted, if it is, when the engine after the loop asks for a server.
    repeat(3) { round ->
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

  // Each run of an action has a name of its own, so a server kept by name after its engine went would be one more for every run.
  @Test
  fun aServerForOneRunIsForgottenWithItsEngineAndALenssOwnIsKept() {
    macOnly(NEEDS_LENS_SERVER)
    val run = engine(ownServer = ONE_RUN_SERVER + "new-branch\u00001")
    val lens = engine(ownServer = "containers")
    assertDraws(run)
    assertDraws(lens)
    assertEquals(2, servers.ownServers)

    run.close()
    lens.close()
    assertEquals(1, servers.ownServers)
    assertEquals(2, started.size)
    assertTrue(started.all { it.waitFor(5, TimeUnit.SECONDS) })
  }

  @Test
  fun closingDoesNotWaitForAServerThatIsStarting() {
    val starting = CountDownLatch(1)
    val silent = LensServers(start = { ProcessBuilder("sleep", "10").start().also { starting.countDown() } }, log = {})
    silent.startEarly()
    // The start runs under the lock and now waits for a hello that never comes.
    assertTrue(starting.await(5, TimeUnit.SECONDS))
    // Within half of the client's 5 s wait for a hello rather than 500 ms: a close that waits for the hello holds for all of it, and a loaded CI machine can take more than 500 ms to close.
    CompletableFuture.runAsync { silent.close() }.get(2_500, TimeUnit.MILLISECONDS)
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

  @Test
  fun aLensWithPermissionsRunsInAServerOfItsOwn() {
    macOnly(NEEDS_LENS_SERVER)
    val shared = listOf(engine(), engine())
    val markdown = engine(ownServer = "markdown")
    val containers = engine(ownServer = "containers")
    (shared + markdown + containers).forEach(::assertDraws)
    assertEquals(3, started.size)
  }

  // A side lens and its popup are two copies of one lens with the same permissions, which gain nothing from being kept apart.
  @Test
  fun copiesOfOneLensShareItsServer() {
    macOnly(NEEDS_LENS_SERVER)
    assertDraws(engine(ownServer = "markdown"))
    assertDraws(engine(ownServer = "markdown"))
    assertEquals(1, started.size)
  }

  // A popup lens with permissions starts a server each time it opens; closing it must not leave one running, nor count as a server that ended.
  @Test
  fun aLensesOwnServerEndsWithItsLastEngineWithoutCountingAsAnEnd() {
    macOnly(NEEDS_LENS_SERVER)
    repeat(4) { round ->
      val first = engine(ownServer = "containers")
      val second = engine(ownServer = "containers")
      assertDraws(first)
      first.close()
      assertTrue(started[round].isAlive)
      second.close()
      assertTrue(started[round].waitFor(5, TimeUnit.SECONDS))
    }
    assertIs<LensServerEngine>(engine(ownServer = "containers"))
  }

  @Test
  fun aLensThatEndsItsOwnServerStopsAloneWhileTheOthersRunOn() {
    macOnly(NEEDS_LENS_SERVER)
    val shared = engine()
    assertDraws(shared)
    repeat(3) { round ->
      val ended = CountDownLatch(1)
      assertDraws(engine(ownServer = "crashing", onServerEnded = { ended.countDown() }))
      endServer(round + 1)
      assertTrue(ended.await(5, TimeUnit.SECONDS))
    }
    val failed = assertIs<LensResult.Failed>(engine(ownServer = "crashing").load(text))
    assertTrue(failed.stopped && "3 times within a minute" in failed.message, failed.message)
    assertDraws(shared)
    assertDraws(engine())
    assertDraws(engine(ownServer = "other"))
    assertNull(servers.reason)
  }

  // A lens's own server starts each time a popup opens, and a start that fails once, such as a hello late on a busy machine, must not take the lens away for the rest of the launch.
  @Test
  fun aLensesOwnServerThatFailsToStartIsTriedAgainUntilItFailsThreeTimesInAMinute() {
    macOnly(NEEDS_LENS_SERVER)
    var tries = 0
    val flaky = LensServers(start = { if (tries++ % 2 == 0) throw IOException("busy") else TestLensServers.process().also(started::add) }, log = {}, nanos = { now })
    try {
      repeat(2) {
        assertIs<LensResult.Failed>(engine(flaky, ownServer = "containers").load(text))
        engine(flaky, ownServer = "containers").also(::assertDraws).close()
      }
      val failed = assertIs<LensResult.Failed>(engine(flaky, ownServer = "containers").load(text))
      assertTrue("busy" in failed.message, failed.message)
      assertIs<LensResult.Failed>(engine(flaky, ownServer = "containers").load(text))
      assertEquals(5, tries)
    } finally {
      flaky.close()
    }
  }

  // A shared server taken over can name any lens number; the lens of another server, which holds the permissions, must not hear it.
  @Test
  fun aServerReachesOnlyTheLensesInIt() {
    macOnly(NEEDS_LENS_SERVER)
    val fake = FakeServer()
    val calls = CopyOnWriteArrayList<String>()
    fun host(name: String) = object : LensHost by host {
      override fun exec(argsJson: String) {
        calls += name
      }
    }
    val servers = LensServers(start = { if (started.isEmpty()) fake.also(started::add) else TestLensServers.process().also(started::add) }, log = {})
    try {
      val taken = servers.create(host("taken"), LensLimits(), bundled = false, ownServer = null) {}.also { engines += it }
      val trusted = servers.create(host("trusted"), LensLimits(), bundled = false, ownServer = "markdown") {}.also { engines += it }
      assertDraws(trusted)
      val loading = Thread { taken.load(text) }.apply { start() }
      val opened = fake.awaitLens()
      // Every number the lens server could give: each client numbers its lenses from one.
      for (lens in 1..4) fake.post(lens, "exec", """{"id":"x","program":"sh","args":[]}""")
      fake.reply(opened)
      loading.join(5_000)
      assertEquals(listOf("taken"), calls)
    } finally {
      servers.close()
    }
  }
}
