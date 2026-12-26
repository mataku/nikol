package io.github.mataku.nikol.app.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.github.mataku.nikol.lens.runtime.LensHost
import io.github.mataku.nikol.lens.runtime.LensNode
import io.github.mataku.nikol.lens.runtime.LensPanel
import io.github.mataku.nikol.lens.runtime.LensResult
import io.github.mataku.nikol.lens.core.LensSlot
import io.github.mataku.nikol.lens.runtime.LensTree
import io.github.mataku.nikol.lens.runtime.QuickJsEngine
import io.github.mataku.nikol.app.lens.lensCommand
import io.github.mataku.nikol.app.lens.lensState
import io.github.mataku.nikol.lens.runtime.lensStateJson
import io.github.mataku.nikol.lens.runtime.lensTree
import io.github.mataku.nikol.lens.runtime.ui.LensTextFieldHost
import io.github.mataku.nikol.lens.runtime.ui.LocalLensAgentIcon
import io.github.mataku.nikol.lens.runtime.ui.LocalLensMenu
import io.github.mataku.nikol.lens.runtime.ui.LocalLensTextField
import io.github.mataku.nikol.app.state.AppState
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.settings.core.terminal.Theme
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * nikol's own sidebar, the bundled sidebar lens, run for a test as the app runs it: from the state nikol gives lenses,
 * with the commands it asks for while it answers a click, a menu item or a field turned into nikol's commands.
 */
class BundledSidebar(state: AppState, private val onCommand: (Command) -> Unit = {}) : AutoCloseable {
  private var answering = false
  private val engine = QuickJsEngine(
    object : LensHost {
      override fun readTextFile(path: String): String? = null

      override fun listFolder(path: String): String? = null

      override fun watchFolder(path: String) {}

      override fun timerAfter(millis: Long, id: String) {}

      override fun run(name: String, argsJson: String) {
        lensCommand(name, argsJson, byUser = answering)?.let(onCommand)
      }
    },
  )

  var panel by mutableStateOf<LensPanel?>(null)
    private set

  init {
    check(engine.load(shipped("main.js")) { null } is LensResult.Reply)
    reply("""{"start":true,"state":${lensStateJson(lensState(state))}}""")
  }

  var state: AppState = state
    set(value) {
      field = value
      reply("""{"state":${lensStateJson(lensState(value))}}""")
    }

  val tree: LensNode? get() = panel?.tree

  fun click(id: String) = event("click", "id" to id)

  fun menu(id: String, item: String) = event("menu", "id" to id, "item" to item)

  fun submit(id: String, text: String, byUser: Boolean = true) = event("submit", "id" to id, "text" to text, byUser = byUser)

  fun cancel(id: String) = event("cancel", "id" to id)

  private fun event(name: String, vararg payload: Pair<String, String>, byUser: Boolean = true) {
    val event = JsonObject(mapOf("name" to JsonPrimitive(name), "payload" to JsonObject(payload.associate { (k, v) -> k to JsonPrimitive(v) })))
    answering = byUser
    try {
      reply(JsonObject(mapOf("event" to event)).toString())
    } finally {
      answering = false
    }
  }

  private fun reply(message: String) {
    val reply = engine.dispatch(message, null)
    check(reply is LensResult.Reply) { "the sidebar failed: $reply" }
    when (val tree = lensTree(reply.json, slot = LensSlot.SIDEBAR, svg = ::shipped)) {
      is LensTree.Shown -> panel = LensPanel("Sidebar", tree.node, null)
      LensTree.Unchanged -> Unit
      else -> error("the sidebar drew $tree")
    }
  }

  private fun shipped(name: String): String = BundledSidebar::class.java.classLoader.getResourceAsStream("lenses/sidebar/$name")!!.use { it.readBytes().decodeToString() }

  override fun close() = engine.close()

  /** Draws the sidebar as the window does; [focused] hears whether its field has the keyboard. */
  @Composable
  fun View(theme: Theme = Theme.DEFAULT, modifier: Modifier = Modifier.fillMaxSize(), focused: (Boolean) -> Unit = {}) {
    CompositionLocalProvider(
      LocalLensMenu provides ::menu,
      LocalLensTextField provides LensTextFieldHost(::submit, ::cancel, { _, focus -> focused(focus) }),
      LocalLensAgentIcon provides { app, iconModifier -> AgentIconView(app, iconModifier) },
    ) {
      SidebarView(panel, theme, ::click, modifier)
    }
  }
}
