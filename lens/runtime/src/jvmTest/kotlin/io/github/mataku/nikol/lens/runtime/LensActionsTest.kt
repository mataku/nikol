package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.test.support.macOnly
import kotlin.io.path.deleteRecursively
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.util.concurrent.atomic.AtomicInteger
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LensActionsTest {
  private val root: Path = Files.createTempDirectory("nikol-actions").toRealPath()
  private val home: Path = root.resolve("home").createDirectories()
  private val folder: Path = root.resolve("actions")
  private val commands = mutableListOf<String>()
  private val notices = mutableListOf<String>()
  private val logged = mutableListOf<String>()
  private val ended = mutableListOf<String>()
  private val changes = Changes()
  private val listings = AtomicInteger()
  private val stateFlow = MutableStateFlow(LensState(emptyList(), focused = true))
  private var made: LensActions? = null

  private fun actions(secondMillis: Long = 1_000, engines: LensEngines = InAppEngines): LensActions = LensActions(
    folder,
    home,
    { SharedLensState(stateFlow.value) },
    { name, args, action -> record(commands, "$action: $name $args") },
    { name, text -> record(notices, "$name: $text") },
    log = { record(logged, it) },
    execEnvironment = { System.getenv() + gitAlone },
    engines = engines,
    secondMillis = secondMillis,
  ).also {
    it.afterListing = {
      listings.incrementAndGet()
      changes.changed()
    }
    it.afterRun = { id -> record(ended, id) }
    made = it
    it.start()
  }

  private fun record(list: MutableList<String>, line: String) {
    synchronized(list) { list += line }
    changes.changed()
  }

  private fun <T> read(list: MutableList<T>): List<T> = synchronized(list) { list.toList() }

  @AfterTest
  fun cleanUp() {
    made?.close()
    root.deleteRecursively()
  }

  private fun write(path: String, text: String) {
    val file = folder.resolve(path)
    file.parent.createDirectories()
    file.writeText(text)
  }

  private fun LensActions.awaitQuestion(predicate: (ActionQuestion?) -> Boolean): ActionQuestion? = try {
    runBlocking { withTimeout(10_000) { question.first(predicate) } }
  } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
    throw AssertionError("the question stayed ${question.value}; notices ${read(notices)}; logged ${read(logged)}", e)
  }

  private fun LensActions.awaitListed(predicate: (List<ListedAction>) -> Boolean): List<ListedAction> = try {
    runBlocking { withTimeout(10_000) { listed.first(predicate) } }
  } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
    throw AssertionError("listed ${listed.value}; logged ${read(logged)}", e)
  }

  private fun awaitEnded(id: String, times: Int = 1) = changes.await { read(ended).count { it == id } >= times }

  private fun key(name: String) = JsonObject(mapOf("key" to JsonPrimitive(name), "shift" to JsonPrimitive(false)))

  private fun fieldOf(question: ActionQuestion?): LensNode.TextField = ((question?.tree as LensNode.Column).children.single() as LensNode.TextField)

  private fun fieldOrNull(question: ActionQuestion?): LensNode.TextField? = (question?.tree as? LensNode.Column)?.children?.singleOrNull() as? LensNode.TextField

  @Test
  fun listsAFileByItsNameAndAFolderByItsManifestsName() {
    write("status.js", "nikol.action({ run() {} });")
    write("new-branch/main.js", "nikol.action({ run() {} });")
    write("new-branch/manifest.json", """{ "name": "New branch" }""")
    write("plain/main.js", "nikol.action({ run() {} });")
    write("empty/readme.md", "no main file")
    write("status.test.js", "a test beside the action")
    write(".hidden.js", "hidden")
    write("notes.txt", "not an action")

    assertEquals(
      listOf(ListedAction("new-branch", "New branch"), ListedAction("plain", "plain"), ListedAction("status", "status")),
      actions().awaitListed { it.size == 3 },
    )
  }

  @Test
  fun anActionAddedLaterIsListedWithoutBeingRun() {
    folder.createDirectories()
    val actions = actions()
    // The first listing itself, not an empty list, which is there before it.
    changes.await { listings.get() > 0 }
    assertEquals(emptyList(), actions.listed.value)
    // Written again until it is listed: a write right after the listing can land before macOS reports changes in the folder, and nothing says when it does.
    val deadline = System.nanoTime() + 10_000_000_000
    do {
      write("late.js", """nikol.run("clipboard.write", { text: "ran at listing" }); nikol.action({ run() {} });""")
      val listed = runBlocking { withTimeoutOrNull(1_000) { actions.listed.first { it.isNotEmpty() } } }
    } while (listed == null && System.nanoTime() < deadline)

    assertEquals(listOf(ListedAction("late", "late")), actions.listed.value)
    assertEquals(emptyList(), read(commands))
  }

  @Test
  fun anActionAsksRunsACommandWithTheAnswerAndEnds() {
    write(
      "copy.js",
      """
        nikol.action({
          async run() {
            const text = await nikol.input({ placeholder: "Text…" });
            nikol.run("clipboard.write", { text });
          },
        });
      """,
    )
    val actions = actions()
    actions.run("copy")
    val asked = actions.awaitQuestion { it != null }
    assertEquals("copy", asked?.name)
    assertEquals("Text…", fieldOf(asked).placeholder)

    actions.input(asked!!.number, "change", JsonObject(mapOf("id" to JsonPrimitive(fieldOf(asked).id), "text" to JsonPrimitive("hello"))))
    actions.input(asked.number, "key", key("enter"))
    awaitEnded("copy")
    assertNull(actions.question.value)
    assertEquals(listOf("""copy: clipboard.write {"text":"hello"}"""), read(commands))
    assertEquals(emptyList(), read(notices))
  }

  @Test
  fun aQuestionClosedAnswersNullAndTheActionGoesOn() {
    write(
      "ask.js",
      """
        nikol.action({
          async run() {
            const first = await nikol.input();
            const second = await nikol.input({ placeholder: "again" });
            nikol.run("clipboard.write", { text: first + "/" + second });
          },
        });
      """,
    )
    val actions = actions()
    actions.run("ask")
    val first = actions.awaitQuestion { it != null }
    actions.cancel(first!!.number)
    val second = actions.awaitQuestion { it != null && fieldOf(it).placeholder == "again" }
    assertTrue(second!!.number != first.number, "the question after a closed one shows as another")
    actions.input(second.number, "key", key("enter"))
    awaitEnded("ask")
    assertEquals(listOf("""ask: clipboard.write {"text":"null/"}"""), read(commands))
  }

  @Test
  fun anActionRunsAnyProgramInAFolderAndReadsWhatItPrinted() {
    val project = home.resolve("src/project").createDirectories()
    write(
      "where.js",
      """
        nikol.action({
          async run() {
            const here = await nikol.exec(["pwd"], { directory: "$project" });
            const told = await nikol.exec(["sh", "-c", "echo \"$1\" >&2; exit 3", "sh", "a b; c"]);
            nikol.run("clipboard.write", { text: here.stdout.trim() + "|" + told.code + "|" + told.stderr.trim() });
          },
        });
      """.replace("$1", "\$1"),
    )
    val actions = actions()
    actions.run("where")
    awaitEnded("where")
    assertEquals(listOf("""where: clipboard.write {"text":"$project|3|a b; c"}"""), read(commands))
  }

  @Test
  fun anActionThatThrowsShowsWhyInANotice() {
    write("fail.js", """nikol.action({ async run() { const result = await nikol.exec(["sh", "-c", "echo no such branch >&2; exit 1"]); throw new Error(result.stderr); } });""")
    write("broken.js", """this is not JavaScript""")
    write("missing.js", """nikol.action({ async run() { await nikol.exec(["nikol-no-such-program"]); } });""")
    val actions = actions()
    for (id in listOf("fail", "broken", "missing")) {
      actions.run(id)
      awaitEnded(id)
    }
    val shown = read(notices)
    assertEquals("fail: no such branch", shown[0])
    assertTrue(shown[1].startsWith("broken: "), shown.toString())
    assertEquals("missing: nikol-no-such-program: not-found", shown[2])
  }

  // The second press of a key must not do the same thing twice; the run is over once it ended.
  @Test
  fun aRunStillGoingIsNotStartedAgainAndAnEndedOneIs() {
    write("once.js", """nikol.action({ async run() { nikol.run("clipboard.write", { text: "started" }); await nikol.input(); } });""")
    val actions = actions()
    actions.run("once")
    val asked = actions.awaitQuestion { it != null }
    actions.run("once")
    actions.cancel(asked!!.number)
    awaitEnded("once")
    assertEquals(1, read(commands).size)

    actions.run("once")
    actions.awaitQuestion { it != null && it.number != asked.number }
    assertEquals(2, read(commands).size)
  }

  @Test
  fun aSecondActionsQuestionWaitsForTheFirstToBeAnswered() {
    write("a.js", """nikol.action({ async run() { await nikol.input({ placeholder: "a" }); } });""")
    write("b.js", """nikol.action({ async run() { await nikol.input({ placeholder: "b" }); } });""")
    val actions = actions()
    actions.run("a")
    val first = actions.awaitQuestion { it != null }
    actions.run("b")
    actions.run("nothing-of-this-name")
    changes.await { read(logged).any { "no action is named nothing-of-this-name" in it } }
    assertEquals("a", fieldOf(actions.question.value).placeholder)

    actions.input(first!!.number, "key", key("enter"))
    assertEquals("b", fieldOf(actions.awaitQuestion { it != null && it.number != first.number }).placeholder)
  }

  @Test
  fun anActionPastItsTimeLimitIsStoppedWithItsProgramButNotWhileItAsks() {
    write("slow.js", """nikol.action({ timeout: 2, async run() { await nikol.input(); await nikol.exec(["sleep", "30"]); nikol.run("clipboard.write", { text: "late" }); } });""")
    write("longer.js", """nikol.action({ timeout: 3, async run() { await nikol.exec(["sleep", "30"]); } });""")
    val actions = actions(secondMillis = 150)
    actions.run("slow")
    val asked = actions.awaitQuestion { it != null }
    // An action with a longer limit runs out while the first still asks: the time the user takes to answer does not count.
    actions.run("longer")
    awaitEnded("longer")
    assertEquals(listOf("longer"), read(ended))

    actions.input(asked!!.number, "key", key("enter"))
    awaitEnded("slow")
    assertEquals(listOf("longer: Stopped: it ran longer than its time limit", "slow: Stopped: it ran longer than its time limit"), read(notices))
    assertEquals(emptyList(), read(commands))
  }

  // The name that reports the start can be sent by the action's own code; taken each time, it would give the action its whole limit again and again.
  @Test
  fun anActionCannotGiveItselfMoreTime() {
    write(
      "greedy.js",
      """
        nikol.action({
          timeout: 1,
          async run() {
            for (let i = 0; i < 100; i++) {
              nikol.run("action.started", { timeout: 300 });
              await nikol.exec(["sleep", "0.05"]);
            }
            nikol.run("clipboard.write", { text: "never" });
          },
        });
      """,
    )
    val actions = actions(secondMillis = 300)
    actions.run("greedy")
    awaitEnded("greedy")
    assertEquals(listOf("greedy: Stopped: it ran longer than its time limit"), read(notices))
    assertEquals(emptyList(), read(commands))
  }

  // A question left open must not stop the clock for the programs the action runs meanwhile.
  @Test
  fun theLimitCountsWhileAProgramRunsEvenWithAQuestionOpen() {
    write("both.js", """nikol.action({ timeout: 1, async run() { nikol.input(); await nikol.exec(["sleep", "30"]); } });""")
    val actions = actions(secondMillis = 300)
    actions.run("both")
    awaitEnded("both")
    assertEquals(listOf("both: Stopped: it ran longer than its time limit"), read(notices))
  }

  // An action that asks again each time would hold the keyboard for good: its clock stands still while it asks.
  @Test
  fun anActionWhoseQuestionsAreClosedThreeTimesIsStopped() {
    write("again.js", """nikol.action({ async run() { while ((await nikol.input()) === null) {} nikol.run("clipboard.write", { text: "answered" }); } });""")
    val actions = actions()
    actions.run("again")
    var asked = actions.awaitQuestion { it != null }
    repeat(2) {
      val before = asked!!.number
      actions.cancel(before)
      asked = actions.awaitQuestion { it != null && it.number != before }
    }
    actions.cancel(asked!!.number)
    awaitEnded("again")
    assertNull(actions.question.value)
    assertEquals(listOf("again: Stopped: its questions were closed"), read(notices))
    assertEquals(emptyList(), read(commands))
  }

  // A lens in the actions folder would draw what it likes where a question shows, with no time limit.
  @Test
  fun aFileThatRegistersALensIsNotRunAsAnAction() {
    write("lens.js", """nikol.register({ render() { return nikol.ui.text("not a question"); } });""")
    write("mixed.js", """nikol.action({ run() { nikol.register({ render() { return nikol.ui.text("not a question"); } }); } });""")
    val actions = actions()
    actions.run("lens")
    awaitEnded("lens")
    actions.run("mixed")
    awaitEnded("mixed")
    assertNull(actions.question.value)
    assertEquals(listOf("lens: The file did not call action", "mixed: an action cannot register a lens"), read(notices))
  }

  // The clock stops for the user's answer also when the question comes after a program, which has ended by then.
  @Test
  fun aQuestionAskedAfterAProgramDoesNotCountAgainstTheLimit() {
    write("then.js", """nikol.action({ timeout: 2, async run() { await nikol.exec(["true"]); await nikol.input(); nikol.run("clipboard.write", { text: "answered" }); } });""")
    write("longer.js", """nikol.action({ timeout: 3, async run() { await nikol.exec(["sleep", "30"]); } });""")
    val actions = actions(secondMillis = 150)
    actions.run("then")
    val asked = actions.awaitQuestion { it != null }
    actions.run("longer")
    awaitEnded("longer")
    assertEquals(listOf("longer"), read(ended))

    actions.input(asked!!.number, "key", key("enter"))
    awaitEnded("then")
    assertEquals(listOf("""then: clipboard.write {"text":"answered"}"""), read(commands))
  }

  // As the app runs them: in a lens server, one for each run, which goes with the run.
  @Test
  fun anActionRunsInALensServerOfItsOwnThatEndsWithIt() {
    macOnly(NEEDS_LENS_SERVER)
    val started = java.util.concurrent.CopyOnWriteArrayList<Process>()
    val servers = LensServers(start = { TestLensServers.process().also(started::add) }, log = { record(logged, it) })
    try {
      write(
        "ask.js",
        """
          nikol.action({
            async run() {
              const text = await nikol.input();
              const said = await nikol.exec(["echo", text]);
              const again = await nikol.choose(["one", said.stdout.trim()]);
              nikol.run("clipboard.write", { text: again });
            },
          });
        """,
      )
      val actions = actions(engines = servers)
      repeat(2) { round ->
        actions.run("ask")
        val asked = actions.awaitQuestion { fieldOrNull(it) != null }
        actions.input(asked!!.number, "change", JsonObject(mapOf("id" to JsonPrimitive(fieldOf(asked).id), "text" to JsonPrimitive("hello $round"))))
        actions.input(asked.number, "key", key("enter"))
        // Another question, since a program ran in between: the first was taken off the screen when it was answered.
        val list = actions.awaitQuestion { it != null && it.number != asked.number }
        actions.input(list!!.number, "key", key("down"))
        actions.input(list.number, "key", key("enter"))
        awaitEnded("ask", times = round + 1)
      }
      assertEquals(listOf("""ask: clipboard.write {"text":"hello 0"}""", """ask: clipboard.write {"text":"hello 1"}"""), read(commands))
      assertEquals(emptyList(), read(notices))
      assertEquals(2, started.size)
      assertEquals(0, servers.ownServers)
      assertTrue(started.all { it.waitFor(5, java.util.concurrent.TimeUnit.SECONDS) })
    } finally {
      made?.close()
      servers.close()
    }
  }

  @Test
  fun aFolderActionImportsItsOwnFilesAndAFileLinkedFromElsewhereRuns() {
    write("greet/main.js", """import { word } from "./word.js"; nikol.action({ run() { nikol.run("clipboard.write", { text: word }); } });""")
    write("greet/word.js", """export const word = "hello";""")
    val elsewhere = root.resolve("dotfiles/linked.js")
    elsewhere.parent.createDirectories()
    elsewhere.writeText("""nikol.action({ run() { nikol.run("clipboard.write", { text: "linked" }); } });""")
    Files.createSymbolicLink(folder.resolve("linked.js"), elsewhere)
    val actions = actions()
    actions.run("greet")
    awaitEnded("greet")
    actions.run("linked")
    awaitEnded("linked")
    assertEquals(listOf("""greet: clipboard.write {"text":"hello"}""", """linked: clipboard.write {"text":"linked"}"""), read(commands))
  }

  // Without the developer's own git settings: one that signs commits would wait for a passphrase, and one that hides untracked files would list nothing.
  private val gitAlone = mapOf("GIT_CONFIG_GLOBAL" to "/dev/null", "GIT_CONFIG_NOSYSTEM" to "1")

  private fun git(vararg args: String): String {
    val process = ProcessBuilder(listOf("git", "-C", home.toString()) + args).redirectErrorStream(true).apply { environment().putAll(gitAlone) }.start()
    val output = process.inputStream.bufferedReader().readText()
    assertEquals(0, process.waitFor(), output)
    return output.trim()
  }

  // Without a tab in the state the examples run in the home folder, which is a repository here.
  @Test
  fun theExampleActionsCreateABranchAndCopyAChangedFile() {
    java.io.File("examples/actions").copyRecursively(folder.toFile())
    git("init", "--quiet", "--initial-branch=main")
    // A branch exists only once it has a commit; without one, creating the same branch twice is not an error.
    git("-c", "user.name=Test", "-c", "user.email=test@example.invalid", "commit", "--quiet", "--allow-empty", "-m", "first")
    home.resolve("notes.txt").writeText("new")
    val actions = actions()
    assertEquals(listOf(ListedAction("new-branch", "New Branch"), ListedAction("status", "status")), actions.awaitListed { it.size == 2 })

    actions.run("new-branch")
    val asked = actions.awaitQuestion { it != null }
    actions.input(asked!!.number, "change", JsonObject(mapOf("id" to JsonPrimitive(fieldOf(asked).id), "text" to JsonPrimitive(" feature/x "))))
    actions.input(asked.number, "key", key("enter"))
    awaitEnded("new-branch")
    assertEquals(emptyList(), read(notices))
    assertEquals("feature/x", git("branch", "--show-current"))

    actions.run("status")
    val list = actions.awaitQuestion { it != null }
    actions.input(list!!.number, "key", key("enter"))
    awaitEnded("status")
    assertEquals(listOf("""status: clipboard.write {"text":"notes.txt"}"""), read(commands))

    // The same name again: git says why, and the notice shows its last line.
    actions.run("new-branch")
    val again = actions.awaitQuestion { it != null }
    actions.input(again!!.number, "change", JsonObject(mapOf("id" to JsonPrimitive(fieldOf(again).id), "text" to JsonPrimitive("feature/x"))))
    actions.input(again.number, "key", key("enter"))
    awaitEnded("new-branch", times = 2)
    // git words it in the user's language, so only the name is looked for.
    assertTrue(read(notices).single().let { it.startsWith("New Branch: ") && "feature/x" in it }, read(notices).toString())
  }

  @Test
  fun oneRunStartsOneAgentAndShowsAFewNotices() {
    write(
      "many.js",
      """
        nikol.action({
          run() {
            for (let i = 0; i < 5; i++) nikol.notice.show("notice " + i);
            nikol.run("agent.resume", { id: 1 });
            nikol.run("project.open", { id: "p" });
            nikol.popup.close();
          },
        });
      """,
    )
    val actions = actions()
    actions.run("many")
    awaitEnded("many")
    assertEquals(listOf("many: notice 0", "many: notice 1", "many: notice 2"), read(notices))
    assertEquals(listOf("""many: agent.resume {"id":1}"""), read(commands))
  }
}
