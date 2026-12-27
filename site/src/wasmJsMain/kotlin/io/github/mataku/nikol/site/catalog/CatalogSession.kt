package io.github.mataku.nikol.site.catalog

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.mataku.nikol.lens.runtime.LensPanel
import io.github.mataku.nikol.lens.core.LensSlot
import io.github.mataku.nikol.lens.runtime.LensTree
import io.github.mataku.nikol.lens.runtime.lensAgain
import io.github.mataku.nikol.lens.runtime.lensEvent
import io.github.mataku.nikol.lens.runtime.lensTree
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** The lens the page shows: sends it what the user did and keeps the panel it drew last. */
class CatalogSession(private val dispatch: (String) -> String) {
  var panel by mutableStateOf(LensPanel("", tree = null, error = null))
    private set

  private var slot = LensSlot.RIGHT

  /** Starts the lens the page has just loaded, named [name], in place of the one before, as a lens of [slot], by its manifest's name. */
  fun restart(name: String, slot: String) {
    this.slot = LensSlot.of(slot) ?: LensSlot.RIGHT
    panel = LensPanel(name, tree = null, error = null)
    send("""{"start":true,"state":{}}""")
  }

  /** Shows why the lens named [name] did not load, under an empty panel, as nikol shows a lens's error. */
  fun fail(name: String, message: String) {
    panel = LensPanel(name, tree = null, error = message)
  }

  fun click(id: String) = send(lensEvent("click", "id" to JsonPrimitive(id)))

  fun menu(id: String, item: String) = send(lensEvent("menu", "id" to JsonPrimitive(id), "item" to JsonPrimitive(item)))

  fun select(id: String, item: String) = send(lensEvent("select", "id" to JsonPrimitive(id), "item" to JsonPrimitive(item)))

  fun change(id: String, value: Int) = send(lensEvent("change", "id" to JsonPrimitive(id), "value" to JsonPrimitive(value)))

  fun reorder(id: String, before: String?) = send(lensEvent("reorder", "id" to JsonPrimitive(id), "before" to (before?.let(::JsonPrimitive) ?: JsonNull)))

  /** What a text field sends as its text changes, as in a popup. */
  fun changeText(id: String, text: String) = send(lensEvent("change", "id" to JsonPrimitive(id), "text" to JsonPrimitive(text)))

  fun timer(id: String) = send(lensEvent("timer", "id" to JsonPrimitive(id)))

  // Whether the tree the lens gave last was not taken, so that the next message asks for it whole, as the app does.
  private var again = false

  private fun send(message: String) {
    val reply = dispatch(if (again) lensAgain(message) else message)
    val error = (runCatching { Json.parseToJsonElement(reply) }.getOrNull() as? JsonObject)?.get("error")
    again = error != null
    if (error != null) {
      panel = panel.copy(error = (error as? JsonPrimitive)?.contentOrNull ?: error.toString())
      return
    }
    val tree = lensTree(reply, slot)
    again = tree is LensTree.Invalid
    panel = when (tree) {
      LensTree.Unchanged -> panel.copy(error = null)
      LensTree.Hidden -> panel.copy(tree = null, error = null)
      is LensTree.Shown -> panel.copy(tree = tree.node, error = null)
      is LensTree.Invalid -> panel.copy(error = tree.message)
    }
  }
}
