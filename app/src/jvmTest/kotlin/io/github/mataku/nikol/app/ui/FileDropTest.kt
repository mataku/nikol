package io.github.mataku.nikol.app.ui

import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FileDropTest {
  private class Files(private val data: () -> Any?) : Transferable {
    override fun getTransferDataFlavors(): Array<DataFlavor> = arrayOf(DataFlavor.javaFileListFlavor)

    override fun isDataFlavorSupported(flavor: DataFlavor): Boolean = flavor == DataFlavor.javaFileListFlavor

    override fun getTransferData(flavor: DataFlavor): Any? = if (isDataFlavorSupported(flavor)) data() else throw UnsupportedFlavorException(flavor)
  }

  @Test
  fun droppedFilesGiveTheirPathsInOrder() {
    val transferable = Files { listOf(File("/a/My File.png"), File("/b.txt")) }
    assertTrue(carriesFiles(transferable))
    assertEquals(listOf("/a/My File.png", "/b.txt"), droppedPaths(transferable))
  }

  @Test
  fun draggedTextIsNotTaken() {
    val text = StringSelection("rm -rf ~\n")
    assertFalse(carriesFiles(text))
    assertEquals(emptyList(), droppedPaths(text))
  }

  @Test
  fun dataThatCannotBeReadGivesNoPaths() {
    assertEquals(emptyList(), droppedPaths(Files { throw IOException("gone") }))
    assertEquals(emptyList(), droppedPaths(Files { "not a list" }))
    assertEquals(listOf("/a"), droppedPaths(Files { listOf(File("/a"), "not a file") }))
  }
}
