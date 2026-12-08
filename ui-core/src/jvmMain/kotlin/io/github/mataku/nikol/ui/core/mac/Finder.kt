package io.github.mataku.nikol.ui.core.mac

import java.awt.Desktop
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.exists

fun openFolder(folder: Path) {
  Desktop.getDesktop().open(folder.createDirectories().toFile())
}

// The folder is opened instead when the file does not exist yet, which is the case until a setting is first changed.
fun revealInFinder(path: Path) {
  val desktop = Desktop.getDesktop()
  if (path.exists() && desktop.isSupported(Desktop.Action.BROWSE_FILE_DIR)) {
    desktop.browseFileDirectory(path.toFile())
  } else {
    desktop.open(path.toAbsolutePath().parent.createDirectories().toFile())
  }
}
