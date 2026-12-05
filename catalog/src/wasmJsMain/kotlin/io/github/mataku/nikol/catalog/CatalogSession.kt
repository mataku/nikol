package io.github.mataku.nikol.catalog

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.mataku.nikol.mod.ModPanel
import io.github.mataku.nikol.mod.ModTree
import io.github.mataku.nikol.mod.modEvent
import io.github.mataku.nikol.mod.modTree
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** One mod running in the page: sends it what the user did and keeps the panel it drew last. */
class CatalogSession(name: String, private val dispatch: (String) -> String) {
  var panel by mutableStateOf(ModPanel(name, tree = null, error = null))
    private set

  fun start() = send("""{"start":true,"state":{}}""")

  fun click(id: String) = send(modEvent("click", "id" to JsonPrimitive(id)))

  fun select(id: String, item: String) = send(modEvent("select", "id" to JsonPrimitive(id), "item" to JsonPrimitive(item)))

  fun change(id: String, value: Int) = send(modEvent("change", "id" to JsonPrimitive(id), "value" to JsonPrimitive(value)))

  fun timer(id: String) = send(modEvent("timer", "id" to JsonPrimitive(id)))

  private fun send(message: String) {
    val reply = dispatch(message)
    val error = (runCatching { Json.parseToJsonElement(reply) }.getOrNull() as? JsonObject)?.get("error")
    if (error != null) {
      panel = panel.copy(error = (error as? JsonPrimitive)?.contentOrNull ?: error.toString())
      return
    }
    panel = when (val tree = modTree(reply)) {
      ModTree.Unchanged -> panel.copy(error = null)
      ModTree.Hidden -> panel.copy(tree = null, error = null)
      is ModTree.Shown -> panel.copy(tree = tree.node, error = null)
      is ModTree.Invalid -> panel.copy(error = tree.message)
    }
  }
}
