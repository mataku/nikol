package io.github.mataku.nikol.app.lens

import io.github.mataku.nikol.lens.runtime.dockBadgeLabel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.withContext
import java.awt.Taskbar
import kotlin.coroutines.CoroutineContext

/** [show] suspends until the Dock has the label, so that a lens changing its count faster than the Dock draws leaves only the latest one waiting. */
class DockBadges(
  counts: Flow<List<Int>>,
  private val show: suspend (String?) -> Unit,
  context: CoroutineContext = Dispatchers.Default,
) : AutoCloseable {
  private val scope = CoroutineScope(SupervisorJob() + context)

  init {
    scope.launch { counts.map(::dockBadgeLabel).distinctUntilChanged().conflate().collect { show(it) } }
  }

  override fun close() = scope.cancel()
}

fun taskbarDockBadge(): suspend (String?) -> Unit {
  if (!Taskbar.isTaskbarSupported()) return {}
  val taskbar = Taskbar.getTaskbar().takeIf { it.isSupported(Taskbar.Feature.ICON_BADGE_TEXT) } ?: return {}
  return { label -> withContext(Dispatchers.Swing) { taskbar.setIconBadge(label) } }
}
