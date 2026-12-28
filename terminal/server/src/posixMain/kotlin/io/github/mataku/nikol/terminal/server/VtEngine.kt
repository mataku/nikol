@file:OptIn(ExperimentalForeignApi::class)

package io.github.mataku.nikol.terminal.server

import io.github.mataku.nikol.terminal.server.vt.GHOSTTY_SUCCESS
import io.github.mataku.nikol.terminal.server.vt.GHOSTTY_TERMINAL_DATA_KITTY_IMAGE_MEDIUM_FILE
import io.github.mataku.nikol.terminal.server.vt.GHOSTTY_TERMINAL_DATA_KITTY_IMAGE_MEDIUM_SHARED_MEM
import io.github.mataku.nikol.terminal.server.vt.ghostty_terminal_free
import io.github.mataku.nikol.terminal.server.vt.ghostty_terminal_get
import kotlinx.cinterop.BooleanVar
import io.github.mataku.nikol.terminal.server.vt.ghostty_terminal_resize
import io.github.mataku.nikol.terminal.server.vt.ghostty_terminal_vt_write
import io.github.mataku.nikol.terminal.server.vt.nikol_vt_colors
import io.github.mataku.nikol.terminal.server.vt.nikol_vt_free
import io.github.mataku.nikol.terminal.server.vt.nikol_prompt_kind
import io.github.mataku.nikol.terminal.server.vt.nikol_status_kind
import io.github.mataku.nikol.terminal.server.vt.nikol_status_progress
import io.github.mataku.nikol.terminal.server.vt.nikol_status_state
import io.github.mataku.nikol.terminal.server.vt.nikol_status_text
import io.github.mataku.nikol.terminal.server.vt.nikol_vt_new
import io.github.mataku.nikol.terminal.server.vt.nikol_reports_scheme
import io.github.mataku.nikol.terminal.server.vt.nikol_scheme_report
import io.github.mataku.nikol.terminal.server.vt.nikol_set_scheme
import kotlinx.cinterop.useContents
import io.github.mataku.nikol.terminal.server.vt.nikol_vt_snapshot
import kotlinx.cinterop.ULongVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import io.github.mataku.nikol.terminal.protocol.EngineSettings
import io.github.mataku.nikol.terminal.protocol.TerminalColors
import io.github.mataku.nikol.terminal.protocol.WindowSize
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
private const val SEMANTIC_PROMPT_START = 1
private const val SCHEME_REPORT_BYTES = 16

// Far longer than any status a program means to show; the rest is dropped, since a program could otherwise fill the server's log with one report.
private const val MAX_TEXT_BYTES = 4096

class RecordedStatus(val state: Int, val kind: Int, val progress: Int, val id: String, val app: String, val title: String, val message: String)

private fun text(pointer: kotlinx.cinterop.CPointer<kotlinx.cinterop.UByteVar>?, length: platform.posix.size_t): String =
  pointer?.readBytes(minOf(length.toLong(), MAX_TEXT_BYTES.toLong()).toInt())?.decodeToString().orEmpty()

private const val CONTINUATION_BYTES = 64L * 1024 * 1024

// A second parse of every byte rather than answers from the app's copy: once the app is closed, only this copy can answer a program.
class VtEngine(
  size: WindowSize,
  colors: TerminalColors,
  private val reply: (ByteArray) -> Unit,
  private val status: (RecordedStatus) -> Unit = {},
  private val promptStarted: () -> Unit = {},
) {
  private val monitor = Monitor()
  private val self = StableRef.create(this)
  private var cols = size.cols
  private var rows = size.rows
  private var cellWidth = size.cellWidth.coerceAtLeast(1)
  private var cellHeight = size.cellHeight.coerceAtLeast(1)
  private var closed = false
  private var dark = colors.isDark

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
      staticCFunction { _, userdata, report ->
        val engine = userdata!!.asStableRef<VtEngine>().get()
        val texts = List(4) { which -> nikol_status_text(report, which).useContents { text(ptr, len) } }
        engine.status(RecordedStatus(nikol_status_state(report), nikol_status_kind(report), nikol_status_progress(report), texts[0], texts[1], texts[2], texts[3]))
      },
      staticCFunction { _, userdata, event ->
        if (nikol_prompt_kind(event) == SEMANTIC_PROMPT_START) userdata!!.asStableRef<VtEngine>().get().promptStarted()
      },
      staticCFunction { _, userdata, out ->
        nikol_set_scheme(out, userdata!!.asStableRef<VtEngine>().get().dark)
        true
      },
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

  fun setColors(colors: TerminalColors) {
    val report = monitor.locked {
      if (closed) return@locked null
      colors.palette.toUIntArray().usePinned { palette ->
        nikol_vt_colors(terminal, colors.foreground.toUInt(), colors.background.toUInt(), colors.cursor.toUInt(), palette.addressOf(0))
      }
      val changed = dark != colors.isDark
      dark = colors.isDark
      if (changed && nikol_reports_scheme(terminal)) schemeReport() else null
    }
    report?.let(reply)
  }

  private fun schemeReport(): ByteArray? {
    val buffer = UByteArray(SCHEME_REPORT_BYTES)
    val length = buffer.usePinned { nikol_scheme_report(dark, it.addressOf(0), buffer.size.convert()) }.toInt()
    return if (length == 0) null else buffer.asByteArray().copyOf(length)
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

  /** Whether the terminal accepts the Kitty image media that read files or shared memory: the file medium and shared memory. */
  // Not the temporary file medium's folder: ghostty_terminal_get answers GHOSTTY_INVALID_VALUE here for every string it holds, the title too, so that medium is checked in the app's engine only.
  internal fun kittyImageMedia(): Pair<Boolean, Boolean> = monitor.locked {
    check(!closed) { "the terminal is closed" }
    memScoped {
      val file = alloc<BooleanVar>()
      val shared = alloc<BooleanVar>()
      ghostty_terminal_get(terminal, GHOSTTY_TERMINAL_DATA_KITTY_IMAGE_MEDIUM_FILE, file.ptr).let { check(it == GHOSTTY_SUCCESS) { "kitty_image_medium_file: $it" } }
      ghostty_terminal_get(terminal, GHOSTTY_TERMINAL_DATA_KITTY_IMAGE_MEDIUM_SHARED_MEM, shared.ptr).let { check(it == GHOSTTY_SUCCESS) { "kitty_image_medium_shared_mem: $it" } }
      file.value to shared.value
    }
  }

  fun close() = monitor.locked {
    if (closed) return@locked
    closed = true
    ghostty_terminal_free(terminal)
    self.dispose()
  }
}
