package io.github.mataku.nikol.catalog

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.window.ComposeViewport
import io.github.mataku.nikol.mod.MOD_BOOTSTRAP
import io.github.mataku.nikol.mod.NIKOL_EXPORTS
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.await
import kotlinx.coroutines.launch
import kotlin.js.Promise

private fun fetchText(url: String): Promise<JsString> = js("fetch(url).then((r) => r.text())")

private fun fetchBytes(url: String): Promise<JsAny> = js("fetch(url).then((r) => r.arrayBuffer()).then((b) => new Int8Array(b))")

private fun byteAt(array: JsAny, index: Int): Byte = js("array[index]")

private fun lengthOf(array: JsAny): Int = js("array.length")

private fun loadMod(bootstrap: String, exports: String, source: String, timer: (String) -> Unit): Promise<JsAny?> =
  js("globalThis.nikolCatalog.load(bootstrap, exports, source, timer)")

private fun dispatch(message: String): String = js("globalThis.nikolCatalog.dispatch(message)")

private fun log(line: String): Unit = js("globalThis.nikolCatalog.log(line)")

private val WEIGHTS = listOf(FontWeight.Normal to "Regular", FontWeight.SemiBold to "SemiBold", FontWeight.Bold to "Bold")

private suspend fun bundledFont(): FontFamily = FontFamily(
  WEIGHTS.map { (weight, file) ->
    val array = fetchBytes("fonts/Figtree-$file.ttf").await<JsAny>()
    Font("Figtree-$file", ByteArray(lengthOf(array)) { byteAt(array, it) }, weight)
  },
)

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
  MainScope().launch {
    val font = bundledFont()
    val source = fetchText("components.js").await<JsString>().toString()
    val session = CatalogSession("components", ::dispatch)
    try {
      loadMod(MOD_BOOTSTRAP, NIKOL_EXPORTS, source) { id -> session.timer(id) }.await<JsAny?>()
      session.start()
    } catch (e: Throwable) {
      log("the mod did not load: ${e.message}")
    }
    ComposeViewport("catalog") { Catalog(session, font) }
  }
}
