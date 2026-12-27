package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.core.LensLimits
import io.github.mataku.nikol.lens.core.LensSlot
import io.github.mataku.nikol.lens.core.MAX_SCRIPT_BYTES
import io.github.mataku.nikol.lens.core.visibleText
import io.github.mataku.nikol.platform.file.FolderWatcher
import io.github.mataku.nikol.platform.file.readAtMost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import java.io.IOException
import java.nio.file.DirectoryIteratorException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.Executors
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.name

/** An action the actions folder holds: [id] is its file's or folder's name, which key bindings name, and [name] what the user reads. */
data class ListedAction(val id: String, val name: String)

/**
 * What an action asks the user now: the tree of its question, drawn where a popup lens is, for the action [id].
 * [number] names this showing of it: a question the action asks after one was closed has another number, so that what closes the first cannot be taken for the second.
 */
data class ActionQuestion(val number: Int, val id: String, val name: String, val tree: LensNode)

/**
 * Runs the user's actions: each a JavaScript file in [actionsDir], or a folder there with a `main.js`, that runs once when the user asks for it and ends.
 * Unlike a lens, an action may run any program, so each run gets a lens server of its own, and nothing here starts one except [run].
 * Every run is changed only on one thread of its own, so an engine never sees two calls at once; what an engine's host call tells is kept and applied there after the call.
 */
class LensActions(
  private val actionsDir: Path,
  private val home: Path,
  /** The state as it is now, read when a run is sent something: following every change would wake this thread several times a second with no action running. */
  private val state: () -> SharedLensState?,
  /** Gets a command an action asks for, with the action's name made safe to show; every one counts as the user's, since only the user starts an action. */
  private val runCommand: (name: String, argsJson: String, action: String) -> Unit,
  /** Gets the action's name and a text to show in a notice, both already made safe to show. */
  private val showNotice: (name: String, text: String) -> Unit,
  private val limits: LensLimits = LensLimits(),
  private val log: (String) -> Unit = System.err::println,
  private val execEnvironment: () -> Map<String, String> = { System.getenv() },
  private val engines: LensEngines = InAppEngines,
  /** How long one second of an action's time limit lasts, which tests shorten. */
  private val secondMillis: Long = 1_000,
) : AutoCloseable {
  private val thread = Executors.newSingleThreadExecutor { Thread(it, "nikol-actions").apply { isDaemon = true } }
  private val scope = CoroutineScope(SupervisorJob() + thread.asCoroutineDispatcher())
  private val changes = Channel<Unit>(Channel.CONFLATED)
  private val watcher = FolderWatcher("nikol-action-watch") { changes.trySend(Unit) }
  private val mutableListed = MutableStateFlow<List<ListedAction>>(emptyList())

  val listed: StateFlow<List<ListedAction>> = mutableListed.asStateFlow()
  private val mutableQuestion = MutableStateFlow<ActionQuestion?>(null)

  /** The question on screen, the oldest of those waiting: a second action that asks waits its turn rather than take the keyboard from the first. */
  val question: StateFlow<ActionQuestion?> = mutableQuestion.asStateFlow()

  @Volatile internal var afterListing: () -> Unit = {}

  /** Runs after a run ended, with the action's id. */
  @Volatile internal var afterRun: (String) -> Unit = {}

  private val lastState: String get() = state()?.json ?: EMPTY_STATE_JSON
  private val runs = ArrayList<Run>()
  private val asking = ArrayList<Run>()
  private var runNumber = 0
  private var questionNumber = 0

  private class Found(val id: String, val name: String, val main: Path, val folder: Path?)

  private inner class Run(val found: Found, val number: Int) {
    val processes = LensProcesses(home, execEnvironment, LensProcesses.MAX_TIMEOUT_MILLIS)
    lateinit var engine: LensEngine
    var tree: LensNode? = null
    var question = 0
    var started = false

    // Written by the host's calls, which the engine makes on its own thread while this one waits for the call, and applied here once the call returned.
    @Volatile var startedSeconds: Int? = null
    @Volatile var outcome: Outcome? = null
    var closed = 0
    var remainingMillis = DEFAULT_SECONDS * secondMillis
    var countingSince: Long? = null
    var deadline: Job? = null
    var ended = false
    var notices = 0
    val askedOnce = HashSet<String>()
    val shownName: String get() = found.name
  }

  private sealed interface Outcome {
    data object Done : Outcome

    data class Failed(val message: String) : Outcome
  }

  fun start() {
    scope.launch {
      // An exception here would end the loop, and with it every later listing, without a word.
      guarded { list() }
      for (change in changes) {
        // Editors write a file more than once on a save, so changes that arrive together are handled once.
        delay(SETTLE_MILLIS)
        guarded { list() }
      }
    }
  }

  /** Starts the action [id], unless a run of it is still going: a second press would otherwise do the same thing twice. */
  fun run(id: String) {
    scope.launch { guarded { startRun(id) } }
  }

  /** Sends the question on screen an event of the user's, such as a key or a change of its field. */
  fun input(question: Int, name: String, payload: JsonObject) {
    scope.launch { guarded { asking.firstOrNull()?.takeIf { it.question == question }?.let { send(it, eventJson(name, payload)) } } }
  }

  /** Closes the question on screen as the user's Esc does: it answers null, and the action goes on. */
  fun cancel(question: Int) {
    scope.launch {
      guarded {
        asking.firstOrNull()?.takeIf { it.question == question }?.let { run ->
          // An action that asks again each time its question is closed would otherwise hold the keyboard for good, with its clock stopped.
          if (++run.closed > MAX_CLOSED) {
            showNotice(run.shownName, "Stopped: its questions were closed")
            return@let end(run)
          }
          // Numbered anew before the answer, so that a question the action asks right after shows as another.
          run.question = ++questionNumber
          send(run, eventJson(CANCEL, JsonObject(emptyMap())))
        }
      }
    }
  }

  private inline fun guarded(body: () -> Unit) {
    try {
      body()
    } catch (e: Exception) {
      log("actions: Nikol could not run an action: $e")
    }
  }

  private fun list() {
    // Watched before the folder is read: an action saved between the reading and the watching would otherwise be missed until the next change.
    val top = if (actionsDir.isDirectory()) actionsDir else actionsDir.parent ?: actionsDir
    watcher.watch(watcher.folders + top)
    val found = guardedList()
    mutableListed.value = found.map { ListedAction(it.id, it.name) }
    watcher.watch(buildSet { add(top); found.mapNotNullTo(this) { it.folder } })
    afterListing()
  }

  private fun guardedList(): List<Found> = try {
    actions()
  } catch (e: IOException) {
    log("actions: could not read $actionsDir: $e")
    emptyList()
  } catch (e: DirectoryIteratorException) {
    // What a folder throws when it fails while it is listed.
    log("actions: could not read $actionsDir: $e")
    emptyList()
  }

  // A link is followed, for the folder and for each action: the actions are the user's own, kept wherever they keep them, such as a dotfiles repository.
  private fun actions(): List<Found> {
    if (!actionsDir.isDirectory()) return emptyList()
    // Cut before sorting: a folder of a hundred thousand files linked here by mistake is not read whole on every change.
    val entries = Files.newDirectoryStream(actionsDir).use { stream -> stream.asSequence().take(MAX_ENTRIES).toList() }.sortedBy { it.name }
    val byId = LinkedHashMap<String, Found>()
    for (entry in entries) {
      val found = actionAt(entry) ?: continue
      // A file and a folder of one name: the first in the folder's order stands, and the log says so, since a key can name only one.
      if (byId.putIfAbsent(found.id, found) != null) log("actions: ${entry.name} is left out, since another action is named ${found.id}")
      if (byId.size == MAX_ACTIONS) break
    }
    return byId.values.toList()
  }

  private fun actionAt(entry: Path): Found? {
    val found = when {
      entry.name.startsWith(".") -> null
      entry.isDirectory() -> folderAction(entry)
      entry.name.endsWith(SCRIPT_SUFFIX) && !entry.name.endsWith(TEST_SUFFIX) && entry.isRegularFile() -> entry.name.removeSuffix(SCRIPT_SUFFIX).let { Found(it, it, entry, null) }
      else -> null
    } ?: return null
    val id = found.id
    return found.takeIf { id.isNotEmpty() && id.length <= MAX_ID_CHARS && visibleText(id) == id }
  }

  private fun folderAction(entry: Path): Found? {
    val main = entry.resolve(MAIN_FILE).takeIf { it.isRegularFile() } ?: return null
    val folder = entry.toRealPath()
    return Found(entry.name, manifestName(folder)?.let(::shown)?.ifBlank { null } ?: entry.name, main, folder)
  }

  private fun shown(text: String): String = visibleText(text.take(MAX_NAME_CHARS * 4)).trim().take(MAX_NAME_CHARS)

  private fun manifestName(folder: Path): String? = try {
    val text = folder.resolve(MANIFEST_FILE).takeIf { it.isRegularFile() }?.let { readAtMost(it, MAX_MANIFEST_BYTES) }
    ((text?.let(Json::parseToJsonElement) as? JsonObject)?.get("name") as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
  } catch (_: IOException) {
    null
  } catch (_: IllegalArgumentException) {
    null
  }

  private fun startRun(id: String) {
    if (runs.any { it.found.id == id }) return
    val found = guardedList().firstOrNull { it.id == id } ?: return log("actions: no action is named $id")
    val source = try {
      found.main.toRealPath().takeIf { it.isRegularFile() }?.let { readAtMost(it, MAX_SCRIPT_BYTES) }
    } catch (_: IOException) {
      null
    } ?: return showNotice(found.name, "Could not read the action's file")
    val run = Run(found, ++runNumber)
    run.engine = try {
      // A key of its own for every run: an action may run any program, so nothing else, not even another run of it, shares its lens server.
      engines.create(Host(run), limits, bundled = false, ownServer = "$ONE_RUN_SERVER${found.id}\u0000${run.number}") { scope.launch { serverEnded(run) } }
    } catch (e: Exception) {
      return showNotice(found.name, shown("Could not start: $e"))
    }
    runs += run
    count(run)
    val imported = found.folder?.let { folder -> { name: String -> module(folder, found.main.parent.resolve(name)) } } ?: { null }
    when (val result = run.engine.load(source, imported)) {
      is LensResult.Failed -> fail(run, result.message)
      is LensResult.Reply -> send(run, """{"start":true,"state":$lastState}""", limits.loadMillis)
    }
  }

  // Only a regular file inside the action's own folder, as a lens imports: a link there must not read a file from elsewhere as code.
  private fun module(folder: Path, file: Path): String? = try {
    file.toRealPath().takeIf { it.startsWith(folder) && it.isRegularFile() }?.let { readAtMost(it, MAX_SCRIPT_BYTES) }
  } catch (_: IOException) {
    null
  }

  private fun serverEnded(run: Run) {
    if (!run.ended) fail(run, "The process it ran in ended")
  }

  // The bootstrap draws before what waited goes on, so a question asked after an answer or a program is not in that reply: the second call fetches it.
  private fun send(run: Run, message: String, millis: Long? = null) {
    if (run.ended || !deliver(run, message, millis)) return
    // Once: the action's own code can send the name that reports the start too, and each time would give it its whole limit again.
    val seconds = run.startedSeconds
    if (!run.started && seconds != null) {
      run.started = true
      pause(run)
      run.remainingMillis = seconds.coerceIn(1, MAX_SECONDS) * secondMillis
      count(run)
    }
    // A file that registers a lens instead would draw what it likes where a question shows, without a time limit.
    if (!run.started) return fail(run, "The file did not call action")
    if (!run.ended) deliver(run, "{}", null)
    if (!run.ended) settle(run)
  }

  private fun deliver(run: Run, message: String, millis: Long?): Boolean {
    when (val result = run.engine.dispatch(message, millis)) {
      is LensResult.Failed -> {
        fail(run, result.message)
        return false
      }
      is LensResult.Reply -> when (val tree = lensTree(result.json, slot = LensSlot.POPUP)) {
        LensTree.Hidden -> run.tree = null
        LensTree.Unchanged -> Unit
        is LensTree.Shown -> run.tree = tree.node
        is LensTree.Invalid -> {
          fail(run, tree.message)
          return false
        }
      }
    }
    return true
  }

  private fun settle(run: Run) {
    when (val outcome = run.outcome) {
      Outcome.Done -> return end(run)
      is Outcome.Failed -> return fail(run, outcome.message)
      null -> Unit
    }
    val asks = run.tree != null
    if (asks && run !in asking) {
      asking += run
      run.question = ++questionNumber
    } else if (!asks) {
      asking -= run
    }
    clock(run)
    publish()
  }

  // Only the time the user takes to answer is not the action's: the limit counts while no question of this run waits, and also while one waits but a program of the run still runs.
  private fun clock(run: Run) {
    val waitsForTheUser = run in asking && run.processes.isIdle
    if (waitsForTheUser && run.deadline != null) pause(run) else if (!waitsForTheUser && run.deadline == null) count(run)
  }

  private fun publish() {
    mutableQuestion.value = asking.firstOrNull()?.let { run -> run.tree?.let { ActionQuestion(run.question, run.found.id, run.found.name, it) } }
  }

  private fun count(run: Run) {
    run.deadline?.cancel()
    run.countingSince = System.nanoTime()
    run.deadline = scope.launch {
      delay(run.remainingMillis)
      if (!run.ended) {
        showNotice(run.shownName, "Stopped: it ran longer than its time limit")
        end(run)
      }
    }
  }

  private fun pause(run: Run) {
    run.deadline?.cancel()
    run.deadline = null
    run.countingSince?.let { run.remainingMillis = (run.remainingMillis - (System.nanoTime() - it) / NANOS_PER_MILLI).coerceAtLeast(0) }
    run.countingSince = null
  }

  private fun fail(run: Run, message: String) {
    if (run.ended) return
    // Cut before cleaning, so that a text of megabytes is not scanned whole.
    val text = visibleText(message.take(MAX_NOTICE_CHARS * 4)).trim().take(MAX_NOTICE_CHARS)
    showNotice(run.shownName, text.ifEmpty { "Failed" })
    end(run)
  }

  private fun end(run: Run) {
    if (run.ended) return
    run.ended = true
    run.deadline?.cancel()
    run.processes.close()
    run.engine.close()
    runs -= run
    asking -= run
    publish()
    afterRun(run.found.id)
  }

  private fun eventJson(name: String, payload: JsonObject): String =
    JsonObject(mapOf("event" to JsonObject(mapOf("name" to JsonPrimitive(name), "payload" to payload)))).toString().dropLast(1) + ""","state":$lastState}"""

  private inner class Host(private val run: Run) : LensHost {
    override fun readTextFile(path: String): String? = null

    override fun listFolder(path: String): String? = null

    override fun watchFolder(path: String) {}

    override fun timerAfter(millis: Long, id: String) {}

    override fun home(): String = home.toString()

    override fun log(line: String) {
      this@LensActions.log("${run.shownName}: console: $line")
    }

    override fun exec(argsJson: String) {
      val fields = Json.parseToJsonElement(argsJson) as? JsonObject ?: return
      val id = (fields["id"] as? JsonPrimitive)?.contentOrNull.orEmpty()
      val argv = (fields["argv"] as? JsonArray)?.map { (it as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.content }
      val directory = (fields["directory"] as? JsonPrimitive)?.contentOrNull
      val onDone = { result: JsonObject ->
        scope.launch { guarded { if (!run.ended) send(run, eventJson("exec", result)) } }
        Unit
      }
      val words = argv?.filterNotNull()?.takeIf { it.size == argv.size && isCommandLine(it) }
      if (words == null || !isFolder(directory)) return run.processes.refuse(id, "invalid-params", onDone)
      run.processes.start(id, words[0], words.drop(1), null, false, directory, onDone = onDone)
    }

    private fun isCommandLine(words: List<String>): Boolean =
      words.isNotEmpty() && words[0].isNotBlank() && words.size <= MAX_ARGS && words.sumOf { it.length } <= MAX_ARG_CHARS && words.none { '\u0000' in it }

    private fun isFolder(directory: String?): Boolean =
      directory == null || (directory.length <= MAX_PATH_CHARS && '\u0000' !in directory && (directory.startsWith("/") || directory == "~" || directory.startsWith("~/")))

    override fun run(name: String, argsJson: String) {
      when (name) {
        STARTED -> if (run.startedSeconds == null) run.startedSeconds = ((Json.parseToJsonElement(argsJson) as? JsonObject)?.get("timeout") as? JsonPrimitive)?.intOrNull ?: DEFAULT_SECONDS
        DONE -> run.outcome = run.outcome ?: Outcome.Done
        FAILED -> run.outcome = run.outcome ?: Outcome.Failed(((Json.parseToJsonElement(argsJson) as? JsonObject)?.get("message") as? JsonPrimitive)?.contentOrNull.orEmpty())
        SHOW_NOTICE -> notice(argsJson)
        else -> if (!name.startsWith("lens.") && !name.startsWith("action.") && firstOfRun(name)) runCommand(name, argsJson, run.shownName)
      }
    }

    private fun notice(argsJson: String) {
      if (run.notices >= MAX_NOTICES) return
      val text = ((Json.parseToJsonElement(argsJson) as? JsonObject)?.get("text") as? JsonPrimitive)?.contentOrNull.orEmpty()
      val shown = visibleText(text.take(MAX_NOTICE_CHARS * 4)).trim().take(MAX_NOTICE_CHARS)
      if (shown.isEmpty()) return
      run.notices++
      showNotice(run.shownName, shown)
    }

    // One agent for each run, whichever command starts it, as a lens starts one for each click or key: an action that loops would otherwise start one per pass.
    private fun firstOfRun(name: String): Boolean {
      val limit = ONCE_PER_INPUT[name] ?: return true
      if (run.askedOnce.add(limit)) return true
      this@LensActions.log("${run.shownName}: $name: $limit for each run of an action")
      return false
    }
  }

  // Not waited for: this runs on the UI thread at Quit, and the actions' thread may be inside a call that takes seconds, or in a look at a folder that never answers.
  // The lens servers are killed by their owner's close either way.
  override fun close() {
    scope.cancel()
    val _ = runCatching {
      thread.execute {
        runs.toList().forEach { run ->
          run.ended = true
          run.processes.close()
          run.engine.close()
        }
        runs.clear()
      }
    }
    thread.shutdown()
    watcher.close()
  }

  private companion object {
    const val SETTLE_MILLIS = 100L
    const val MAIN_FILE = "main.js"
    const val MANIFEST_FILE = "manifest.json"
    const val SCRIPT_SUFFIX = ".js"
    const val TEST_SUFFIX = ".test.js"
    const val MAX_MANIFEST_BYTES = 64 * 1024L
    const val MAX_ENTRIES = 1_000
    const val MAX_ACTIONS = 200
    const val MAX_ID_CHARS = 100
    const val MAX_NAME_CHARS = 100
    const val MAX_NOTICE_CHARS = 200
    const val MAX_NOTICES = 3
    const val MAX_CLOSED = 2
    const val MAX_ARGS = 256
    const val MAX_ARG_CHARS = 524_288
    const val MAX_PATH_CHARS = 1024
    const val DEFAULT_SECONDS = 10
    const val MAX_SECONDS = 300
    const val NANOS_PER_MILLI = 1_000_000L
    const val CANCEL = "action.cancel"
    const val STARTED = "action.started"
    const val DONE = "action.done"
    const val FAILED = "action.failed"
    const val SHOW_NOTICE = "lens.notice.show"
  }
}
