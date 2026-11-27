package io.github.mataku.nikol.mod

import io.github.mataku.nikol.terminal.visibleText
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
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.Executors
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.name
import kotlin.io.path.readText

/** [error] shows under the tree only while there is a tree: opening the panel for an error would resize the terminal under the user. */
data class ModPanel(val name: String, val tree: ModNode?, val error: String?) {
  val isShown: Boolean get() = tree != null
}

/**
 * Runs the first enabled mod in [modsDir] whose slot is `right`, and publishes what it draws as [panel].
 * Everything runs on one thread of its own, so the engine never sees two calls at once.
 */
class ModRuntime(
  private val modsDir: Path,
  private val files: ModFiles,
  private val states: Flow<ModState>,
  /** Gets the name and the JSON arguments of a command the mod asks for; which commands a mod may run is the app's decision. */
  private val runCommand: (name: String, argsJson: String) -> Unit,
  private val limits: ModLimits = ModLimits(),
  private val log: (String) -> Unit = System.err::println,
) : AutoCloseable {
  @Volatile internal var loadAttempts = 0
    private set

  internal val watchedFolders: Set<Path> get() = watcher.folders

  private val thread = Executors.newSingleThreadExecutor { Thread(it, "nikol-mods").apply { isDaemon = true } }
  private val scope = CoroutineScope(SupervisorJob() + thread.asCoroutineDispatcher())
  private val changes = Channel<Unit>(Channel.CONFLATED)
  private val watcher = FolderWatcher { changes.trySend(Unit) }
  private val mutablePanel = MutableStateFlow<ModPanel?>(null)
  val panel: StateFlow<ModPanel?> = mutablePanel.asStateFlow()

  private var loaded: Loaded? = null

  // The folder and file times of a mod that failed to load, so that it is tried again only once its files change.
  private var failed: Pair<Path, Long>? = null
  // Until nikol's state arrives, a mod still gets one of the documented shape, so that it never has to guard against `{}`.
  private var lastState: String = modStateJson(ModState(emptyList(), focused = true))
  private var generation = 0

  private inner class Loaded(val folder: Path, val manifest: ModManifest, val source: String, var stamp: Long, val engine: QuickJsEngine) {
    val watched = linkedMapOf<Path, Long>()
    val number = ++generation
  }

  fun start() {
    scope.launch {
      states.distinctUntilChanged().conflate().collect { state ->
        lastState = modStateJson(state)
        loaded?.let { send(it, """{"state":$lastState}""") }
      }
    }
    changes.trySend(Unit)
    scope.launch {
      for (change in changes) {
        // Editors write a file more than once on a save, so changes that arrive together are handled once.
        delay(SETTLE_MILLIS)
        // An exception here would end the loop, and with it every later reload, without a word.
        try {
          check()
          watcher.watch(foldersToWatch())
        } catch (e: Exception) {
          mutablePanel.value = panel(loaded?.manifest?.name ?: "Mods", mutablePanel.value?.tree, "nikol could not run the mod: $e")
        }
      }
    }
  }

  fun click(id: String) {
    scope.launch { loaded?.let { send(it, event("click", id)) } }
  }

  override fun close() {
    watcher.close()
    changes.close()
    scope.launch {
      loaded?.engine?.close()
      loaded = null
    }.invokeOnCompletion { scope.cancel() }
    thread.shutdown()
  }

  private fun check() {
    val found = findMod()
    val current = loaded
    if (found == null) {
      if (current != null) unload(current)
      return
    }
    if (current == null || found.first != current.folder || found.third != current.stamp) {
      if (current == null && failed == (found.first to found.third)) return
      load(found.first, found.second, found.third)
      return
    }
    for ((folder, signature) in current.watched.toList()) {
      val now = files.signature(folder)
      if (now != signature) {
        current.watched[folder] = now
        send(current, event("folder", folder.toString()))
      }
    }
  }

  // The mods folder, or its parent until it exists; every folder of every mod, since a mod imports its own files; and the folders the mod asked for.
  private fun foldersToWatch(): Set<Path> = buildSet {
    add(if (modsDir.isDirectory()) modsDir else modsDir.parent)
    modFolders().forEach { addAll(foldersIn(it)) }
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
  private fun modFolders(): List<Path> = try {
    Files.list(modsDir).use { entries -> entries.filter { it.isDirectory() }.sorted().toList() }
      .map { folder -> runCatching { folder.toRealPath() }.getOrDefault(folder) }
  } catch (e: IOException) {
    emptyList()
  }

  private fun findMod(): Triple<Path, ModManifest, Long>? {
    for (folder in modFolders()) {
      val manifestFile = folder.resolve("manifest.json")
      if (!manifestFile.isRegularFile()) continue
      val manifest = try {
        modManifest(manifestFile.readText(), folder.name)
      } catch (e: IOException) {
        null
      } ?: continue
      if (!manifest.enabled || manifest.slot != "right") continue
      return Triple(folder, manifest, stampOf(folder))
    }
    return null
  }

  private fun load(folder: Path, manifest: ModManifest, stamp: Long, keepTree: Boolean = true) {
    loadAttempts++
    val source = try {
      folder.resolve(manifest.main).readText()
    } catch (e: IOException) {
      failed = folder to stamp
      mutablePanel.value = panel(manifest.name, mutablePanel.value?.tree, "could not read ${manifest.main}: ${e.message}")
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
    next = Loaded(folder, manifest, source, stamp, engine)
    val base = folder.resolve(manifest.main).parent.normalize()
    val imported = { name: String ->
      base.resolve(name).normalize().takeIf { it.startsWith(folder) && it.isRegularFile() }?.let { runCatching { it.readText() }.getOrNull() }
    }
    when (val result = engine.load(source, imported)) {
      is ModResult.Failed -> {
        engine.close()
        // A failed reload keeps the old version running, so a save in the middle of an edit does not take the panel away.
        if (previous != null && previous.folder == folder) {
          previous.stamp = stamp
        } else {
          previous?.let(::unload)
          loaded = null
          failed = folder to stamp
        }
        mutablePanel.value = panel(manifest.name, if (keepTree) mutablePanel.value?.tree else null, result.message)
      }
      is ModResult.Reply -> {
        previous?.engine?.close()
        loaded = next
        failed = null
        send(next, """{"start":true,"state":$lastState}""", limits.loadMillis)
      }
    }
  }

  private fun unload(current: Loaded) {
    current.engine.close()
    loaded = null
    mutablePanel.value = null
  }

  private fun send(target: Loaded, message: String, millis: Long? = null) {
    if (loaded !== target || target.engine.isStopped) return
    val name = target.manifest.name
    when (val result = target.engine.dispatch(message, millis)) {
      is ModResult.Reply -> mutablePanel.value = when (val tree = modTree(result.json)) {
        ModTree.Hidden -> panel(name, null, null)
        ModTree.Unchanged -> mutablePanel.value?.copy(error = null)
        is ModTree.Shown -> panel(name, tree.node, null)
        is ModTree.Invalid -> panel(name, mutablePanel.value?.tree, tree.message)
      }
      is ModResult.Failed -> {
        mutablePanel.value = panel(name, mutablePanel.value?.tree, result.message)
        // A stopped engine stays loaded, so the mod is tried again only when its files change.
        if (result.stopped) target.engine.close()
      }
    }
  }

  // The manifest's name and error texts come from the mod or its files, so they are shown only after invisible formatting is removed.
  private fun panel(name: String, tree: ModNode?, error: String?): ModPanel {
    if (error != null && error != mutablePanel.value?.error) log("$name: $error")
    return ModPanel(visibleText(name), tree, error?.let(::visibleText))
  }

  private fun event(name: String, id: String): String =
    """{"event":{"name":"$name","payload":${JsonObject(mapOf(if (name == "folder") "path" to JsonPrimitive(id) else "id" to JsonPrimitive(id)))}}}"""

  private inner class Host(private val target: () -> Loaded) : ModHost {
    override fun readTextFile(path: String): String? = files.read(path)

    override fun listFolder(path: String): String? = files.list(path)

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
      scope.launch {
        delay(millis.coerceAtLeast(MIN_TIMER_MILLIS))
        if (loaded === owner) send(owner, event("timer", id))
      }
    }

    override fun log(line: String) {
      this@ModRuntime.log("${target().manifest.name}: console: $line")
    }

    override fun run(name: String, argsJson: String) {
      runCommand(name, argsJson)
    }
  }

  private companion object {
    const val SETTLE_MILLIS = 100L
    const val MAX_MOD_DEPTH = 4
    const val MAX_MOD_FOLDERS = 32L
    const val MAX_MOD_FILES = 500L
    const val MIN_TIMER_MILLIS = 125L
    const val MAX_WATCHED = 8
  }
}
