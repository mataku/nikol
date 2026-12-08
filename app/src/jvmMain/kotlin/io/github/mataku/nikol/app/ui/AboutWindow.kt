package io.github.mataku.nikol.app.ui

import io.github.mataku.nikol.ui.core.mac.AppMenuBar
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.rememberWindowState
import io.github.mataku.nikol.app.acknowledgements.AcknowledgementResources
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.ui.core.opaque
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image

@Composable
fun AboutWindow(frontRequests: Int, theme: Theme, onCommand: (Command) -> Unit) {
  Window(
    onCloseRequest = { onCommand(Command.CloseAbout) },
    title = "About Nikol",
    state = rememberWindowState(size = DpSize(640.dp, 560.dp)),
  ) {
    AppMenuBar()
    val inset = remember { installTitleBar(window).height }
    WindowAppearance(window, theme)
    LaunchedEffect(frontRequests) { window.toFront() }
    val entries by produceState(emptyList()) { value = withContext(Dispatchers.IO) { AcknowledgementResources.load() } }
    val icon = remember { appIcon() }
    Column(Modifier.fillMaxSize().hiddenUntilOpened(window).background(Color(opaque(theme.background))).padding(top = inset)) {
      AboutScreen(entries, AcknowledgementResources::text, theme, icon, Modifier.fillMaxWidth().weight(1f))
    }
  }
}

private fun appIcon(): ImageBitmap? =
  AcknowledgementResources::class.java.classLoader.getResourceAsStream("icon/nikol.png")
    ?.use { Image.makeFromEncoded(it.readBytes()).toComposeImageBitmap() }
