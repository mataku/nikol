package io.github.mataku.nikol.app.ui

import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.awtTransferable
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.io.File
import java.io.IOException

// Only files are taken: dragged text would be a second way to paste, past the clipboard's own command.
internal fun carriesFiles(transferable: Transferable): Boolean = transferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor)

// Only the path's text is read, never the file: a dropped file may sit on a network mount that stopped answering, and a drop is handled on the UI thread.
internal fun droppedPaths(transferable: Transferable): List<String> {
  if (!carriesFiles(transferable)) return emptyList()
  val files = try {
    transferable.getTransferData(DataFlavor.javaFileListFlavor)
  } catch (e: UnsupportedFlavorException) {
    null
  } catch (e: IOException) {
    null
  }
  return (files as? List<*>).orEmpty().filterIsInstance<File>().map { it.path }
}

@OptIn(ExperimentalComposeUiApi::class)
private fun startsFileDrop(event: DragAndDropEvent): Boolean = carriesFiles(event.awtTransferable)

@OptIn(ExperimentalComposeUiApi::class)
internal class FileDropTarget(private val onDrop: (List<String>) -> Unit) : DragAndDropTarget {
  override fun onDrop(event: DragAndDropEvent): Boolean {
    val paths = droppedPaths(event.awtTransferable)
    if (paths.isEmpty()) return false
    onDrop(paths)
    return true
  }
}

internal fun Modifier.fileDropTarget(target: FileDropTarget): Modifier = dragAndDropTarget(::startsFileDrop, target)
