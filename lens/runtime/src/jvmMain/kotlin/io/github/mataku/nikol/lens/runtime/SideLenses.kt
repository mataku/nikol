package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.core.LensButton
import io.github.mataku.nikol.lens.core.LensSide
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

data class SideLensView(val id: String, val name: String, val button: LensButton?, val width: Int, val panel: LensPanel?, val badge: Boolean, val closeButton: Boolean)

class SideLenses(private val listed: StateFlow<List<ListedLens>>, private val newRuntime: (String) -> LensRuntime) : AutoCloseable {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private val runtimes = LinkedHashMap<String, LensRuntime>()

  // Props for a lens whose runtime has not started yet, as when a lens just added opens its side from its popup before the listing reaches here.
  private val waitingOpens = HashMap<String, WaitingOpen>()

  // Cancelling the scope does not stop a collector that already holds a listing and waits for the lock, so the lock's holders check this instead.
  private var closed = false
  private val running = MutableStateFlow<List<Pair<ListedLens, LensRuntime>>>(emptyList())
  private val mutableViews = MutableStateFlow<List<SideLensView>>(emptyList())
  val views: StateFlow<List<SideLensView>> = mutableViews.asStateFlow()
  private val mutableDockBadges = MutableStateFlow<List<Int>>(emptyList())
  val dockBadges: StateFlow<List<Int>> = mutableDockBadges.asStateFlow()
  init {
    scope.launch {
      // The latest listing is read under the lock rather than the one received, which may have waited for the lock and predate an open made meanwhile.
      listed.collect {
        synchronized(runtimes) {
          if (closed) return@synchronized
          val lenses = listed.value
          val ids = lenses.map { it.id }.toSet()
          (runtimes.keys - ids).forEach { id -> runtimes.remove(id)?.close() }
          // Only a listing set after the open drops props when it lacks their lens, since the one current at the open does not hold a lens just added.
          // Compared by identity, since the flow keeps each listing as the same instance.
          waitingOpens.entries.removeAll { (id, waiting) -> id !in ids && lenses !== waiting.listing }
          lenses.forEach { lens ->
            if (lens.id !in runtimes) {
              runtimes[lens.id] = newRuntime(lens.id).apply {
                start()
                waitingOpens.remove(lens.id)?.let { open(it.propsJson) }
              }
            }
          }
          running.value = lenses.map { it to runtimes.getValue(it.id) }
        }
      }
    }
    scope.launch {
      @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
      running.flatMapLatest { pairs ->
        if (pairs.isEmpty()) {
          flowOf(emptyList())
        } else {
          combine(pairs.map { (lens, runtime) -> combine(runtime.panel, runtime.badge) { panel, badge -> view(lens, panel, badge) } }) { it.toList() }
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

  private fun view(lens: ListedLens, panel: LensPanel?, badge: Boolean) =
    SideLensView(lens.id, lens.name, lens.button, lens.side?.width ?: LensSide().width, panel, badge, (lens.side ?: LensSide()).showsCloseButton(hasTabBarButton = lens.button != null))

  /** Hands the side lens [id] the props its popup showed it with. */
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

  fun reorder(id: String, column: String, before: String?) {
    synchronized(runtimes) { runtimes[id] }?.reorder(column, before)
  }

  /** [listing] is the listing at the time of the open; only a later one without the lens drops the props. */
  private class WaitingOpen(val propsJson: String, val listing: List<ListedLens>)

  override fun close() {
    scope.cancel()
    synchronized(runtimes) {
      closed = true
      runtimes.values.forEach { it.close() }
      runtimes.clear()
    }
  }
}
