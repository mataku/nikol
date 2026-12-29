package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.app.persist.SavedLayout
import io.github.mataku.nikol.terminal.runtime.GridSize
import io.github.mataku.nikol.terminal.runtime.PasteResult
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.settings.core.sound.SoundChoices
import io.github.mataku.nikol.settings.core.sound.SoundRef
import io.github.mataku.nikol.settings.core.sound.Sounds

internal class FakeHost : TerminalHost {
  val created = LinkedHashMap<TerminalId, GridSize?>()
  val directories = HashMap<TerminalId, String?>()
  val inputs = HashMap<TerminalId, String?>()
  val listeners = HashMap<TerminalId, (TerminalEvent) -> Unit>()
  val closed = ArrayList<TerminalId>()
  val released = ArrayList<TerminalId>()
  val probes = HashMap<TerminalId, TerminalProbe>()
  val sizes = HashMap<TerminalId, GridSize>()

  /** Runs when a terminal is closed, before the store goes on. */
  var onClose: (TerminalId) -> Unit = {}

  val lives = HashMap<TerminalId, String?>()
  var kept = KeptTerminals.NONE
  val discarded = HashSet<String>()
  var keptOnQuit = false

  override fun create(id: TerminalId, size: GridSize?, directory: String?, input: String?, live: String?, events: (TerminalEvent) -> Unit) {
    created[id] = size
    directories[id] = directory
    inputs[id] = input
    lives[id] = live
    listeners[id] = events
  }

  override fun kept(): KeptTerminals = kept

  override fun size(id: TerminalId): GridSize? = sizes[id]

  override fun keepOnQuit() {
    keptOnQuit = true
  }

  val prepared = HashSet<String>()

  /** While true, prepared attaches stay unfinished until [finishPrepared]. */
  var holdPrepared = false
  private val unfinished = ArrayList<() -> Unit>()

  override fun prepare(lives: Set<String>, size: GridSize?, ready: () -> Unit) {
    prepared += lives
    if (holdPrepared) unfinished += ready else ready()
  }

  fun finishPrepared() = unfinished.toList().also { unfinished.clear() }.forEach { it() }

  override fun discard(lives: Set<String>) {
    discarded += lives
  }

  override fun close(id: TerminalId) {
    closed += id
    onClose(id)
  }

  override fun release(id: TerminalId) {
    released += id
  }

  override fun probe(id: TerminalId): TerminalProbe? = probes[id]

  val themes = ArrayList<Theme>()

  override fun setTheme(theme: Theme) {
    themes += theme
  }

  val selections = HashMap<TerminalId, String>()
  val pasted = ArrayList<Triple<TerminalId, String, Boolean>>()
  var unsafe = false

  override fun selectedText(id: TerminalId): String? = selections[id]

  val submitted = ArrayList<Pair<TerminalId, String>>()
  val endedForegrounds = ArrayList<TerminalId>()

  override fun endForeground(id: TerminalId) {
    endedForegrounds += id
  }

  override fun submit(id: TerminalId, text: String) {
    submitted += id to text
  }

  val finds = ArrayList<Pair<TerminalId, String?>>()
  val steps = ArrayList<Pair<TerminalId, Boolean>>()

  override fun find(id: TerminalId, query: String?) {
    finds += id to query
  }

  override fun findStep(id: TerminalId, older: Boolean) {
    steps += id to older
  }

  override fun paste(id: TerminalId, text: String, allowUnsafe: Boolean): PasteResult {
    if (unsafe && !allowUnsafe) return PasteResult.REJECTED
    pasted += Triple(id, text, allowUnsafe)
    return PasteResult.PASTED
  }
}

internal class FakeClipboard : Clipboard {
  var text: String? = null

  override fun read(): String? = text

  override fun write(text: String) {
    this.text = text
  }
}

internal class FakeLayoutSaver : LayoutSaver {
  var changes = 0
  val saved = ArrayList<SavedLayout>()
  var discarded = 0

  override fun changed() {
    changes++
  }

  override fun saveNow(layout: SavedLayout) {
    saved += layout
  }

  override fun discard() {
    discarded++
  }
}

internal class FakeSounds(var available: SoundChoices = SoundChoices(emptyList(), emptyList())) : Sounds {
  val played = ArrayList<SoundRef>()

  override fun choices(): SoundChoices = available

  override fun play(sound: SoundRef) {
    played += sound
  }
}
