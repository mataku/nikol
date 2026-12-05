package io.github.mataku.nikol.mod

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch

data class SideModView(val id: String, val name: String, val button: ModButton?, val width: Int, val panel: ModPanel?, val badge: Boolean)

class SideMods(private val listed: StateFlow<List<ListedMod>>, private val newRuntime: (String) -> ModRuntime) : AutoCloseable {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private val runtimes = LinkedHashMap<String, ModRuntime>()

  // Props for a mod whose runtime has not started yet, as when a mod just added opens its side from its popup before the listing reaches here.
  private val waitingOpens = HashMap<String, WaitingOpen>()

  // Cancelling the scope does not stop a collector that already holds a listing and waits for the lock, so the lock's holders check this instead.
  private var closed = false
  private val running = MutableStateFlow<List<Pair<ListedMod, ModRuntime>>>(emptyList())
  private val mutableViews = MutableStateFlow<List<SideModView>>(emptyList())
  val views: StateFlow<List<SideModView>> = mutableViews.asStateFlow()
  private val mutableDockBadges = MutableStateFlow<List<Int>>(emptyList())
  val dockBadges: StateFlow<List<Int>> = mutableDockBadges.asStateFlow()
  init {
    scope.launch {
      // The latest listing is read under the lock rather than the one received, which may have waited for the lock and predate an open made meanwhile.
      listed.collect {
        synchronized(runtimes) {
          if (closed) return@synchronized
          val mods = listed.value
          val ids = mods.map { it.id }.toSet()
          (runtimes.keys - ids).forEach { id -> runtimes.remove(id)?.close() }
          // Only a listing set after the open drops props when it lacks their mod, since the one current at the open does not hold a mod just added.
          // Compared by identity, since the flow keeps each listing as the same instance.
          waitingOpens.entries.removeAll { (id, waiting) -> id !in ids && mods !== waiting.listing }
          mods.forEach { mod ->
            if (mod.id !in runtimes) {
              runtimes[mod.id] = newRuntime(mod.id).apply {
                start()
                waitingOpens.remove(mod.id)?.let { open(it.propsJson) }
              }
            }
          }
          running.value = mods.map { it to runtimes.getValue(it.id) }
        }
      }
    }
    scope.launch {
      @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
      running.flatMapLatest { pairs ->
        if (pairs.isEmpty()) {
          flowOf(emptyList())
        } else {
          combine(pairs.map { (mod, runtime) -> combine(runtime.panel, runtime.badge) { panel, badge -> view(mod, panel, badge) } }) { it.toList() }
        }
      }.distinctUntilChanged().collect { mutableViews.value = it }
    }
    scope.launch {
      @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
      running.flatMapLatest { pairs ->
        if (pairs.isEmpty()) flowOf(emptyList()) else combine(pairs.map { (_, runtime) -> runtime.dockBadge }) { it.toList() }
      }.collect { mutableDockBadges.value = it }
    }
  }

  private fun view(mod: ListedMod, panel: ModPanel?, badge: Boolean) =
    SideModView(mod.id, mod.name, mod.button, mod.side?.width ?: ModSide().width, panel, badge)

  /** Hands the side mod [id] the props its popup showed it with. */
  fun open(id: String, propsJson: String) {
    val runtime = synchronized(runtimes) { runtimes[id].also { if (it == null) waitingOpens[id] = WaitingOpen(propsJson, listed.value) } }
    runtime?.open(propsJson)
  }

  fun click(id: String, button: String) {
    synchronized(runtimes) { runtimes[id] }?.click(button)
  }

  fun menu(id: String, button: String, item: String) {
    synchronized(runtimes) { runtimes[id] }?.menu(button, item)
  }

  fun select(id: String, part: String, item: String) {
    synchronized(runtimes) { runtimes[id] }?.select(part, item)
  }

  fun slide(id: String, slider: String, value: Int) {
    synchronized(runtimes) { runtimes[id] }?.slide(slider, value)
  }

  /** [listing] is the listing at the time of the open; only a later one without the mod drops the props. */
  private class WaitingOpen(val propsJson: String, val listing: List<ListedMod>)

  override fun close() {
    scope.cancel()
    synchronized(runtimes) {
      closed = true
      runtimes.values.forEach { it.close() }
      runtimes.clear()
    }
  }
}
