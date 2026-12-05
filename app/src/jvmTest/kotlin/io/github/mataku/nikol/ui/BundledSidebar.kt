package io.github.mataku.nikol.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.github.mataku.nikol.mod.ModHost
import io.github.mataku.nikol.mod.ModNode
import io.github.mataku.nikol.mod.ModPanel
import io.github.mataku.nikol.mod.ModResult
import io.github.mataku.nikol.mod.ModSlot
import io.github.mataku.nikol.mod.ModTree
import io.github.mataku.nikol.mod.QuickJsEngine
import io.github.mataku.nikol.mod.app.modCommand
import io.github.mataku.nikol.mod.app.modState
import io.github.mataku.nikol.mod.modStateJson
import io.github.mataku.nikol.mod.modTree
import io.github.mataku.nikol.state.AppState
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.terminal.Theme
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * nikol's own sidebar, the bundled sidebar mod, run for a test as the app runs it: from the state nikol gives mods,
 * with the commands it asks for while it answers a click, a menu item or a field turned into nikol's commands.
 */
class BundledSidebar(state: AppState, private val onCommand: (Command) -> Unit = {}) : AutoCloseable {
  private var answering = false
  private val engine = QuickJsEngine(
    object : ModHost {
      override fun readTextFile(path: String): String? = null

      override fun listFolder(path: String): String? = null

      override fun watchFolder(path: String) {}

      override fun timerAfter(millis: Long, id: String) {}

      override fun run(name: String, argsJson: String) {
        modCommand(name, argsJson, byUser = answering)?.let(onCommand)
      }
    },
  )

  var panel by mutableStateOf<ModPanel?>(null)
    private set

  init {
    val source = BundledSidebar::class.java.classLoader.getResourceAsStream("mods/sidebar/main.js")!!.use { it.readBytes().decodeToString() }
    check(engine.load(source) { null } is ModResult.Reply)
    reply("""{"start":true,"state":${modStateJson(modState(state))}}""")
  }

  var state: AppState = state
    set(value) {
      field = value
      reply("""{"state":${modStateJson(modState(value))}}""")
    }

  val tree: ModNode? get() = panel?.tree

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
    check(reply is ModResult.Reply) { "the sidebar failed: $reply" }
    when (val tree = modTree(reply.json, slot = ModSlot.SIDEBAR)) {
      is ModTree.Shown -> panel = ModPanel("Sidebar", tree.node, null)
      ModTree.Unchanged -> Unit
      else -> error("the sidebar drew $tree")
    }
  }

  override fun close() = engine.close()

  /** Draws the sidebar as the window does; [focused] hears whether its field has the keyboard. */
  @Composable
  fun View(theme: Theme = Theme.DEFAULT, modifier: Modifier = Modifier.fillMaxSize(), focused: (Boolean) -> Unit = {}) {
    CompositionLocalProvider(
      LocalModMenu provides ::menu,
      LocalModTextField provides ModTextFieldHost(::submit, ::cancel, { _, focus -> focused(focus) }),
      LocalModAgentIcon provides { app, iconModifier -> AgentIconView(app, iconModifier) },
    ) {
      SidebarView(panel, theme, ::click, modifier)
    }
  }
}
