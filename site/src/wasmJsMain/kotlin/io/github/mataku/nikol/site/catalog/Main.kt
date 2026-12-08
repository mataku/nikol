package io.github.mataku.nikol.site.catalog

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.window.ComposeViewport
import io.github.mataku.nikol.lens.core.LENS_BOOTSTRAP
import io.github.mataku.nikol.lens.core.NIKOL_EXPORTS
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.await
import kotlinx.coroutines.launch
import kotlin.js.Promise

private fun fetchBytes(url: String): Promise<JsAny> = js("fetch(url).then((r) => r.arrayBuffer()).then((b) => new Int8Array(b))")

private fun byteAt(array: JsAny, index: Int): Byte = js("array[index]")

private fun lengthOf(array: JsAny): Int = js("array.length")

private fun attach(bootstrap: String, exports: String, started: (String, String) -> Unit, failed: (String, String) -> Unit, timer: (String) -> Unit): Unit =
  js("globalThis.nikolCatalog.attach(bootstrap, exports, started, failed, timer)")

private fun dispatch(message: String): String = js("globalThis.nikolCatalog.dispatch(message)")

private fun prefersLight(): Boolean = js("window.matchMedia('(prefers-color-scheme: light)').matches")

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
    val session = CatalogSession(::dispatch)
    attach(LENS_BOOTSTRAP, NIKOL_EXPORTS, session::restart, session::fail, session::timer)
    val light = prefersLight()
    ComposeViewport("preview") { Catalog(session, font, light) }
  }
}
