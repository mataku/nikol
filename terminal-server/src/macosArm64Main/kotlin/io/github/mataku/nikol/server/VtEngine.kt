@file:OptIn(ExperimentalForeignApi::class)

package io.github.mataku.nikol.server

import io.github.mataku.nikol.server.vt.ghostty_terminal_free
import io.github.mataku.nikol.server.vt.ghostty_terminal_resize
import io.github.mataku.nikol.server.vt.ghostty_terminal_vt_write
import io.github.mataku.nikol.server.vt.nikol_vt_colors
import io.github.mataku.nikol.server.vt.nikol_vt_free
import io.github.mataku.nikol.server.vt.nikol_vt_new
import io.github.mataku.nikol.server.vt.nikol_vt_snapshot
import kotlinx.cinterop.ULongVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import io.github.mataku.nikol.terminalserver.EngineSettings
import io.github.mataku.nikol.terminalserver.TerminalColors
import io.github.mataku.nikol.terminalserver.WindowSize
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.convert
import kotlinx.cinterop.pointed
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.usePinned

// Room for an unfinished sequence as large as the largest image a program may send: a snapshot taken inside one needs all of it.
private const val CONTINUATION_BYTES = 64L * 1024 * 1024

// A second parse of every byte rather than answers from the app's copy: once the app is closed, only this copy can answer a program.
class VtEngine(size: WindowSize, colors: TerminalColors, private val reply: (ByteArray) -> Unit) {
  private val monitor = Monitor()
  private val self = StableRef.create(this)
  private var cols = size.cols
  private var rows = size.rows
  private var cellWidth = size.cellWidth.coerceAtLeast(1)
  private var cellHeight = size.cellHeight.coerceAtLeast(1)
  private var closed = false

  private val terminal = checkNotNull(
    nikol_vt_new(
      cols.convert(),
      rows.convert(),
      EngineSettings.SCROLLBACK_BYTES.convert(),
      EngineSettings.IMAGE_STORAGE_BYTES.convert(),
      CONTINUATION_BYTES.convert(),
      EngineSettings.GRAPHEME_CLUSTER_MODE.convert(),
      self.asCPointer(),
      staticCFunction { _, userdata, data, length ->
        val engine = userdata!!.asStableRef<VtEngine>().get()
        engine.reply(data!!.readBytes(length.toInt()))
      },
      staticCFunction { _, userdata, out ->
        val engine = userdata!!.asStableRef<VtEngine>().get()
        val report = out!!.pointed
        report.rows = engine.rows.convert()
        report.columns = engine.cols.convert()
        report.cell_width = engine.cellWidth.convert()
        report.cell_height = engine.cellHeight.convert()
        true
      },
      // Without it libghostty-vt does not answer OSC 7501 queries, and programs treat the reports as unsupported.
      staticCFunction { _, _, _ -> },
    ),
  ) { "cannot create a terminal" }

  init {
    setColors(colors)
  }

  fun feed(bytes: ByteArray, length: Int) = monitor.locked {
    if (closed || length == 0) return@locked
    bytes.usePinned { ghostty_terminal_vt_write(terminal, it.addressOf(0).reinterpret(), length.convert()) }
  }

  fun resize(size: WindowSize) = monitor.locked {
    if (closed) return@locked
    cols = size.cols
    rows = size.rows
    cellWidth = size.cellWidth.coerceAtLeast(1)
    cellHeight = size.cellHeight.coerceAtLeast(1)
    ghostty_terminal_resize(terminal, cols.convert(), rows.convert(), cellWidth.convert(), cellHeight.convert())
  }

  fun setColors(colors: TerminalColors) = monitor.locked {
    if (closed) return@locked
    colors.palette.toUIntArray().usePinned { palette ->
      nikol_vt_colors(terminal, colors.foreground.toUInt(), colors.background.toUInt(), colors.cursor.toUInt(), palette.addressOf(0))
    }
  }

  fun snapshot(): ByteArray? = monitor.locked {
    if (closed) return@locked null
    memScoped {
      val length = alloc<ULongVar>()
      val data = nikol_vt_snapshot(terminal, length.ptr) ?: return@locked null
      try {
        data.readBytes(length.value.toInt())
      } finally {
        nikol_vt_free(data, length.value)
      }
    }
  }

  fun close() = monitor.locked {
    if (closed) return@locked
    closed = true
    ghostty_terminal_free(terminal)
    self.dispose()
  }
}
