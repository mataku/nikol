package io.github.mataku.nikol.mod

import io.github.mataku.nikol.files.FolderWatcher
import io.github.mataku.nikol.ui.ModInput
import io.github.mataku.nikol.files.readAtMost
import io.github.mataku.nikol.terminal.visibleText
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
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.name

/** The sidebar layout a mod's manifest asks for, and the mod's name, which the settings show beside the layout they no longer decide. */
data class ModLayout(val layout: String, val modName: String)

data class ListedMod(val id: String, val name: String, val button: ModButton? = null, val side: ModSide? = null)

/** Everything runs on one thread of its own, so the engine never sees two calls at once. */
class ModRuntime(
  private val modsDir: Path,
  private val files: ModFiles,
  private val states: Flow<ModState>,
  /** Gets the name and the JSON arguments of a command the mod asks for; which commands a mod may run is the app's decision. */
  private val runCommand: (name: String, argsJson: String) -> Unit,
  private val limits: ModLimits = ModLimits(),
  private val log: (String) -> Unit = System.err::println,
  private val slot: ModSlot = ModSlot.RIGHT,
  private val selected: Flow<String?>? = null,
  private val execEnvironment: () -> Map<String, String> = { System.getenv() },
  /** Mods shipped with nikol, each used only when the mods folder has no folder of the same name, enabled or not. */
  private val bundledDir: Path? = null,
  private val only: String? = null,
  private val data: ModData? = null,
  private val shown: Flow<Boolean>? = null,
  private val terminals: TerminalHost? = null,
  /** Gets a side mod's own id and the props it showed its side with, already checked; the app shows the side and hands the props back through [open]. */
  private val showSide: (id: String, propsJson: String) -> Unit = { _, _ -> },
  /** Gets the mod's name and the text of a notice it shows, both already made safe to show. */
  private val showNotice: (name: String, text: String) -> Unit = { _, _ -> },
  /** Gets, in place of [runCommand], a command the mod asks for while it handles a click, a menu item or a key, with the mod's name made safe to show; the app may let only these close, rename or resume an agent. */
  private val runUserCommand: (name: String, argsJson: String, mod: String) -> Unit = { name, args, _ -> runCommand(name, args) },
) : AutoCloseable {
  @Volatile internal var loadAttempts = 0
    private set
  @Volatile internal var checks = 0
    private set

  internal val watchedFolders: Set<Path> get() = watcher.folders

  private val thread = Executors.newSingleThreadExecutor { Thread(it, "nikol-mods").apply { isDaemon = true } }
  private val scope = CoroutineScope(SupervisorJob() + thread.asCoroutineDispatcher())
  private val changes = Channel<Unit>(Channel.CONFLATED)
  private val watcher = FolderWatcher { changes.trySend(Unit) }
  private val mutablePanel = MutableStateFlow<ModPanel?>(null)
  val panel: StateFlow<ModPanel?> = mutablePanel.asStateFlow()
  private val mutablePopupMods = MutableStateFlow<List<ListedMod>>(emptyList())

  val popupMods: StateFlow<List<ListedMod>> = mutablePopupMods.asStateFlow()
  private val mutableSideMods = MutableStateFlow<List<ListedMod>>(emptyList())

  val sideMods: StateFlow<List<ListedMod>> = mutableSideMods.asStateFlow()
  private val mutableBadge = MutableStateFlow(false)

  val badge: StateFlow<Boolean> = mutableBadge.asStateFlow()
  private val mutableDockBadge = MutableStateFlow(0)

  val dockBadge: StateFlow<Int> = mutableDockBadge.asStateFlow()
  private val mutablePresent = MutableStateFlow(true)

  /** Whether an enabled mod holds the slot; the window leaves the sidebar's column out while none does. */
  val present: StateFlow<Boolean> = mutablePresent.asStateFlow()
  private val mutableLayout = MutableStateFlow<ModLayout?>(null)

  /** The sidebar layout the running mod's manifest asks for, or null to follow the settings. */
  val layout: StateFlow<ModLayout?> = mutableLayout.asStateFlow()

  // The user's sidebar mod that failed to load or was stopped, by folder and file times: nikol's own sidebar shows in its place until its files change.
  private var failedSidebar: Pair<Path, Long>? = null

  // Shown under nikol's own sidebar while it stands in for the user's, so that the user learns why theirs is gone.
  private var fallbackNotice: String? = null

  private var wanted: String? = null
  private var isShown = false

  // Set only while a click, a menu item or a key is dispatched, so that a mod can show its side only as the answer to something the user did.
  private var handlingInput = false

  /** The id of the text field in the tree shown, which a tree may keep while it answers anything else. */
  private var shownField: String? = null
  private val pendingChange = AtomicReference<Pair<String, String>?>(null)
  // By slider, so that a value left waiting on one is not lost when another moves before it is sent; a tree holds a bounded number of sliders.
  private val pendingSlides = LinkedHashMap<String, Int>()

  // One notice per click or key: a mod looping over notice.show in one event would otherwise queue a state change for each call.
  private var noticeShown = false
  private var resumeAsked = false

  // The props a side was last shown with, kept until the side is loaded and shown, and then sent once as an "open" event.
  private var pendingOpen: JsonObject? = null

  // A side mod without background that was hidden, kept loaded until the programs it started on hiding end, such as shutting down a device.
  private var leaving: Loaded? = null
  private val pendingKeys = AtomicInteger()
  private var shownId = ""
  private var shownPopup: ModPopup? = null
  private var shownButton: ModButton? = null

  private var loaded: Loaded? = null
  private val svgs = ModSvgFiles()
  private val unreadButtonIcons = mutableSetOf<Pair<Path, String>>()
  private val oversizedManifests = mutableSetOf<Path>()

  private class ReadManifest(val modified: FileTime, val size: Long, val manifest: ModManifest?)

  // check() lists the mods on every change of any watched folder, a mod's own included, so a manifest is parsed again only when its file changed.
  private val manifests = HashMap<Path, ReadManifest>()

  // The folder and file times of a mod that failed to load, so that it is tried again only once its files change.
  private var failed: Pair<Path, Long>? = null
  // Until nikol's state arrives, a mod still gets one of the documented shape, so that it never has to guard against `{}`.
  private var lastState: String = modStateJson(ModState(emptyList(), focused = true))
  private val firstState = CompletableDeferred<Unit>()
  private var generation = 0

  private inner class Loaded(val id: String, val folder: Path, val manifest: ModManifest, val source: String, var stamp: Long, val engine: QuickJsEngine) {
    val watched = linkedMapOf<Path, Long>()

    // A side mod's popup runs beside its side as another copy of the same code; under the same name, each tree it drew would end the other's terminals.
    // The `/` cannot be in a folder name, so no other mod's folder can take the popup's name.
    val terminalOwner = if (slot == ModSlot.POPUP && manifest.slot != ModSlot.POPUP) "$id/popup" else id

    // Badges belong to the side: a side mod's popup is dropped when it closes, which would take its badge away with it.
    val ownsBadges = slot != ModSlot.POPUP || manifest.slot == ModSlot.POPUP
    val number = ++generation
    val processes = ModProcesses(files.home, execEnvironment)
    val timers = AtomicInteger()

    // The timers of this version, cancelled with its engine: a timer holds the version it was set by, and a long one left running would keep its source, icons and processes long after it was replaced.
    val timerScope = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]))

    fun stopEngine() {
      timerScope.cancel()
      engine.close()
    }

    // Kept per version rather than in the flow, since a version that fails to load must not show its count while the one before keeps running.
    @Volatile var dockBadge = 0

    // A change to any file of the mod loads it again, so the icons it read stay right for as long as it is loaded, without a look at the file on every render.
    private val icons = HashMap<String, String?>()

    fun svg(name: String): String? = if (name in icons) icons[name] else svgs.read(folder, name).also { icons[name] = it }
  }

  fun start() {
    scope.launch {
      states.distinctUntilChanged().conflate().collect { state ->
        lastState = modStateJson(state)
        firstState.complete(Unit)
        loaded?.let { send(it, """{"state":$lastState}""") }
      }
    }
    shown?.let { flow ->
      scope.launch {
        flow.distinctUntilChanged().collect { now ->
          isShown = now
          val current = loaded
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
      // A state from a flow that is not a StateFlow comes through conflate's own coroutine, queued after this one; without the wait the mod would first draw the placeholder.
      withTimeoutOrNull(SETTLE_MILLIS) { firstState.await() }
      checkGuarded()
      for (change in changes) {
        // Editors write a file more than once on a save, so changes that arrive together are handled once.
        delay(SETTLE_MILLIS)
        checkGuarded()
      }
    }
  }

  // An exception here would end the loop, and with it every later reload, without a word.
  private fun checkGuarded() {
    try {
      check()
      watcher.watch(foldersToWatch())
    } catch (e: Exception) {
      mutablePanel.value = panel(loaded?.manifest?.name ?: "Mods", mutablePanel.value?.tree, "nikol could not run the mod: $e")
    }
    checks++
  }

  fun click(id: String) {
    scope.launch { loaded?.let { sendInput(it, event("click", "id" to JsonPrimitive(id))) } }
  }

  /** Sends the "menu" event for [item] of the menu of the button [id]. */
  fun menu(id: String, item: String) {
    scope.launch { loaded?.let { sendInput(it, event("menu", "id" to JsonPrimitive(id), "item" to JsonPrimitive(item))) } }
  }

  val input = ModInput(::select, ::slide)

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
   * the mod may answer as it answers a click, such as by renaming; a field the mod took away was not ended by the user.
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

  /** Hands a side mod the props it was shown with; they reach it as an "open" event once it is loaded and shown. */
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
    resumeAsked = false
    try {
      send(target, message)
    } finally {
      handlingInput = false
    }
  }

  // Keys are never merged as states are, since three presses of a key mean three moves.
  fun key(key: JsonObject) {
    // A mod that stopped answering would otherwise keep every key pressed at it.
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
    changes.close()
    scope.launch {
      loaded?.processes?.close()
      loaded?.stopEngine()
      loaded = null
    }.invokeOnCompletion { scope.cancel() }
    thread.shutdown()
  }

  private class Found(val id: String, val folder: Path, val manifest: ModManifest, val stamp: Long)

  private fun check() {
    val listed = listMods()
    // A side mod's popup has no button of its own: its button shows the side.
    mutablePopupMods.value = listed.filter { it.manifest.popup != null }
      .map { ListedMod(it.id, it.manifest.name, it.manifest.button.takeIf { _ -> it.manifest.slot == ModSlot.POPUP }) }
    mutableSideMods.value = listed.filter { it.manifest.slot == ModSlot.SIDE }.map { ListedMod(it.id, it.manifest.name, it.manifest.button, it.manifest.side) }
    val found = when (slot) {
      ModSlot.POPUP -> wanted?.let { id -> listed.firstOrNull { it.id == id && it.manifest.popup != null } }
      ModSlot.SIDE -> only?.let { id -> listed.firstOrNull { it.id == id && it.manifest.slot == ModSlot.SIDE } }
        ?.takeIf { it.manifest.side?.background == true || isShown || leaving != null }
      ModSlot.RIGHT, ModSlot.FOOTER, ModSlot.SIDEBAR -> listed.firstOrNull { it.manifest.slot == slot }
    }?.let { Found(it.id, it.folder, it.manifest, stampOf(it.folder)) }?.let { if (failedSidebar == it.folder to it.stamp) bundledSidebar() ?: it else it }
    if (slot == ModSlot.SIDEBAR) mutablePresent.value = found != null
    val current = loaded
    if (found == null) {
      if (current != null) unload(current)
      wanted?.let { id ->
        if (mutablePanel.value?.id != id || mutablePanel.value?.error == null) {
          shownId = id
          shownPopup = ModPopup()
          mutablePanel.value = panel(id, null, "there is no enabled popup mod in a folder named $id")
        }
      }
      return
    }
    if (current == null || found.folder != current.folder || found.stamp != current.stamp) {
      if (current == null && failed == (found.folder to found.stamp)) return
      load(found)
      return
    }
    for ((folder, signature) in current.watched.toList()) {
      val now = files.signature(folder)
      if (now != signature) {
        current.watched[folder] = now
        send(current, event("folder", "path" to JsonPrimitive(folder.toString())))
      }
    }
  }

  // The mods folder, or its parent until it exists; every folder of every mod, since a mod imports its own files; and the folders the mod asked for.
  private fun bundledSidebarFolder(): Path? = bundledDir?.resolve(ModSlot.SIDEBAR.id)?.let { runCatching { it.toRealPath() }.getOrNull() }

  private fun bundledSidebar(): Found? {
    val folder = bundledSidebarFolder() ?: return null
    val manifest = manifestOf(folder)?.takeIf { it.enabled && it.slot == ModSlot.SIDEBAR } ?: return null
    return Found(ModSlot.SIDEBAR.id, folder, manifest, stampOf(folder))
  }

  // Not when nikol's own sidebar is the one failing, which would only load it again and again.
  private fun fallBack(folder: Path, stamp: Long, reason: String): Boolean {
    if (slot != ModSlot.SIDEBAR || folder == bundledSidebarFolder()) return false
    failedSidebar = folder to stamp
    fallbackNotice = "Your sidebar mod failed, so nikol shows its own: $reason"
    return true
  }

  private fun foldersToWatch(): Set<Path> = buildSet {
    add(if (modsDir.isDirectory()) modsDir else modsDir.parent)
    modFolders().forEach { (_, folder) -> addAll(foldersIn(folder)) }
    loaded?.watched?.keys?.let(::addAll)
  }

  private fun foldersIn(folder: Path): List<Path> = try {
    Files.walk(folder, MAX_MOD_DEPTH).use { paths -> paths.filter { it.isDirectory() }.limit(MAX_MOD_FOLDERS).toList() }
  } catch (e: IOException) {
    listOf(folder)
  }

  // Any file of the mod changing, an imported one included, makes it load again.
  private fun stampOf(folder: Path): Long = try {
    Files.walk(folder, MAX_MOD_DEPTH).use { paths ->
      paths.filter { it.isRegularFile() }.limit(MAX_MOD_FILES).mapToLong { 31L * it.hashCode() + Files.getLastModifiedTime(it).toMillis() }.sum()
    }
  } catch (e: IOException) {
    0
  }

  // Sorted by the names in the mods folder, then resolved: a mod linked in as a whole folder, as from a dotfiles repository,
  // would otherwise be walked and watched through the link, which reports no change made inside its target.
  // The name in the mods folder is the mod's id, which a link's target would not keep.
  private fun modFolders(): List<Pair<String, Path>> {
    val own = foldersOf(modsDir)
    val names = own.map { it.first }.toSet()
    return own + bundledDir?.let(::foldersOf).orEmpty().filter { it.first !in names }
  }

  private fun foldersOf(dir: Path): List<Pair<String, Path>> = try {
    Files.list(dir).use { entries -> entries.filter { it.isDirectory() }.sorted().toList() }
      .map { folder -> folder.name to runCatching { folder.toRealPath() }.getOrDefault(folder) }
  } catch (e: IOException) {
    emptyList()
  }

  private class Listed(val id: String, val folder: Path, val manifest: ModManifest)

  private fun listMods(): List<Listed> {
    val folders = modFolders()
    manifests.keys.retainAll(folders.mapTo(HashSet()) { it.second })
    return folders.mapNotNull { (id, folder) ->
      val manifest = manifestOf(folder)
      manifest?.takeIf { it.enabled }?.let { Listed(id, folder, it.copy(button = it.button?.withSvg { name -> buttonSvg(folder, name) })) }
    }
  }

  private fun manifestOf(folder: Path): ModManifest? {
    val manifestFile = folder.resolve("manifest.json")
    return try {
      val attributes = Files.readAttributes(manifestFile, BasicFileAttributes::class.java)
      if (!attributes.isRegularFile) return null
      manifests[folder]?.takeIf { it.modified == attributes.lastModifiedTime() && it.size == attributes.size() }?.let { return it.manifest }
      val text = readAtMost(manifestFile, MAX_MANIFEST_BYTES)
      if (text == null) {
        if (oversizedManifests.add(folder)) log("${folder.name}: manifest.json is larger than ${MAX_MANIFEST_BYTES / 1024} KiB, so the mod is not loaded")
      } else {
        oversizedManifests.remove(folder)
      }
      text?.let { modManifest(it, folder.name) }.also { manifests[folder] = ReadManifest(attributes.lastModifiedTime(), attributes.size(), it) }
    } catch (e: IOException) {
      null
    }
  }

  // check() lists the mods again on every change, so a missing icon is logged once rather than on each listing.
  private fun buttonSvg(folder: Path, name: String): String? {
    val text = svgs.read(folder, name)
    val key = folder to name
    if (text != null) unreadButtonIcons -= key else if (unreadButtonIcons.add(key)) log("${folder.name}: cannot read the button icon \"${visibleText(name).take(80)}\" in the mod's folder")
    return text
  }

  private fun load(found: Found) {
    val (folder, manifest, stamp) = Triple(found.folder, found.manifest, found.stamp)
    mutableBadge.value = false
    // Another mod's tree must not show under this one's name while this one loads.
    if (loaded?.folder != folder) {
      shownId = found.id
      shownPopup = manifest.popup
      shownButton = manifest.button
      // The sidebar keeps what it showed until the next mod draws, since an empty column would flash between the user's sidebar and nikol's own.
      mutablePanel.value = when (slot) {
        ModSlot.POPUP, ModSlot.FOOTER -> panel(manifest.name, null, null)
        ModSlot.SIDEBAR -> mutablePanel.value
        else -> mutablePanel.value?.takeIf { it.id == found.id }
      }
    }
    loadAttempts++
    val source = script(folder, folder.resolve(manifest.main)) ?: run {
      failed = folder to stamp
      mutablePanel.value = panel(manifest.name, mutablePanel.value?.tree, "could not read ${manifest.main}: it must be a file in the mod's folder of at most ${MAX_SCRIPT_BYTES / 1024 / 1024} MiB")
      return
    }
    val previous = loaded
    lateinit var next: Loaded
    val engine = try {
      QuickJsEngine(Host { next }, limits)
    } catch (e: Exception) {
      failed = folder to stamp
      mutablePanel.value = panel(manifest.name, mutablePanel.value?.tree, "could not start the engine: $e")
      return
    }
    next = Loaded(found.id, folder, manifest, source, stamp, engine)
    val base = folder.resolve(manifest.main).parent.normalize()
    val imported = { name: String -> script(folder, base.resolve(name)) }
    when (val result = engine.load(source, imported)) {
      is ModResult.Failed -> loadFailed(previous, next, result.message)
      is ModResult.Reply -> loaded(previous, next)
    }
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
    } else if (fellBack && previous != null && previous.folder == bundledSidebarFolder()) {
      // nikol's own sidebar stays while the user's is still broken.
    } else {
      previous?.let(::unload)
      loaded = null
      failed = folder to stamp
    }
    mutablePanel.value = panel(next.manifest.name, mutablePanel.value?.tree, message)
    if (fellBack && loaded == null) bundledSidebar()?.let(::load)
  }

  private fun loaded(previous: Loaded?, next: Loaded) {
    previous?.processes?.close()
    previous?.stopEngine()
    // A mod loaded again starts over, so it is given new terminals and hears their ttys rather than finding old ones it knows nothing of.
    terminals?.retain(next.terminalOwner, emptySet())
    // Another mod taking the slot, such as the next popup, leaves the previous one's terminals with nothing to show them.
    if (previous != null && previous.terminalOwner != next.terminalOwner) terminals?.retain(previous.terminalOwner, emptySet())
    loaded = next
    failed = null
    shownField = null
    if (slot == ModSlot.SIDEBAR && next.folder != bundledSidebarFolder()) {
      failedSidebar = null
      fallbackNotice = null
    }
    mutableLayout.value = next.manifest.sidebarLayout?.let { ModLayout(it, visibleText(next.manifest.name)) }
    mutableDockBadge.value = next.dockBadge
    send(next, """{"start":true,"state":$lastState}""", limits.loadMillis)
    if (isShown) send(next, event("shown"))
    deliverOpen()
  }

  // Resolved after links, as the files a mod reads are, so that a link in the mod's folder cannot lead out of it; only a regular file, since opening a FIFO would stop this runtime's thread and every later load of its slot.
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

  private fun keepTerminals(target: Loaded, tree: ModTree) {
    val ids = when (tree) {
      is ModTree.Shown -> terminalIds(tree.node)
      ModTree.Hidden -> emptySet()
      else -> return
    }
    terminals?.retain(target.terminalOwner, ids) { id, tty ->
      scope.launch { if (loaded === target) send(target, event("terminal", "id" to JsonPrimitive(id), "tty" to JsonPrimitive(tty))) }
    }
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
    when (val result = target.engine.dispatch(message, millis)) {
      is ModResult.Reply -> mutablePanel.value = when (val tree = fieldsAllowed(modTree(result.json, slot = slot, svg = target::svg)).also { keepTerminals(target, it) }) {
        ModTree.Hidden -> panel(name, null, null)
        ModTree.Unchanged -> mutablePanel.value?.copy(error = null)
        is ModTree.Shown -> panel(name, tree.node, null)
        is ModTree.Invalid -> panel(name, mutablePanel.value?.tree, tree.message)
      }
      is ModResult.Failed -> {
        mutablePanel.value = panel(name, mutablePanel.value?.tree, result.message)
        // A stopped engine stays loaded, so the mod is tried again only when its files change.
        if (result.stopped) {
          target.processes.close()
          target.stopEngine()
          mutableDockBadge.value = 0
          if (fallBack(target.folder, target.stamp, result.message)) changes.trySend(Unit)
        }
      }
    }
  }

  // A field takes the keyboard from the terminal as it shows, so a new one shows only when the user asked for it, not from a timer while the user types into a shell.
  // A popup has the keyboard from the moment the user opens it, so its field may show at any time.
  private fun fieldsAllowed(tree: ModTree): ModTree {
    if (slot == ModSlot.POPUP) return tree
    val node = when (tree) {
      is ModTree.Shown -> tree.node
      ModTree.Hidden -> null
      else -> return tree
    }
    val field = node?.let(::textFieldIds)?.firstOrNull()
    if (field != null && !handlingInput && field != shownField) return ModTree.Invalid("a text field shows only in answer to the user's click, menu or key")
    shownField = field
    return tree
  }

  // The manifest's name and error texts come from the mod or its files, so they are shown only after invisible formatting is removed.
  private fun panel(name: String, tree: ModNode?, error: String?): ModPanel {
    if (error != null && error != mutablePanel.value?.error) log("$name: $error")
    return ModPanel(visibleText(name), tree, (error ?: fallbackNotice)?.let(::visibleText), shownId, shownPopup, shownButton)
  }

  private fun event(name: String, vararg payload: Pair<String, JsonElement>): String = modEvent(name, *payload)

  private fun eventJson(name: String, payload: JsonObject): String = modEvent(name, payload)

  private inner class Host(private val target: () -> Loaded) : ModHost {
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

    override fun timerAfter(millis: Long, id: String) {
      val owner = target()
      // A mod that sets timers in a loop would otherwise keep one waiting coroutine for each, without end.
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
      this@ModRuntime.log("${target().manifest.name}: console: $line")
    }

    override fun exec(argsJson: String) {
      val owner = target()
      val fields = Json.parseToJsonElement(argsJson).jsonObject
      val program = (fields["program"] as? JsonPrimitive)?.contentOrNull ?: return
      val args = (fields["args"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
      val id = (fields["id"] as? JsonPrimitive)?.contentOrNull.orEmpty()
      val input = (fields["input"] as? JsonPrimitive)?.booleanOrNull == true
      owner.processes.start(id, program, args, (fields["timeout"] as? JsonPrimitive)?.longOrNull, input) { result ->
        scope.launch {
          if (loaded === owner) send(owner, eventJson("exec", result))
          leaveWhenIdle()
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
      // A mod in another slot closing the popup would take it from under the user.
      if (name == CLOSE_POPUP && slot != ModSlot.POPUP) return
      if (name == SHOW_SIDE) {
        showSideOf(target(), argsJson)
        return
      }
      if (name == SHOW_NOTICE) {
        showNoticeOf(target(), argsJson)
        return
      }
      if ((name == BUTTON_BADGE || name == DOCK_BADGE) && !target().ownsBadges) return
      if (name == BUTTON_BADGE) {
        mutableBadge.value = (Json.parseToJsonElement(argsJson) as? JsonObject)?.get("on")?.let { (it as? JsonPrimitive)?.booleanOrNull } == true
        return
      }
      if (name == DOCK_BADGE) {
        val owner = target()
        owner.dockBadge = dockBadgeCount(argsJson)
        if (loaded === owner) mutableDockBadge.value = owner.dockBadge
        return
      }
      if (handlingInput) runAsUser(name, argsJson) else runCommand(name, argsJson)
    }

    private fun runAsUser(name: String, argsJson: String) {
      val owner = target()
      if (name == RESUME_AGENT && !firstResume(owner)) return
      runUserCommand(name, argsJson, shownName(owner))
    }
  }

  // One resume for each click or key, since each starts a coding agent, and a mod that loops would start one per pass.
  private fun firstResume(owner: Loaded): Boolean {
    if (resumeAsked) {
      log("${shownName(owner)}: $RESUME_AGENT resumes one session for each click or key")
      return false
    }
    resumeAsked = true
    return true
  }

  private fun showSideOf(owner: Loaded, argsJson: String) {
    val name = owner.manifest.name
    if (owner.manifest.slot != ModSlot.SIDE) return log("$name: $SHOW_SIDE: only a side mod has a side to show")
    if (!handlingInput) return log("$name: $SHOW_SIDE runs only while the mod handles a click or a key")
    val props = (Json.parseToJsonElement(argsJson) as? JsonObject)?.get("props") ?: JsonObject(emptyMap())
    if (props !is JsonObject) return log("$name: $SHOW_SIDE: props must be an object")
    val text = props.toString()
    if (text.length > MAX_SIDE_PROPS_CHARS) return log("$name: $SHOW_SIDE: props are longer than $MAX_SIDE_PROPS_CHARS characters")
    showSide(owner.id, text)
  }

  private fun shownName(owner: Loaded): String = visibleText(owner.manifest.name).ifBlank { owner.id }.take(MAX_NOTICE_CHARS)

  private fun showNoticeOf(owner: Loaded, argsJson: String) {
    val name = owner.manifest.name
    if (!handlingInput) return log("$name: $SHOW_NOTICE runs only while the mod handles a click or a key")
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
    const val MAX_MOD_DEPTH = 4
    const val MAX_MOD_FOLDERS = 32L
    const val MAX_MOD_FILES = 500L
    const val MIN_TIMER_MILLIS = 125L
    const val MAX_WATCHED = 8
    const val MAX_TIMERS = 64
    const val MAX_PENDING_KEYS = 64
    const val CLOSE_POPUP = "mod.popup.close"
    const val BUTTON_BADGE = "mod.button.badge"
    const val DOCK_BADGE = "mod.dock.badge"
    const val SHOW_SIDE = "mod.side.show"
    const val SHOW_NOTICE = "mod.notice.show"
    const val RESUME_AGENT = "agent.resume"
    const val MAX_NOTICE_CHARS = 200
    const val MAX_SIDE_PROPS_CHARS = 16 * 1024

    fun dockBadgeCount(argsJson: String): Int =
      ((Json.parseToJsonElement(argsJson) as? JsonObject)?.get("count") as? JsonPrimitive)?.longOrNull?.coerceIn(0, MAX_DOCK_BADGE_COUNT.toLong())?.toInt() ?: 0
  }
}
