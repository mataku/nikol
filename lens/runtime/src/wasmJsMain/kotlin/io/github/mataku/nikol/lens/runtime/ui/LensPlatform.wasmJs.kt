package io.github.mataku.nikol.lens.runtime.ui

import androidx.compose.runtime.Composable

// Not window.open: a page that shows lenses only demonstrates them, and a link a lens draws is not the page's to follow.
internal actual fun openLensLink(url: String) = println("open link $url")

// Not ContextMenuArea, which only the desktop toolkit has; the browser draws the button without its menu.
@Composable
internal actual fun LensMenuArea(items: () -> List<Pair<String, () -> Unit>>, content: @Composable () -> Unit) {
  content()
}
