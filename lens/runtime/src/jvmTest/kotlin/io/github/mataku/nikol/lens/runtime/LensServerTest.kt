package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.core.LensLimits
import io.github.mataku.nikol.lens.protocol.Frame
import io.github.mataku.nikol.lens.protocol.FrameKind
import io.github.mataku.nikol.lens.protocol.Hello
import io.github.mataku.nikol.lens.protocol.HostCall
import io.github.mataku.nikol.lens.protocol.LENS_SERVER_PROTOCOL_VERSION
import io.github.mataku.nikol.lens.protocol.MAX_LENSES
import io.github.mataku.nikol.lens.protocol.SERVER_LENS
import io.github.mataku.nikol.lens.protocol.encodeFrame
import io.github.mataku.nikol.lens.protocol.encodeMessage
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** What only a lens in a lens server goes through: the server ending, stopping, lying, and many lenses in one server. */
class LensServerTest {
  private val released = CountDownLatch(1)
  private val started = CountDownLatch(1)
  private val host = object : LensHost {
    override fun readTextFile(path: String): String? {
      // A read on a network mount that stopped answering.
      if (path == "/stuck") released.await()
      return "text"
    }

    override fun listFolder(path: String): String? = null

    override fun watchFolder(path: String) {
      if (path == "/stuck") released.await()
      if (path == "/started") started.countDown()
    }

    override fun timerAfter(millis: Long, id: String) {}

    override fun run(name: String, argsJson: String) {
      ran.incrementAndGet()
    }
  }
  private val ran = AtomicInteger()
  private val clients = mutableListOf<LensServerClient>()
  private val engines = mutableListOf<LensEngine>()
  private val stopped = mutableListOf<Long>()

  private val text = """nikol.register({ render(s) { return nikol.ui.text(String(s.n)); } });"""

  @AfterTest
  fun cleanUp() {
    released.countDown()
    stopped.forEach { signal("CONT", it) }
    engines.forEach { it.close() }
    clients.forEach { it.close() }
  }

  private fun client(): LensServerClient = TestLensServers.start().also { clients += it }

  private fun engine(client: LensServerClient, limits: LensLimits = LensLimits(loadMillis = 2_000, callMillis = 500)): LensServerEngine =
    LensServerEngine(client, host, limits).also { engines += it }

  private fun loaded(client: LensServerClient, source: String = text, limits: LensLimits = LensLimits(loadMillis = 2_000, callMillis = 500)): LensServerEngine =
    engine(client, limits).also { assertIs<LensResult.Reply>(it.load(source)) }

  private fun LensResult.reply(): String = assertIs<LensResult.Reply>(this, (this as? LensResult.Failed)?.message).json

  private fun signal(name: String, pid: Long) {
    ProcessBuilder("kill", "-$name", pid.toString()).start().waitFor()
    if (name == "STOP") stopped += pid
  }

  private fun millisOf(body: () -> Unit): Long {
    val start = System.nanoTime()
    body()
    return (System.nanoTime() - start) / 1_000_000
  }

  private fun rssKb(pid: Long): Long = ProcessBuilder("ps", "-o", "rss=", "-p", pid.toString()).start().inputStream.bufferedReader().readText().trim().toLong()

  // ps -M lists the threads on macOS alone.
  private fun threads(pid: Long): Int = File("/proc/$pid/task").list()?.size ?: ProcessBuilder("ps", "-M", "-p", pid.toString()).start().inputStream.bufferedReader().readLines().size - 1

  @Test
  fun aServerThatEndsFailsEveryLensAsEnded() {
    val client = client()
    val ended = CountDownLatch(1)
    client.onEnded { ended.countDown() }
    val a = loaded(client)
    val b = loaded(client)
    signal("KILL", client.pid)
    assertTrue(ended.await(5, TimeUnit.SECONDS))
    for (engine in listOf(a, b)) {
      val failed = assertIs<LensResult.Failed>(engine.dispatch("""{"state":{"n":1}}"""))
      assertTrue(failed.serverEnded && failed.stopped, failed.toString())
    }
    val late = engine(client)
    assertTrue(assertIs<LensResult.Failed>(late.load(text)).serverEnded)
  }

  @Test
  fun aServerThatStopsAnsweringIsKilledAtTheDeadline() {
    val client = client()
    val frozen = loaded(client, limits = LensLimits(loadMillis = 2_000, callMillis = 300))
    val other = loaded(client)
    signal("STOP", client.pid)
    var result: LensResult? = null
    val took = millisOf { result = frozen.dispatch("""{"state":{"n":1}}""") }
    val failed = assertIs<LensResult.Failed>(result)
    assertTrue(failed.stopped && !failed.serverEnded, failed.toString())
    assertTrue(took in 1_200..3_000, "$took ms")
    assertTrue(client.isEnded)
    assertTrue(assertIs<LensResult.Failed>(other.dispatch("""{"state":{"n":1}}""")).serverEnded)
  }

  @Test
  fun aHostFunctionThatNeverReturnsStopsOnlyItsLens() {
    val client = client()
    val stuck = loaded(client, """nikol.register({ render() { return nikol.ui.text(nikol.readTextFile("/stuck")); } });""", LensLimits(loadMillis = 2_000, callMillis = 300))
    val failed = assertIs<LensResult.Failed>(stuck.dispatch("""{"state":{}}"""))
    assertTrue(failed.stopped && !failed.serverEnded, failed.toString())
    assertFalse(client.isEnded, "the server was killed for the app's own host function")
    assertEquals("""{"tree":{"type":"text","text":"7"}}""", loaded(client).dispatch("""{"state":{"n":7}}""").reply())
  }

  @Test
  fun aPostedHostFunctionThatNeverReturnsStopsOnlyItsLensAndWhatItPostedAfterDoesNotRun() {
    val client = client()
    val stuck = loaded(client, """nikol.register({ render() { nikol.watchFolder("/stuck"); nikol.run("a"); nikol.run("b"); return null; } });""", LensLimits(loadMillis = 2_000, callMillis = 300))
    val failed = assertIs<LensResult.Failed>(stuck.dispatch("""{"state":{}}"""))
    assertTrue(failed.stopped && !failed.serverEnded, failed.toString())
    assertFalse(client.isEnded, "the server was killed for the app's own host function")
    released.countDown()
    // The lens's thread ends once its host function returns; what it would have run after is decided by then.
    assertTrue(stuck.awaitReleased(5_000))
    assertEquals(0, ran.get(), "a stopped lens's posts ran")
  }

  @Test
  fun aLensThatKeepsCallingAfterItWasClosedLeavesItsWorkerToTheNext() {
    val client = client()
    val stubborn = loaded(
      client,
      """nikol.register({ render() { try { nikol.readTextFile("/stuck"); } catch (e) {} for (;;) { try { nikol.readTextFile("/x"); } catch (e) {} } } });""",
      LensLimits(loadMillis = 2_000, callMillis = 300),
    )
    assertIs<LensResult.Failed>(stubborn.dispatch("""{"state":{}}"""))
    released.countDown()
    assertFalse(client.isEnded)
    // The next lens gets the worker the stubborn one had, which must be free again.
    assertEquals("""{"tree":{"type":"text","text":"3"}}""", loaded(client).dispatch("""{"state":{"n":3}}""").reply())
  }

  @Test
  fun postsBeyondTheLimitOfACallAreLeftOut() {
    val client = client()
    // Just past the limit (MAX_POSTS_PER_CALL, 1,000), since each call costs a few tens of microseconds in the debug server the tests run.
    val flooding = loaded(client, """nikol.register({ render() { for (let i = 0; i < 1100; i++) nikol.run("x"); return null; } });""", LensLimits(loadMillis = 2_000, callMillis = 5_000))
    val failed = assertIs<LensResult.Failed>(flooding.dispatch("""{"state":{}}"""))
    assertTrue(!failed.stopped && "more than" in failed.message, failed.toString())
    assertEquals(1_000, ran.get())
    assertFalse(client.isEnded)
  }

  @Test
  fun aServerThatPilesUpFramesForALensIsEnded() {
    val hello = File.createTempFile("hello", ".bin").apply {
      deleteOnExit()
      writeBytes(encodeFrame(FrameKind.HELLO, SERVER_LENS, encodeMessage(Hello(LENS_SERVER_PROTOCOL_VERSION))))
    }
    val post = encodeFrame(FrameKind.POST, 1, encodeMessage(HostCall("run", listOf("x".repeat(64 * 1024)))))
    val posts = File.createTempFile("posts", ".bin").apply {
      deleteOnExit()
      // 24 posts of 64 KB, past the 1 MB limit below.
      outputStream().use { out -> repeat(24) { out.write(post) } }
    }
    // The posts come once the lens is registered, and nothing takes them, as when a lens posts faster than the app handles it.
    // The first byte the app sends, the lens's OPEN, says it is registered; a fixed sleep let posts on a loaded machine come first and go to no lens.
    val process = ProcessBuilder("sh", "-c", "cat '${hello.path}'; head -c 1 > /dev/null; cat '${posts.path}'; sleep 10").start()
    val client = LensServerClient(process, maxQueuedBytes = 1024L * 1024).also { clients += it }
    val ended = CountDownLatch(1)
    client.onEnded { ended.countDown() }
    engine(client)
    assertTrue(ended.await(5, TimeUnit.SECONDS), "the server was not ended")
  }

  @Test
  fun aLargeLoadToAFrozenServerEndsAtItsDeadlineAndHoldsNoOtherLens() {
    val client = client()
    val other = loaded(client, limits = LensLimits(loadMillis = 2_000, callMillis = 300))
    signal("STOP", client.pid)
    val big = engine(client, LensLimits(loadMillis = 500, callMillis = 300))
    val pool = Executors.newFixedThreadPool(2)
    // 1 MB, many times what the stopped server's pipe takes, so that the write blocks.
    val loading = pool.submit<Long> { millisOf { big.load("/*" + "x".repeat(1024 * 1024) + "*/") } }
    val drawing = pool.submit<Long> { millisOf { other.dispatch("""{"state":{"n":1}}""") } }
    assertTrue(loading.get(10, TimeUnit.SECONDS) < 3_000)
    assertTrue(drawing.get(10, TimeUnit.SECONDS) < 3_000)
    pool.shutdown()
  }

  @Test
  fun aServerOfAnotherVersionIsRefused() {
    val said = File.createTempFile("hello", ".bin").apply {
      deleteOnExit()
      writeBytes(encodeFrame(FrameKind.HELLO, SERVER_LENS, encodeMessage(Hello(LENS_SERVER_PROTOCOL_VERSION + 1))))
    }
    val process = ProcessBuilder("sh", "-c", "cat '${said.path}'; sleep 10").start()
    val refused = assertFailsWith<LensServerUnavailable> { LensServerClient(process) }
    assertTrue("version" in refused.message.orEmpty(), refused.message)
    assertTrue(process.waitFor(5, TimeUnit.SECONDS))
  }

  @Test
  fun aServerThatSaysNothingIsRefused() {
    val process = ProcessBuilder("sleep", "10").start()
    assertFailsWith<LensServerUnavailable> { LensServerClient(process, helloMillis = 300) }
    assertTrue(process.waitFor(5, TimeUnit.SECONDS))
  }

  @Test
  fun aServerThatSendsWhatNoServerSendsIsEnded() {
    val bytes = encodeFrame(FrameKind.HELLO, SERVER_LENS, encodeMessage(Hello(LENS_SERVER_PROTOCOL_VERSION))) +
      encodeFrame(FrameKind.OK, 1, ByteArray(0)).also { it[4] = 99 }
    val said = File.createTempFile("frames", ".bin").apply {
      deleteOnExit()
      writeBytes(bytes)
    }
    val client = LensServerClient(ProcessBuilder("sh", "-c", "cat '${said.path}'; sleep 10").start()).also { clients += it }
    val ended = CountDownLatch(1)
    client.onEnded { ended.countDown() }
    assertTrue(ended.await(5, TimeUnit.SECONDS))
  }

  @Test
  fun theServerEndsWhenTheAppClosesItsInput() {
    val process = TestLensServers.process()
    val client = LensServerClient(process).also { clients += it }
    loaded(client)
    process.outputStream.close()
    assertTrue(process.waitFor(5, TimeUnit.SECONDS))
  }

  @Test
  fun theServerEndsWhenTheAppClosesItsInputWhileALensRuns() {
    val process = TestLensServers.process()
    val client = LensServerClient(process).also { clients += it }
    val busy = loaded(client, """nikol.register({ render() { nikol.watchFolder("/started"); for (;;) {} } });""", LensLimits(loadMillis = 2_000, callMillis = 60_000))
    Executors.newSingleThreadExecutor().apply {
      execute { busy.dispatch("""{"state":{}}""") }
      shutdown()
    }
    assertTrue(started.await(5, TimeUnit.SECONDS))
    val took = millisOf {
      process.outputStream.close()
      assertTrue(process.waitFor(5, TimeUnit.SECONDS))
    }
    println("server ended $took ms after its input closed, while a lens ran")
  }

  @Test
  fun theServerEndsWhenTheAppDies() {
    // The shell starts the server as its own child and ends at once. The server's input stays open, held by this test, so only the parent's end can end it;
    // the input is passed on by hand, since a shell gives a program it starts in the background /dev/null as its input.
    val shell = ProcessBuilder("sh", "-c", "'${TestLensServers.path}' --parent \$\$ <&0 > /dev/null & echo \$!").start()
    val pid = shell.inputStream.bufferedReader().readLine().trim().toLong()
    assertTrue(shell.waitFor(5, TimeUnit.SECONDS))
    // Already gone, it ended for its parent too: nothing else could have ended it.
    val server = ProcessHandle.of(pid).orElse(null) ?: return
    server.onExit().get(5, TimeUnit.SECONDS)
    assertFalse(server.isAlive)
    shell.outputStream.close()
  }


  @Test
  fun noMoreLensesThanTheLimit() {
    val client = client()
    repeat(MAX_LENSES) { loaded(client) }
    val failed = assertIs<LensResult.Failed>(engine(client).load(text))
    assertTrue(failed.stopped && "at most" in failed.message, failed.toString())
    assertFalse(client.isEnded)
  }

  @Test
  fun lensesMadeAndDroppedManyTimesReuseTheirThreads() {
    val client = client()
    fun cycle(count: Int) = repeat(count) { n ->
      val lens = LensServerEngine(client, host, LensLimits(loadMillis = 2_000, callMillis = 500))
      assertIs<LensResult.Reply>(lens.load(text))
      lens.dispatch("""{"state":{"n":$n}}""").reply()
      lens.close()
    }
    cycle(50)
    val threadsBefore = threads(client.pid)
    assertTrue(threadsBefore > 1, "the main thread and at least the lens's")
    val rssBefore = rssKb(client.pid)
    cycle(200)
    val threadsAfter = threads(client.pid)
    val rssAfter = rssKb(client.pid)
    assertTrue(threadsAfter <= threadsBefore + 1, "$threadsBefore threads, then $threadsAfter")
    // A thread made and ended for each lens kept about 100 KB each, 20 MB over these 200 lenses.
    assertTrue(rssAfter - rssBefore < 10 * 1024, "$rssBefore KB, then $rssAfter KB")
    assertFalse(client.isEnded)
  }

  @Test
  fun lensesDrawAtTheSameTime() {
    val client = client()
    val sidebar = File("examples/lenses/sidebar/main.js").readText()
    val lenses = List(4) { loaded(client, sidebar, LensLimits(loadMillis = 5_000, callMillis = 2_000)) }
    val failures = AtomicInteger()
    val pool = Executors.newFixedThreadPool(lenses.size)
    val go = CountDownLatch(1)
    // A count rather than two seconds of drawing without a pause, which kept every core of the machine busy and could fail the calls' own deadlines.
    lenses.forEachIndexed { index, lens ->
      pool.execute {
        check(go.await(5, TimeUnit.SECONDS))
        repeat(50) { n -> if (lens.dispatch(sidebarState(index + n)) !is LensResult.Reply) failures.incrementAndGet() }
      }
    }
    go.countDown()
    pool.shutdown()
    assertTrue(pool.awaitTermination(20, TimeUnit.SECONDS))
    assertEquals(0, failures.get())
    assertFalse(client.isEnded)
  }

  private fun sidebarState(step: Int): String {
    val workspaces = (1..3).map { w ->
      LensWorkspace(
        id = w,
        name = "workspace $w",
        active = w == 1,
        tabs = (1..6).map { t ->
          LensTab(
            id = w * 10 + t,
            name = "tab $t ${step % 10}",
            directory = "/Users/me/project-$w",
            active = t == 1,
            agents = if (t <= 3) listOf(LensAgent("claude", "Claude Code", if ((step + t) % 3 == 0) "idle" else "working", unread = false, message = "step $step")) else emptyList(),
            session = null,
          )
        },
      )
    }
    return """{"state":${lensStateJson(LensState(workspaces, focused = true))}}"""
  }

  @Test
  fun framesWithoutABodyFillTheInboxToo() {
    val inbox = Inbox(maxBytes = 1024)
    val empty = Frame(FrameKind.POST, 1, ByteArray(0))
    val room = generateSequence { inbox.put(empty) }.take(100).takeWhile { it }.count()
    assertTrue(room in 1..99, "$room")
    inbox.clear()
    repeat(1000) {
      assertTrue(inbox.put(empty))
      inbox.take()
    }
  }
}
