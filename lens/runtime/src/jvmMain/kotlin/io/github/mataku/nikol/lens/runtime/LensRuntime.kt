package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.platform.file.FolderWatcher
import io.github.mataku.nikol.lens.core.ANY_ARGS
import io.github.mataku.nikol.lens.core.CommandRun
import io.github.mataku.nikol.lens.core.LensButton
import io.github.mataku.nikol.lens.core.LensLimits
import io.github.mataku.nikol.lens.core.LensManifest
import io.github.mataku.nikol.lens.core.LensPermissions
import io.github.mataku.nikol.lens.core.LensPopup
import io.github.mataku.nikol.lens.core.LensSide
import io.github.mataku.nikol.lens.core.LensSlot
import io.github.mataku.nikol.lens.core.MAX_COMMAND_NAME
import io.github.mataku.nikol.lens.core.MAX_MANIFEST_BYTES
import io.github.mataku.nikol.lens.core.MAX_SCRIPT_BYTES
import io.github.mataku.nikol.lens.core.commandRun
import io.github.mataku.nikol.lens.core.passedTexts
import io.github.mataku.nikol.lens.core.execCall
import io.github.mataku.nikol.lens.core.lensManifest
import io.github.mataku.nikol.lens.runtime.ui.LensInput
import io.github.mataku.nikol.platform.file.readAtMost
import io.github.mataku.nikol.lens.core.visibleText
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.FileTime
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.name

/** The sidebar layout a lens's manifest asks for, and the lens's name, which the settings show beside the layout they no longer decide. */
data class LensLayout(val layout: String, val lensName: String)

data class ListedLens(val id: String, val name: String, val button: LensButton? = null, val side: LensSide? = null)

/** The commands of which one click or key of a lens, or one run of an action, runs only the first, with what that limit is in words. */
internal val ONCE_PER_INPUT = mapOf("agent.resume" to "one agent starts", "project.open" to "one agent starts", "project.done.set" to "one project is marked")

/** The state a lens or an action gets until Nikol's own arrives. */
internal val EMPTY_STATE_JSON = lensStateJson(LensState(emptyList(), focused = true))

/** Everything runs on one thread of its own, so the engine never sees two calls at once. */
class LensRuntime(
  private val lensesDir: Path,
  private val files: LensFiles,
  private val states: Flow<SharedLensState>,
  /** Gets the name and the JSON arguments of a command the lens asks for; which commands a lens may run is the app's decision. */
  private val runCommand: (name: String, argsJson: String) -> Unit,
  private val limits: LensLimits = LensLimits(),
  private val log: (String) -> Unit = System.err::println,
  private val slot: LensSlot = LensSlot.RIGHT,
  private val selected: Flow<String?>? = null,
  private val execEnvironment: () -> Map<String, String> = { System.getenv() },
  /** Lenses shipped with nikol, each used only when the lenses folder has no folder of the same name, enabled or not. */
  private val bundledDir: Path? = null,
  private val only: String? = null,
  private val data: LensData? = null,
  private val shown: Flow<Boolean>? = null,
  private val terminals: TerminalHost? = null,
  /** Gets a side lens's own id and the props it showed its side with, already checked; the app shows the side and hands the props back through [open]. */
  private val showSide: (id: String, propsJson: String) -> Unit = { _, _ -> },
  /** Gets a side lens's own id when it hides its side, already checked. */
  private val hideSide: (id: String) -> Unit = {},
  /** Gets the lens's name and the text of a notice it shows, both already made safe to show. */
  private val showNotice: (name: String, text: String) -> Unit = { _, _ -> },
  /** Gets, in place of [runCommand], a command the lens asks for while it handles a click, a menu item or a key, with the lens's name made safe to show; the app may let only these close, rename or resume an agent. */
  private val runUserCommand: (name: String, argsJson: String, lens: String) -> Unit = { name, args, _ -> runCommand(name, args) },
  /** Makes each lens's engine: in the lens server in the app, in QuickJS in the app by default and in tests. */
  private val engines: LensEngines = InAppEngines,
) : AutoCloseable {
  @Volatile internal var loadAttempts = 0
    private set
  @Volatile internal var checks = 0
    private set

  /** How often the lenses were listed, which a change only in a folder a lens watches does not need. */
  @Volatile internal var listings = 0
    private set

  internal val watchedFolders: Set<Path> get() = watcher.folders + lensWatcher.folders

  /** Runs after each check of the lenses, which is when [checks] and [watchedFolders] change. */
  @Volatile internal var afterCheck: () -> Unit = {}

  private val thread = Executors.newSingleThreadExecutor { Thread(it, "nikol-lenses").apply { isDaemon = true } }
  private val scope = CoroutineScope(SupervisorJob() + thread.asCoroutineDispatcher())
  private val changes = Channel<Unit>(Channel.CONFLATED)
  // Set by a change that may add, remove or edit a lens, which needs the lenses listed again; a change only in a folder a lens watches leaves it unset.
  private val listAgain = AtomicBoolean(true)
  private val watcher = FolderWatcher { requestCheck() }

  // The watched folders a change was reported in since they were last compared.
  private val changedFolders = ConcurrentHashMap.newKeySet<Path>()

  // The folders the loaded lens asked for, apart from the lenses' own, so that a change in them only compares their signatures:
  // a lens watching a busy folder would otherwise list and walk every lens up to ten times a second.
  private val lensWatcher = FolderWatcher("nikol-lens-folders", onChangeIn = { changedFolders.add(it) }) { changes.trySend(Unit) }
  private val mutablePanel = MutableStateFlow<LensPanel?>(null)
  val panel: StateFlow<LensPanel?> = mutablePanel.asStateFlow()
  private val mutablePopupLenses = MutableStateFlow<List<ListedLens>>(emptyList())

  val popupLenses: StateFlow<List<ListedLens>> = mutablePopupLenses.asStateFlow()
  private val mutableSideLenses = MutableStateFlow<List<ListedLens>>(emptyList())

  val sideLenses: StateFlow<List<ListedLens>> = mutableSideLenses.asStateFlow()
  private val mutableBadge = MutableStateFlow(false)

  val badge: StateFlow<Boolean> = mutableBadge.asStateFlow()
  private val mutableDockBadge = MutableStateFlow(0)

  val dockBadge: StateFlow<Int> = mutableDockBadge.asStateFlow()
  private val mutablePresent = MutableStateFlow(true)

  /** Whether an enabled lens holds the slot; the window leaves the sidebar's column out while none does. */
  val present: StateFlow<Boolean> = mutablePresent.asStateFlow()
  private val mutableLayout = MutableStateFlow<LensLayout?>(null)

  /** The sidebar layout the running lens's manifest asks for, or null to follow the settings. */
  val layout: StateFlow<LensLayout?> = mutableLayout.asStateFlow()

  // The user's sidebar or header lens that failed to load or was stopped, by folder and file times: nikol's own shows in its place until its files change.
  private var failedOwn: Pair<Path, Long>? = null

  // Shown under nikol's own sidebar while it stands in for the user's, so that the user learns why theirs is gone; the header has no room for it and leaves it to the log.
  private var fallbackNotice: String? = null

  private var wanted: String? = null
  private var isShown = false

  // Set only while a click, a menu item or a key is dispatched, so that a lens can show its side only as the answer to something the user did.
  private var handlingInput = false

  /** The id of the text field in the tree shown, which a tree may keep while it answers anything else. */
  private var shownField: String? = null
  private val pendingChange = AtomicReference<Pair<String, String>?>(null)
  // By slider, so that a value left waiting on one is not lost when another moves before it is sent; a tree holds a bounded number of sliders.
  private val pendingSlides = LinkedHashMap<String, Int>()

  // One notice per click or key: a lens looping over notice.show in one event would otherwise queue a state change for each call.
  private var noticeShown = false
  private val askedOnce = HashSet<String>()

  // The props a side was last shown with, kept until the side is loaded and shown, and then sent once as an "open" event.
  private var pendingOpen: JsonObject? = null

  // A side lens without background that was hidden, kept loaded until the programs it started on hiding end, such as shutting down a device.
  private var leaving: Loaded? = null
  private val pendingKeys = AtomicInteger()
  private var shownId = ""
  private var shownPopup: LensPopup? = null
  private var shownButton: LensButton? = null

  private var loaded: Loaded? = null
  private val svgs = LensSvgFiles()
  private val unreadButtonIcons = mutableSetOf<Pair<Path, String>>()
  private val oversizedManifests = mutableSetOf<Path>()

  private class ReadManifest(val modified: FileTime, val size: Long, val manifest: LensManifest?)

  // check() lists the lenses on every change of any watched folder, a lens's own included, so a manifest is parsed again only when its file changed.
  private val manifests = HashMap<Path, ReadManifest>()

  // The folder and file times of a lens that failed to load, so that it is tried again only once its files change.
  private var failed: Pair<Path, Long>? = null
  // Until nikol's state arrives, a lens still gets one of the documented shape, so that it never has to guard against `{}`.
  private var latestState: SharedLensState? = null
  private val lastState: String get() = latestState?.json ?: EMPTY_STATE_JSON
  private val firstState = CompletableDeferred<Unit>()
  private var generation = 0

  private inner class Loaded(val id: String, val folder: Path, val manifest: LensManifest, var stamp: Long, val engine: LensEngine) {
    val watched = linkedMapOf<Path, Long>()

    /** Whether Nikol did not take the tree this lens gave last, so that the next message asks for the tree whole ([lensAgain]). */
    var again = false

    // A side lens's popup runs beside its side as another copy of the same code; under the same name, each tree it drew would end the other's terminals.
    // The `/` cannot be in a folder name, so no other lens's folder can take the popup's name.
    val terminalOwner = if (slot == LensSlot.POPUP && manifest.slot != LensSlot.POPUP) "$id/popup" else id

    // Badges belong to the side: a side lens's popup is dropped when it closes, which would take its badge away with it.
    val ownsBadges = slot != LensSlot.POPUP || manifest.slot == LensSlot.POPUP
    val number = ++generation
    val processes = LensProcesses(files.home, execEnvironment)
    val timers = AtomicInteger()

    // Logged once each, since a lens that runs a program on every render would otherwise write the same line several times a second.
    val refusedCommands = HashSet<String>()

    // The ttys of the terminals its tree holds, by id: a command's parameter may name one of these devices and no other.
    // Written from the terminal host's callback as well as this runtime's thread.
    val ttys = ConcurrentHashMap<String, String>()

    // The timers of this version, cancelled with its engine: a timer holds the version it was set by, and a long one left running would keep its engine, icons and processes long after it was replaced.
    val timerScope = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]))

    fun stopEngine() {
      timerScope.cancel()
      engine.close()
    }

    // Kept per version rather than in the flow, since a version that fails to load must not show its count while the one before keeps running.
    @Volatile var dockBadge = 0

    // A change to any file of the lens loads it again, so the icons it read stay right for as long as it is loaded, without a look at the file on every render.
    private val icons = HashMap<String, String>()

    // Names that did not read, kept up to a bound: a lens naming a new missing icon on every render would otherwise grow this without end.
    private val missingIcons = HashSet<String>()

    fun svg(name: String): String? {
      icons[name]?.let { return it }
      if (name in missingIcons) return null
      val text = svgs.read(folder, name)
      if (text != null) icons[name] = text else if (missingIcons.size < MAX_MISSING_ICONS) missingIcons += name
      return text
    }
  }

  fun start() {
    scope.launch {
      // The shared flow sends a state only when it changed, so nothing is compared here; with no lens loaded, the state is only kept for the next one to load.
      states.conflate().collect { state ->
        latestState = state
        firstState.complete(Unit)
        loaded?.let { send(it, """{"state":${state.json}}""") }
      }
    }
    shown?.let { flow ->
      scope.launch {
        flow.distinctUntilChanged().collect { now ->
          isShown = now
          val current = loaded
          // Allowed before the lens hears "shown", where a side lens starts what it shows, such as a viewer without a time limit.
          if (now) current?.processes?.allowUnlimited()
          current?.let { send(it, event(if (now) "shown" else "hidden")) }
          if (now) deliverOpen()
          if (now) {
            leaving = null
            checkGuarded()
          } else if (current != null && current.manifest.side?.background != true) {
            leaving = current
            current.processes.stopUnlimited()
            leaveWhenIdle()
          }
        }
      }
    }
    selected?.let { selections ->
      scope.launch {
        selections.distinctUntilChanged().collect { id ->
          wanted = id
          // A popup opened again after a failed load is tried again, since opening it is the user asking for it.
          failed = null
          checkGuarded()
        }
      }
    }
    scope.launch {
      // A state from a flow that is not a StateFlow comes through conflate's own coroutine, queued after this one; without the wait the lens would first draw the placeholder.
      withTimeoutOrNull(SETTLE_MILLIS) { firstState.await() }
      checkGuarded()
      for (change in changes) {
        // Editors write a file more than once on a save, so changes that arrive together are handled once.
        delay(SETTLE_MILLIS)
        if (listAgain.get()) checkGuarded() else guarded { checkWatched() }
      }
    }
  }

  private fun requestCheck() {
    listAgain.set(true)
    changes.trySend(Unit)
  }

  private fun checkGuarded() {
    // Cleared before the listing, so that a change made while it runs lists again.
    listAgain.set(false)
    guarded {
      // Watched before the check reads the files: a save made while the lens loads would otherwise land before its folder is watched and be missed.
      watcher.watch(foldersToWatch())
      lensWatcher.watch(loaded?.watched?.keys?.toSet().orEmpty())
      check()
      lensWatcher.watch(loaded?.watched?.keys?.toSet().orEmpty())
    }
    checks++
    guarded { afterCheck() }
  }

  private fun checkWatched() {
    // Watched before the signatures are compared, for the same reason as in checkGuarded.
    val added = lensWatcher.watch(loaded?.watched?.keys?.toSet().orEmpty())
    // Only the folders that changed: a lens may watch eight busy ones, such as the repositories agents work in, and a write in one would otherwise list and stat the entries of all.
    // And those watched only now, whose signature was taken when the lens asked: a write since then came before the watch and was reported by nothing.
    val changed = changedFolders.toSet().also(changedFolders::removeAll) + added
    loaded?.let { compareWatched(it, changed.ifEmpty { null }) }
    afterCheck()
  }

  // An exception here would end the loop, and with it every later reload, without a word.
  private inline fun guarded(body: () -> Unit) {
    try {
      body()
    } catch (e: Exception) {
      mutablePanel.value = panel(loaded?.manifest?.name ?: "Lenses", mutablePanel.value?.tree, "Nikol could not run the lens: $e")
    }
  }

  fun click(id: String) {
    scope.launch { loaded?.let { sendInput(it, event("click", "id" to JsonPrimitive(id))) } }
  }

  /** Sends the "menu" event for [item] of the menu of the button [id]. */
  fun menu(id: String, item: String) {
    scope.launch { loaded?.let { sendInput(it, event("menu", "id" to JsonPrimitive(id), "item" to JsonPrimitive(item))) } }
  }

  val input = LensInput(::select, ::slide, ::reorder)

  /** For a popup or the footer, which have no room to drag a column in. */
  val inputWithoutReorder = input.withoutReorder()

  /** Sends the "reorder" event: the column [id] was dragged to sit right before the column [before], or to the end without one. */
  fun reorder(id: String, before: String?) {
    scope.launch { loaded?.let { sendInput(it, event("reorder", "id" to JsonPrimitive(id), "before" to (before?.let(::JsonPrimitive) ?: JsonNull))) } }
  }

  fun select(id: String, item: String) {
    scope.launch { loaded?.let { sendInput(it, event("select", "id" to JsonPrimitive(id), "item" to JsonPrimitive(item))) } }
  }

  fun slide(id: String, value: Int) {
    val first = synchronized(pendingSlides) { pendingSlides.isEmpty().also { pendingSlides[id] = value } }
    if (!first) return
    scope.launch {
      val waiting = synchronized(pendingSlides) { pendingSlides.toList().also { pendingSlides.clear() } }
      for ((slider, at) in waiting) loaded?.let { sendInput(it, event("change", "id" to JsonPrimitive(slider), "value" to JsonPrimitive(at))) }
    }
  }

  /**
   * Sends a text field's text as the "submit" event. Ended [byUser], with Return or by leaving it, and still in the tree shown,
   * the lens may answer as it answers a click, such as by renaming; a field the lens took away was not ended by the user.
   */
  fun submit(id: String, text: String, byUser: Boolean) {
    scope.launch {
      val target = loaded ?: return@launch
      val message = event("submit", "id" to JsonPrimitive(id), "text" to JsonPrimitive(text))
      if (byUser && shownField == id) sendInput(target, message) else send(target, message)
    }
  }

  /** Sends a popup's text field's text as the "change" event; changes that wait are merged into the last, since only the text now matters. */
  fun change(id: String, text: String) {
    if (pendingChange.getAndSet(id to text) != null) return
    scope.launch {
      val (field, typed) = pendingChange.getAndSet(null) ?: return@launch
      loaded?.let { sendInput(it, event("change", "id" to JsonPrimitive(field), "text" to JsonPrimitive(typed))) }
    }
  }

  fun cancel(id: String) {
    scope.launch { loaded?.let { sendInput(it, event("cancel", "id" to JsonPrimitive(id))) } }
  }

  /** Hands a side lens the props it was shown with; they reach it as an "open" event once it is loaded and shown. */
  fun open(propsJson: String) {
    val props = Json.parseToJsonElement(propsJson) as? JsonObject ?: return
    scope.launch {
      pendingOpen = props
      deliverOpen()
    }
  }

  private fun deliverOpen() {
    val current = loaded ?: return
    val props = pendingOpen?.takeIf { isShown } ?: return
    pendingOpen = null
    send(current, event("open", "props" to props))
  }

  private fun sendInput(target: Loaded, message: String) {
    handlingInput = true
    noticeShown = false
    askedOnce.clear()
    try {
      send(target, message)
    } finally {
      handlingInput = false
    }
  }

  // Keys are never merged as states are, since three presses of a key mean three moves.
  fun key(key: JsonObject) {
    // A lens that stopped answering would otherwise keep every key pressed at it.
    if (pendingKeys.incrementAndGet() > MAX_PENDING_KEYS) {
      pendingKeys.decrementAndGet()
      return
    }
    scope.launch {
      pendingKeys.decrementAndGet()
      loaded?.let { sendInput(it, eventJson("key", key)) }
    }
  }

  internal fun awaitQueued() {
    runBlocking { scope.launch { }.join() }
  }

  override fun close() {
    watcher.close()
    lensWatcher.close()
    changes.close()
    scope.launch {
      loaded?.let { current ->
        // A side lens whose folder left the listing is closed rather than unloaded, and its terminals would otherwise run on with nothing to show them.
        terminals?.retain(current.terminalOwner, emptySet())
        current.processes.close()
        current.stopEngine()
      }
      loaded = null
    }.invokeOnCompletion { scope.cancel() }
    thread.shutdown()
  }

  private class Found(val id: String, val folder: Path, val manifest: LensManifest, val stamp: Long)

  private fun check() {
    val listed = listLenses()
    // A side lens's popup has no button of its own: its button shows the side.
    mutablePopupLenses.value = listed.filter { it.manifest.popup != null }
      .map { ListedLens(it.id, it.manifest.name, it.manifest.button.takeIf { _ -> it.manifest.slot == LensSlot.POPUP }) }
    mutableSideLenses.value = listed.filter { it.manifest.slot == LensSlot.SIDE }.map { ListedLens(it.id, it.manifest.name, it.manifest.button, it.manifest.side) }
    val found = when (slot) {
      LensSlot.POPUP -> wanted?.let { id -> listed.firstOrNull { it.id == id && it.manifest.popup != null } }
      LensSlot.SIDE -> only?.let { id -> listed.firstOrNull { it.id == id && it.manifest.slot == LensSlot.SIDE } }
        ?.takeIf { it.manifest.side?.background == true || isShown || leaving != null }
      LensSlot.RIGHT, LensSlot.FOOTER, LensSlot.SIDEBAR, LensSlot.HEADER -> listed.firstOrNull { it.manifest.slot == slot }
    }?.let { Found(it.id, it.folder, it.manifest, stampOf(it.folder)) }?.let { if (failedOwn == it.folder to it.stamp) bundledOwn() ?: it else it }
    if (slot == LensSlot.SIDEBAR) mutablePresent.value = found != null
    val current = loaded
    if (found == null) {
      if (current != null) unload(current)
      wanted?.let { id ->
        if (mutablePanel.value?.id != id || mutablePanel.value?.error == null) {
          shownId = id
          shownPopup = LensPopup()
          mutablePanel.value = panel(id, null, "there is no enabled popup lens in a folder named $id")
        }
      }
      return
    }
    if (current == null || found.folder != current.folder || found.stamp != current.stamp) {
      if (current == null && failed == (found.folder to found.stamp)) return
      load(found)
      return
    }
    compareWatched(current)
  }

  /** Compares every watched folder, or with [only] those of them. */
  private fun compareWatched(current: Loaded, only: Set<Path>? = null) {
    for ((folder, signature) in current.watched.toList()) {
      if (only != null && folder !in only) continue
      val now = files.signature(folder)
      if (now != signature) {
        current.watched[folder] = now
        send(current, event("folder", "path" to JsonPrimitive(folder.toString())))
      }
    }
  }

  // The lenses folder, or its parent until it exists; every folder of every lens, since a lens imports its own files; and the folders the lens asked for.
  // Nikol's own lens of this slot, which stands in for the user's when theirs fails: only the sidebar and the header, without which the window would lose its workspaces or its buttons.
  private fun bundledOwnFolder(): Path? =
    bundledDir?.takeIf { slot == LensSlot.SIDEBAR || slot == LensSlot.HEADER }?.resolve(slot.id)?.let { runCatching { it.toRealPath() }.getOrNull() }

  private fun bundledOwn(): Found? {
    val folder = bundledOwnFolder() ?: return null
    val manifest = manifestOf(folder)?.takeIf { it.enabled && it.slot == slot } ?: return null
    return Found(slot.id, folder, manifest, stampOf(folder))
  }

  // Not when nikol's own lens is the one failing, which would only load it again and again.
  private fun fallBack(folder: Path, stamp: Long, reason: String): Boolean {
    val own = bundledOwnFolder() ?: return false
    if (folder == own) return false
    failedOwn = folder to stamp
    if (slot == LensSlot.SIDEBAR) fallbackNotice = "Your sidebar lens failed, so Nikol shows its own: $reason"
    return true
  }

  private fun foldersToWatch(): Set<Path> = buildSet {
    add(if (lensesDir.isDirectory()) lensesDir else lensesDir.parent)
    lensFolders().forEach { (_, folder) -> addAll(foldersIn(folder)) }
  }

  private fun foldersIn(folder: Path): List<Path> = try {
    Files.walk(folder, MAX_LENS_DEPTH).use { paths -> paths.filter { it.isDirectory() }.limit(MAX_LENS_FOLDERS).toList() }
  } catch (e: IOException) {
    listOf(folder)
  }

  // Any file of the lens changing, an imported one included, makes it load again.
  private fun stampOf(folder: Path): Long = try {
    Files.walk(folder, MAX_LENS_DEPTH).use { paths ->
      paths.filter { it.isRegularFile() }.limit(MAX_LENS_FILES).mapToLong { 31L * it.hashCode() + Files.getLastModifiedTime(it).toMillis() }.sum()
    }
  } catch (e: IOException) {
    0
  }

  // Sorted by the names in the lenses folder, then resolved: a lens linked in as a whole folder, as from a dotfiles repository,
  // would otherwise be walked and watched through the link, which reports no change made inside its target.
  // The name in the lenses folder is the lens's id, which a link's target would not keep.
  private fun lensFolders(): List<Pair<String, Path>> {
    val own = foldersOf(lensesDir)
    val names = own.map { it.first }.toSet()
    return own + bundledDir?.let(::foldersOf).orEmpty().filter { it.first !in names }
  }

  private fun foldersOf(dir: Path): List<Pair<String, Path>> = try {
    Files.list(dir).use { entries -> entries.filter { it.isDirectory() }.sorted().toList() }
      .map { folder -> folder.name to runCatching { folder.toRealPath() }.getOrDefault(folder) }
  } catch (e: IOException) {
    emptyList()
  }

  private class Listed(val id: String, val folder: Path, val manifest: LensManifest)

  private fun listLenses(): List<Listed> {
    listings++
    val folders = lensFolders()
    val listedFolders = folders.mapTo(HashSet()) { it.second }
    manifests.keys.retainAll(listedFolders)
    // The loaded lens may be nikol's own sidebar standing in for the user's, which the listing leaves out.
    svgs.retainFolders(listedFolders + listOfNotNull(loaded?.folder))
    return folders.mapNotNull { (id, folder) ->
      val manifest = manifestOf(folder)
      manifest?.takeIf { it.enabled }?.let { Listed(id, folder, it.copy(button = it.button?.withSvg { name -> buttonSvg(folder, name) })) }
    }
  }

  private fun manifestOf(folder: Path): LensManifest? {
    val manifestFile = folder.resolve("manifest.json")
    return try {
      val attributes = Files.readAttributes(manifestFile, BasicFileAttributes::class.java)
      if (!attributes.isRegularFile) return null
      manifests[folder]?.takeIf { it.modified == attributes.lastModifiedTime() && it.size == attributes.size() }?.let { return it.manifest }
      val text = readAtMost(manifestFile, MAX_MANIFEST_BYTES)
      if (text == null) {
        if (oversizedManifests.add(folder)) log("${folder.name}: manifest.json is larger than ${MAX_MANIFEST_BYTES / 1024} KiB, so the lens is not loaded")
      } else {
        oversizedManifests.remove(folder)
      }
      text?.let { lensManifest(it, folder.name) }.also { manifests[folder] = ReadManifest(attributes.lastModifiedTime(), attributes.size(), it) }
    } catch (e: IOException) {
      null
    }
  }

  // check() lists the lenses again on every change, so a missing icon is logged once rather than on each listing.
  private fun buttonSvg(folder: Path, name: String): String? {
    val text = svgs.read(folder, name)
    val key = folder to name
    if (text != null) unreadButtonIcons -= key else if (unreadButtonIcons.add(key)) log("${folder.name}: cannot read the button icon \"${visibleText(name).take(80)}\" in the lens's folder")
    return text
  }

  private fun load(found: Found) {
    val (folder, manifest, stamp) = Triple(found.folder, found.manifest, found.stamp)
    mutableBadge.value = false
    // Another lens's tree must not show under this one's name while this one loads.
    if (loaded?.folder != folder) {
      shownId = found.id
      shownPopup = manifest.popup
      shownButton = manifest.button
      // The sidebar and the header keep what they showed until the next lens draws, since an empty column or bar would flash between the user's lens and nikol's own.
      mutablePanel.value = when (slot) {
        LensSlot.POPUP, LensSlot.FOOTER -> panel(manifest.name, null, null)
        LensSlot.SIDEBAR, LensSlot.HEADER -> mutablePanel.value
        else -> mutablePanel.value?.takeIf { it.id == found.id }
      }
    }
    loadAttempts++
    val source = script(folder, folder.resolve(manifest.main))
      ?: return startFailed(found, "could not read ${manifest.main}: it must be a file in the lens's folder of at most ${MAX_SCRIPT_BYTES / 1024 / 1024} MiB")
    val previous = loaded
    lateinit var next: Loaded
    val engine = try {
      engines.create(Host { next }, limits, bundled = isShipped(folder, manifest.main, source), ownServer = ownServer(found.id, manifest)) { scope.launch { serverEnded(next) } }
    } catch (e: Exception) {
      return startFailed(found, "could not start the engine: $e")
    }
    next = Loaded(found.id, folder, manifest, stamp, engine)
    val base = folder.resolve(manifest.main).parent.normalize()
    val imported = { name: String -> script(folder, base.resolve(name)) }
    when (val result = engine.load(source, imported)) {
      is LensResult.Failed -> if (result.serverEnded) serverEnded(next) else loadFailed(previous, next, result.message)
      is LensResult.Reply -> loaded(previous, next)
    }
  }

  // Another lens that held the slot ends here, as it does when this one fails in its own code (loadFailed): left loaded, the popup opened before
  // would keep its timers and draw its next render under this one's name. This lens's last version stays, and in the sidebar and the header
  // whatever was loaded does, the user's other lens or Nikol's own: without one the window would lose its workspaces or its buttons.
  private fun startFailed(found: Found, message: String) {
    if (slot != LensSlot.SIDEBAR && slot != LensSlot.HEADER) loaded?.takeIf { it.folder != found.folder }?.let(::unload)
    failed = found.folder to found.stamp
    mutablePanel.value = panel(found.manifest.name, mutablePanel.value?.tree, message)
  }

  // Keyed by the permissions too: after an edit that takes one away, the version that had it must not share a server with the one that does not.
  // The permissions are written as JSON so that no program or argument can make two different sets read the same.
  private fun ownServer(id: String, manifest: LensManifest): String? = manifest.permissions.takeIf { it.declared }?.let { permissions ->
    val commands = JsonObject(
      permissions.commands.mapValues { (_, command) ->
        JsonArray(
          listOf(
            JsonPrimitive(command.program),
            command.args?.let { args -> JsonArray(args.map(::JsonPrimitive)) } ?: JsonPrimitive(ANY_ARGS),
            command.directory?.let(::JsonPrimitive) ?: JsonNull,
          ),
        )
      },
    )
    "$id\u0000$commands\u0000${permissions.webview}\u0000${permissions.directory}"
  }

  private fun loadFailed(previous: Loaded?, next: Loaded, message: String) {
    val (folder, stamp) = next.folder to next.stamp
    next.processes.close()
    next.stopEngine()
    // A failed reload keeps the old version running, so a save in the middle of an edit does not take the panel away.
    val keepsPrevious = previous != null && previous.folder == folder
    val fellBack = !keepsPrevious && fallBack(folder, stamp, message)
    if (keepsPrevious) {
      previous.stamp = stamp
    } else if (fellBack && previous != null && previous.folder == bundledOwnFolder()) {
      // nikol's own lens stays while the user's is still broken.
    } else {
      previous?.let(::unload)
      loaded = null
      failed = folder to stamp
    }
    mutablePanel.value = panel(next.manifest.name, mutablePanel.value?.tree, message)
    if (fellBack && loaded == null) bundledOwn()?.let(::load)
  }

  private fun loaded(previous: Loaded?, next: Loaded) {
    previous?.processes?.close()
    previous?.stopEngine()
    // A lens loaded again starts over, so it is given new terminals and hears their ttys rather than finding old ones it knows nothing of.
    terminals?.retain(next.terminalOwner, emptySet())
    // Another lens taking the slot, such as the next popup, leaves the previous one's terminals with nothing to show them.
    if (previous != null && previous.terminalOwner != next.terminalOwner) terminals?.retain(previous.terminalOwner, emptySet())
    // The tree still shown may be of a version or a lens whose manifest allowed a page or a terminal this one's does not, and a reply that
    // draws nothing new, or fails, would keep it on screen.
    mutablePanel.value?.tree?.let { if (permitted(next.manifest.permissions, LensTree.Shown(it)) is LensTree.Invalid) mutablePanel.value = panel(next.manifest.name, null, null) }
    loaded = next
    failed = null
    shownField = null
    if (next.folder != bundledOwnFolder()) {
      failedOwn = null
      fallbackNotice = null
    }
    mutableLayout.value = next.manifest.sidebarLayout?.let { LensLayout(it, visibleText(next.manifest.name)) }
    mutableDockBadge.value = next.dockBadge
    send(next, """{"start":true,"state":$lastState}""", limits.loadMillis)
    if (isShown) send(next, event("shown"))
    deliverOpen()
  }

  // Resolved after links, as the files a lens reads are, so that a link in the lens's folder cannot lead out of it; only a regular file, since opening a FIFO would stop this runtime's thread and every later load of its slot.
  private fun script(folder: Path, file: Path): String? = try {
    file.toRealPath().takeIf { it.startsWith(folder) && it.isRegularFile() }?.let { readAtMost(it, MAX_SCRIPT_BYTES) }
  } catch (_: IOException) {
    null
  }

  private fun leaveWhenIdle() {
    val target = leaving ?: return
    if (loaded !== target) {
      leaving = null
      return
    }
    if (!target.processes.isIdle) return
    leaving = null
    unload(target)
  }

  private fun keepTerminals(target: Loaded, tree: LensTree) {
    val ids = when (tree) {
      is LensTree.Shown -> terminalIds(tree.node)
      LensTree.Hidden -> emptySet()
      else -> return
    }
    target.ttys.keys.retainAll(ids)
    terminals?.retain(target.terminalOwner, ids) { id, tty ->
      target.ttys[id] = tty
      scope.launch { if (loaded === target) send(target, event("terminal", "id" to JsonPrimitive(id), "tty" to JsonPrimitive(tty))) }
    }
  }

  // The lens did not fail: the lens server it ran in ended, maybe for another lens's sake. It loads again at once, rather than once its files change as a lens that failed does,
  // and a user's sidebar does not give way to Nikol's own. Its programs and terminals end, as on any load: the lens starts over and knows none of them.
  // Both a call that fails and the engine's own notice may bring it here for the same lens; doing it twice changes nothing.
  private fun serverEnded(target: Loaded) {
    target.processes.close()
    target.stopEngine()
    if (loaded === target) {
      terminals?.retain(target.terminalOwner, emptySet())
      loaded = null
      failed = null
    }
    requestCheck()
  }

  // Nikol's own lens as the app ships it: the bundled folder can be written by anything with the user's rights, a lens server taken over included,
  // and only what the app itself ships may run in the app when the server cannot be used. The folder alone would let code written there into the app.
  private fun isShipped(folder: Path, main: String, source: String): Boolean {
    val id = folder.fileName?.toString() ?: return false
    val expected = bundledDir?.resolve(id)?.let { runCatching { it.toRealPath() }.getOrNull() } ?: return false
    return folder == expected && source == shippedLensFile(id, main)
  }

  private fun unload(current: Loaded) {
    terminals?.retain(current.terminalOwner, emptySet())
    current.processes.close()
    current.stopEngine()
    loaded = null
    failed = null
    mutablePanel.value = null
    mutableBadge.value = false
    mutableDockBadge.value = 0
    mutableLayout.value = null
    shownField = null
  }

  private fun send(target: Loaded, message: String, millis: Long? = null) {
    if (loaded !== target || target.engine.isStopped) return
    val name = target.manifest.name
    when (val result = target.engine.dispatch(if (target.again) lensAgain(message) else message, millis)) {
      is LensResult.Reply -> {
        val drawn = lensTree(result.json, slot = slot, svg = target::svg)
        val allowed = permitted(target.manifest.permissions, drawn)
        val tree = fieldsAllowed(allowed).also { keepTerminals(target, it) }
        target.again = tree is LensTree.Invalid
        mutablePanel.value = when (tree) {
          LensTree.Hidden -> panel(name, null, null)
          // Through panel, which adds the notice that Nikol's own sidebar stands in for the user's: a copy without an error would drop it.
          LensTree.Unchanged -> mutablePanel.value?.let { panel(name, it.tree, null) }
          is LensTree.Shown -> panel(name, tree.node, null)
          // The tree shown before may hold a page or a terminal of a version whose manifest allowed it, such as before an edit took the permission away.
          is LensTree.Invalid -> panel(name, mutablePanel.value?.tree?.takeIf { allowed === drawn }, tree.message)
        }
      }
      is LensResult.Failed -> {
        if (result.serverEnded) return serverEnded(target)
        target.again = true
        mutablePanel.value = panel(name, mutablePanel.value?.tree, result.message)
        // A stopped engine stays loaded, so the lens is tried again only when its files change.
        if (result.stopped) {
          target.processes.close()
          target.stopEngine()
          mutableDockBadge.value = 0
          if (fallBack(target.folder, target.stamp, result.message)) requestCheck()
        }
      }
    }
  }

  // A terminal runs programs, and a web page can carry what the lens read to any host: a lens taken over must not get either without its manifest naming it.
  private fun permitted(permissions: LensPermissions, tree: LensTree): LensTree {
    val node = (tree as? LensTree.Shown)?.node ?: return tree
    if (permissions.commands.isNotEmpty() && permissions.webview) return tree
    val parts = gatedParts(node)
    if (permissions.commands.isEmpty() && GatedPart.TERMINAL in parts) return LensTree.Invalid("ui.terminal shows only for a lens whose manifest names commands in \"permissions.exec\"")
    if (!permissions.webview && GatedPart.WEBVIEW in parts) return LensTree.Invalid("ui.webview shows only for a lens whose manifest has \"permissions.webview\": true")
    return tree
  }

  // A field takes the keyboard from the terminal as it shows, so a new one shows only when the user asked for it, not from a timer while the user types into a shell.
  // A popup has the keyboard from the moment the user opens it, so its field may show at any time.
  private fun fieldsAllowed(tree: LensTree): LensTree {
    if (slot == LensSlot.POPUP) return tree
    val node = when (tree) {
      is LensTree.Shown -> tree.node
      LensTree.Hidden -> null
      else -> return tree
    }
    val field = node?.let(::textFieldIds)?.firstOrNull()
    if (field != null && !handlingInput && field != shownField) return LensTree.Invalid("a text field shows only in answer to the user's click, menu or key")
    shownField = field
    return tree
  }

  // The manifest's name and error texts come from the lens or its files, so they are shown only after invisible formatting is removed.
  private fun panel(name: String, tree: LensNode?, error: String?): LensPanel {
    if (error != null && error != mutablePanel.value?.error) log("$name: $error")
    return LensPanel(visibleText(name), tree, (error ?: fallbackNotice)?.let(::visibleText), shownId, shownPopup, shownButton)
  }

  private fun event(name: String, vararg payload: Pair<String, JsonElement>): String = lensEvent(name, *payload)

  private fun eventJson(name: String, payload: JsonObject): String = lensEvent(name, payload)

  private inner class Host(private val target: () -> Loaded) : LensHost {
    override fun readTextFile(path: String): String? = files.read(path)

    override fun listFolder(path: String): String? = files.list(path)

    override fun home(): String = files.home.toString()

    override fun place(): String = slot.id

    override fun readData(path: String): String? = data?.read(target().id, path)

    override fun writeData(path: String, text: String): Boolean = data?.write(target().id, path, text) ?: false

    override fun watchFolder(path: String) {
      val folder = files.resolve(path)?.takeIf { it.isDirectory() } ?: return
      val watched = target().watched
      if (folder !in watched && watched.size < MAX_WATCHED) {
        watched[folder] = files.signature(folder)
        changes.trySend(Unit)
      }
    }

    // A folder removed since it was watched no longer resolves, and is the first a lens lets go, a worktree that is gone for one:
    // then every watched folder that is gone goes, so that none of them keeps one of the lens's eight.
    override fun unwatchFolder(path: String) {
      val watched = target().watched
      val folder = files.resolve(path)
      val removed = if (folder != null) watched.remove(folder) != null else watched.keys.removeAll { !it.isDirectory() }
      if (removed) changes.trySend(Unit)
    }

    override fun timerAfter(millis: Long, id: String) {
      val owner = target()
      // A lens that sets timers in a loop would otherwise keep one waiting coroutine for each, without end.
      if (owner.timers.incrementAndGet() > MAX_TIMERS) {
        owner.timers.decrementAndGet()
        return
      }
      owner.timerScope.launch {
        delay(millis.coerceAtLeast(MIN_TIMER_MILLIS))
        owner.timers.decrementAndGet()
        if (loaded === owner) send(owner, event("timer", "id" to JsonPrimitive(id)))
      }
    }

    override fun log(line: String) {
      this@LensRuntime.log("${target().manifest.name}: console: $line")
    }

    override fun exec(argsJson: String) {
      val owner = target()
      val fields = Json.parseToJsonElement(argsJson).jsonObject
      val command = (fields["command"] as? JsonPrimitive)?.contentOrNull ?: return
      val id = (fields["id"] as? JsonPrimitive)?.contentOrNull.orEmpty()
      val input = (fields["input"] as? JsonPrimitive)?.booleanOrNull == true
      val call = execCall(owner.manifest.permissions, command, fields["params"])
      val onDone = { result: JsonObject ->
        scope.launch {
          if (loaded === owner) send(owner, eventJson("exec", JsonObject(result + call)))
          leaveWhenIdle()
        }
        Unit
      }
      val refused = { reason: String ->
        val line = "\"${visibleText(command).take(MAX_COMMAND_NAME)}\" $reason"
        if (owner.refusedCommands.size < MAX_LOGGED_REFUSALS && owner.refusedCommands.add(line)) {
          this@LensRuntime.log("${owner.manifest.name}: exec: $line, so Nikol did not run it")
        }
      }
      val ttys = owner.ttys.values.toSet()
      when (val run = commandRun(owner.manifest.permissions, fields, ttys)) {
        is CommandRun.Refused -> {
          refused(run.reason)
          owner.processes.refuse(id, run.error, onDone)
        }
        is CommandRun.Run -> {
          val passed = PassedValues(passedTexts(owner.manifest.permissions, command, fields["params"]), ttys) { reason -> scope.launch { refused(reason) } }
          owner.processes.start(id, run.program, run.args, (fields["timeout"] as? JsonPrimitive)?.longOrNull, input, run.directory, passed, onDone)
        }
      }
    }

    override fun writeExec(id: String, text: String) {
      target().processes.write(id, text)
    }

    override fun stopExec(id: String) {
      target().processes.stop(id)
    }

    override fun run(name: String, argsJson: String) {
      // A lens in another slot closing the popup would take it from under the user.
      if (name == CLOSE_POPUP && slot != LensSlot.POPUP) return
      if (name == SHOW_SIDE) {
        showSideOf(target(), argsJson)
        return
      }
      if (name == HIDE_SIDE) {
        hideSideOf(target())
        return
      }
      if (name == SHOW_NOTICE) {
        showNoticeOf(target(), argsJson)
        return
      }
      if (name == BUTTON_BADGE || name == DOCK_BADGE) return badge(name, argsJson)
      if (name in OPENS_IN_FOLDER && !mayOpenFolder(target(), name, argsJson)) return
      if (handlingInput) runAsUser(name, argsJson) else runCommand(name, argsJson)
    }

    private fun badge(name: String, argsJson: String) {
      val owner = target()
      if (!owner.ownsBadges) return
      if (name == BUTTON_BADGE) {
        mutableBadge.value = (Json.parseToJsonElement(argsJson) as? JsonObject)?.get("on")?.let { (it as? JsonPrimitive)?.booleanOrNull } == true
        return
      }
      owner.dockBadge = dockBadgeCount(argsJson)
      if (loaded === owner) mutableDockBadge.value = owner.dockBadge
    }

    private fun runAsUser(name: String, argsJson: String) {
      val owner = target()
      if (!firstOfInput(owner, name)) return
      runUserCommand(name, argsJson, shownName(owner))
    }
  }

  // A shell runs what the folder it starts in holds, such as a repository's fsmonitor program when its prompt shows git's status, and a lens can write folders of its own.
  // So only a lens that says so in its manifest names the folder, which also gives it a lens server of its own, out of reach of one taken over through another lens.
  private fun mayOpenFolder(owner: Loaded, name: String, argsJson: String): Boolean {
    val names = try {
      (Json.parseToJsonElement(argsJson) as? JsonObject)?.containsKey(DIRECTORY) == true
    } catch (e: IllegalArgumentException) {
      false
    }
    if (!names) return true
    val refusal = when {
      !owner.manifest.permissions.directory -> "$name: a folder is opened only for a lens with \"permissions.directory\": true in manifest.json"
      !handlingInput -> "$name: a folder is opened only while the lens handles a click or a key"
      else -> return true
    }
    if (owner.refusedCommands.size < MAX_LOGGED_REFUSALS && owner.refusedCommands.add(refusal)) log("${shownName(owner)}: $refusal, so Nikol did not open it")
    return false
  }

  // One agent for each click or key, whichever command starts it, since a lens that loops would start one per pass; and one mark, since each writes a file on the UI thread.
  private fun firstOfInput(owner: Loaded, name: String): Boolean {
    val limit = ONCE_PER_INPUT[name] ?: return true
    if (askedOnce.add(limit)) return true
    log("${shownName(owner)}: $name: $limit for each click or key")
    return false
  }

  private fun showSideOf(owner: Loaded, argsJson: String) {
    val name = owner.manifest.name
    if (owner.manifest.slot != LensSlot.SIDE) return log("$name: $SHOW_SIDE: only a side lens has a side to show")
    if (!handlingInput) return log("$name: $SHOW_SIDE runs only while the lens handles a click or a key")
    val props = (Json.parseToJsonElement(argsJson) as? JsonObject)?.get("props") ?: JsonObject(emptyMap())
    if (props !is JsonObject) return log("$name: $SHOW_SIDE: props must be an object")
    val text = props.toString()
    if (text.length > MAX_SIDE_PROPS_CHARS) return log("$name: $SHOW_SIDE: props are longer than $MAX_SIDE_PROPS_CHARS characters")
    showSide(owner.id, text)
  }

  // Only while the lens handles what the user did, as for showing: a timer or a new state hiding the side would take it from under a user reading it.
  private fun hideSideOf(owner: Loaded) {
    val name = owner.manifest.name
    if (owner.manifest.slot != LensSlot.SIDE) return log("$name: $HIDE_SIDE: only a side lens has a side to hide")
    if (!handlingInput) return log("$name: $HIDE_SIDE runs only while the lens handles a click or a key")
    hideSide(owner.id)
  }

  private fun shownName(owner: Loaded): String = visibleText(owner.manifest.name).ifBlank { owner.id }.take(MAX_NOTICE_CHARS)

  private fun showNoticeOf(owner: Loaded, argsJson: String) {
    val name = owner.manifest.name
    if (!handlingInput) return log("$name: $SHOW_NOTICE runs only while the lens handles a click or a key")
    if (noticeShown) return log("$name: $SHOW_NOTICE shows one notice for each click or key")
    val text = ((Json.parseToJsonElement(argsJson) as? JsonObject)?.get("text") as? JsonPrimitive)?.contentOrNull.orEmpty()
    // Cut before cleaning, so that a text of megabytes is not scanned whole; the slack leaves room for the invisible characters cleaning removes.
    val shown = visibleText(text.take(MAX_NOTICE_CHARS * 4)).trim().take(MAX_NOTICE_CHARS)
    if (shown.isEmpty()) return
    noticeShown = true
    showNotice(shownName(owner), shown)
  }

  private companion object {
    const val SETTLE_MILLIS = 100L
    const val MAX_LENS_DEPTH = 4
    const val MAX_LENS_FOLDERS = 32L
    const val MAX_LENS_FILES = 500L
    const val MIN_TIMER_MILLIS = 125L
    const val MAX_WATCHED = 8
    const val MAX_TIMERS = 64
    const val MAX_PENDING_KEYS = 64
    const val CLOSE_POPUP = "lens.popup.close"
    const val BUTTON_BADGE = "lens.button.badge"
    const val DOCK_BADGE = "lens.dock.badge"
    const val SHOW_SIDE = "lens.side.show"
    const val HIDE_SIDE = "lens.side.hide"
    const val SHOW_NOTICE = "lens.notice.show"

    /** The commands that take the folder a shell starts in as "directory". */
    val OPENS_IN_FOLDER = setOf("tab.create", "workspace.create")
    const val DIRECTORY = "directory"
    const val MAX_LOGGED_REFUSALS = 32
    const val MAX_NOTICE_CHARS = 200
    const val MAX_SIDE_PROPS_CHARS = 16 * 1024
    const val MAX_MISSING_ICONS = 64

    fun dockBadgeCount(argsJson: String): Int =
      ((Json.parseToJsonElement(argsJson) as? JsonObject)?.get("count") as? JsonPrimitive)?.longOrNull?.coerceIn(0, MAX_DOCK_BADGE_COUNT.toLong())?.toInt() ?: 0
  }
}
