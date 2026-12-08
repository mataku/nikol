package io.github.mataku.nikol.lens.runtime.ui

import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.runtime.Composable
import io.github.mataku.nikol.ui.core.mac.openLink

internal actual fun openLensLink(url: String) = openLink(url)

@Composable
internal actual fun LensMenuArea(items: () -> List<Pair<String, () -> Unit>>, content: @Composable () -> Unit) {
  ContextMenuArea(items = { items().map { (label, action) -> ContextMenuItem(label, action) } }) { content() }
}
