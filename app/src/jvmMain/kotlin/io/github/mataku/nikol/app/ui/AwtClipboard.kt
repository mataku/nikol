package io.github.mataku.nikol.app.ui

import io.github.mataku.nikol.app.state.Clipboard
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection

class AwtClipboard : Clipboard {
  private val system get() = Toolkit.getDefaultToolkit().systemClipboard

  override fun read(): String? = runCatching {
    if (system.isDataFlavorAvailable(DataFlavor.stringFlavor)) system.getData(DataFlavor.stringFlavor) as String else null
  }.getOrNull()

  override fun write(text: String) {
    val selection = StringSelection(text)
    system.setContents(selection, selection)
  }
}
