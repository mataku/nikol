package io.github.mataku.nikol.catalog

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.mataku.nikol.lens.LensPanel
import io.github.mataku.nikol.lens.LensTree
import io.github.mataku.nikol.lens.lensEvent
import io.github.mataku.nikol.lens.lensTree
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** The lens the page shows: sends it what the user did and keeps the panel it drew last. */
class CatalogSession(private val dispatch: (String) -> String) {
  var panel by mutableStateOf(LensPanel("", tree = null, error = null))
    private set

  /** Starts the lens the page has just loaded, named [name], in place of the one before. */
  fun restart(name: String) {
    panel = LensPanel(name, tree = null, error = null)
    send("""{"start":true,"state":{}}""")
  }

  /** Shows why the lens named [name] did not load, under an empty panel, as nikol shows a lens's error. */
  fun fail(name: String, message: String) {
    panel = LensPanel(name, tree = null, error = message)
  }

  fun click(id: String) = send(lensEvent("click", "id" to JsonPrimitive(id)))

  fun select(id: String, item: String) = send(lensEvent("select", "id" to JsonPrimitive(id), "item" to JsonPrimitive(item)))

  fun change(id: String, value: Int) = send(lensEvent("change", "id" to JsonPrimitive(id), "value" to JsonPrimitive(value)))

  fun timer(id: String) = send(lensEvent("timer", "id" to JsonPrimitive(id)))

  private fun send(message: String) {
    val reply = dispatch(message)
    val error = (runCatching { Json.parseToJsonElement(reply) }.getOrNull() as? JsonObject)?.get("error")
    if (error != null) {
      panel = panel.copy(error = (error as? JsonPrimitive)?.contentOrNull ?: error.toString())
      return
    }
    panel = when (val tree = lensTree(reply)) {
      LensTree.Unchanged -> panel.copy(error = null)
      LensTree.Hidden -> panel.copy(tree = null, error = null)
      is LensTree.Shown -> panel.copy(tree = tree.node, error = null)
      is LensTree.Invalid -> panel.copy(error = tree.message)
    }
  }
}
