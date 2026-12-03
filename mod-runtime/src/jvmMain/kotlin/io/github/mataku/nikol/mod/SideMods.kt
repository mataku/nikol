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
  private val waitingOpens = HashMap<String, String>()
  private val running = MutableStateFlow<List<Pair<ListedMod, ModRuntime>>>(emptyList())
  private val mutableViews = MutableStateFlow<List<SideModView>>(emptyList())
  val views: StateFlow<List<SideModView>> = mutableViews.asStateFlow()
  private val mutableDockBadges = MutableStateFlow<List<Int>>(emptyList())
  val dockBadges: StateFlow<List<Int>> = mutableDockBadges.asStateFlow()
  init {
    scope.launch {
      listed.collect { mods ->
        synchronized(runtimes) {
          val ids = mods.map { it.id }.toSet()
          (runtimes.keys - ids).forEach { id -> runtimes.remove(id)?.close() }
          waitingOpens.keys.retainAll(ids)
          mods.forEach { mod ->
            if (mod.id !in runtimes) {
              runtimes[mod.id] = newRuntime(mod.id).apply {
                start()
                waitingOpens.remove(mod.id)?.let(::open)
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
    val runtime = synchronized(runtimes) { runtimes[id].also { if (it == null) waitingOpens[id] = propsJson } }
    runtime?.open(propsJson)
  }

  fun click(id: String, button: String) {
    synchronized(runtimes) { runtimes[id] }?.click(button)
  }

  override fun close() {
    scope.cancel()
    synchronized(runtimes) {
      runtimes.values.forEach { it.close() }
      runtimes.clear()
    }
  }
}
