package io.github.mataku.nikol.input

enum class RenameKey { COMMIT, CANCEL, TO_FIELD }

// Every key goes to the IME while it composes, so that Enter picks a candidate instead of ending the rename.
fun renameKey(chord: KeyChord, composing: Boolean): RenameKey {
  if (composing || chord.hasModifier || chord.shift) return RenameKey.TO_FIELD
  return when (chord.key) {
    "enter" -> RenameKey.COMMIT
    "escape" -> RenameKey.CANCEL
    else -> RenameKey.TO_FIELD
  }
}
