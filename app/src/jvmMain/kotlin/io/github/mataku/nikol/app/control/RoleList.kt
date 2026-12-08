package io.github.mataku.nikol.app.control

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import io.github.mataku.nikol.app.delegation.ROLE_EXTENSION
import kotlinx.coroutines.Job
import io.github.mataku.nikol.app.delegation.RoleFields
import io.github.mataku.nikol.app.delegation.fields
import io.github.mataku.nikol.app.delegation.RoleDraft

/** The role files as the settings change them; each call reads or writes the files, and a non-null answer says what went wrong. */
interface RoleEditor {
  fun entries(): List<RoleEntry>

  /** [change] is applied to the fields as the file has them when it is written, so that a field edited elsewhere since is kept. */
  fun save(name: String, change: (RoleFields) -> RoleFields): String?

  fun create(name: String): String?

  fun delete(name: String): String?

  /** Shows the role's file in the Finder, for the user to open the instructions in an editor of their own choosing; null when it did. */
  fun reveal(name: String): String?

  /** Writes the bundled templates to nikol's own folder and shows it in the Finder; null when it did. */
  fun showTemplates(): String?

  fun templateFiles(set: String): List<TemplateFile>

  /** Only for the user's click on Add in the template set sheet. */
  fun copySet(set: String): SetCopy
}

/** The template set sheet: the set chosen and its files as the roles folder has them. */
data class TemplateSetDraft(val set: String, val files: List<TemplateFile>)

/**
 * The roles the settings show, the changes made to them, and the role open in the sheet. Kept above the panes in [scope], the settings
 * window's, so that switching panes neither reads the files again nor cancels a change before its problem is shown. The files are read off
 * the UI thread, as the fonts and themes are: a dotfiles link may reach a slow disk, and the folder may hold many roles. They are read when
 * the settings open and after each change made here; a file edited elsewhere shows after the settings open again.
 */
class RoleList(private val editor: RoleEditor, private val scope: CoroutineScope, private val io: CoroutineDispatcher = Dispatchers.IO) {
  private val mutableEntries = MutableStateFlow<List<RoleEntry>>(emptyList())
  private val mutableProblem = MutableStateFlow<String?>(null)
  private val mutableDraft = MutableStateFlow<RoleDraft?>(null)
  private val mutableDraftProblem = MutableStateFlow<String?>(null)
  val entries: StateFlow<List<RoleEntry>> = mutableEntries
  val problem: StateFlow<String?> = mutableProblem
  val draft: StateFlow<RoleDraft?> = mutableDraft
  val draftProblem: StateFlow<String?> = mutableDraftProblem
  private val mutableTemplateSet = MutableStateFlow<TemplateSetDraft?>(null)
  val templateSet: StateFlow<TemplateSetDraft?> = mutableTemplateSet

  // One change at a time: two saves at once would each read the file before the other wrote it, and the later write would undo the first.
  private val writes = Mutex()

  init {
    scope.launch { mutableEntries.value = withContext(io) { editor.entries() } }
  }

  fun change(action: (RoleEditor) -> String?) {
    scope.launch {
      val (answer, read) = writes.withLock { withContext(io) { action(editor).let { it to editor.entries() } } }
      mutableProblem.value = answer
      mutableEntries.value = read
    }
  }

  fun open(draft: RoleDraft) {
    mutableDraftProblem.value = null
    mutableDraft.value = draft
  }

  fun update(change: (RoleDraft) -> RoleDraft) {
    mutableDraft.update { draft -> draft?.let(change) }
  }

  fun cancel() {
    mutableDraft.value = null
  }

  // Touched only on the UI thread, which runs both save and the coroutine's end.
  private var saving = false

  /** Saves the sheet's role and closes the sheet, or keeps it open with the reason it could not; a second Save while one runs is ignored. */
  fun save() {
    val draft = mutableDraft.value ?: return
    if (saving) return
    draft.problem(taken = mutableEntries.value.filter { it.role != null || it.problem != null }.mapTo(HashSet()) { it.name })?.let {
      mutableDraftProblem.value = it
      return
    }
    saving = true
    scope.launch {
      try {
        val (made, saved, read) = writes.withLock {
          withContext(io) {
            val made = if (draft.isNew) editor.create(draft.name) else null
            val saved = if (made == null) editor.save(draft.name, draft::change) else null
            Triple(made, saved, editor.entries())
          }
        }
        mutableEntries.value = read
        when {
          made != null -> mutableDraftProblem.value = made
          saved != null -> {
            // The file exists now, so a second Save edits it rather than failing to make it again; nothing in it is kept from the sheet.
            if (draft.isNew) mutableDraft.value = RoleDraft(draft.name, isNew = false, RoleFields(), draft.fields)
            mutableDraftProblem.value = saved
          }
          else -> mutableDraft.value = null
        }
      } finally {
        saving = false
      }
    }
  }

  fun reveal(name: String) {
    scope.launch { withContext(io) { editor.reveal(name) }?.let { mutableProblem.value = it } }
  }

  fun showTemplates() {
    scope.launch { mutableProblem.value = withContext(io) { editor.showTemplates() } }
  }

  // Kept so that a read still running when the sheet is cancelled or another set is chosen cannot open the sheet again or show the wrong set.
  private var templateRead: Job? = null

  fun openTemplateSet() = chooseTemplateSet(RoleTemplates.SETS.first())

  fun chooseTemplateSet(set: String) {
    if (copying) return
    templateRead?.cancel()
    templateRead = scope.launch {
      val files = withContext(io) { editor.templateFiles(set) }
      mutableTemplateSet.value = TemplateSetDraft(set, files)
    }
  }

  fun cancelTemplateSet() {
    templateRead?.cancel()
    mutableTemplateSet.value = null
  }

  // Touched only on the UI thread, as saving is.
  private var copying = false

  /** Copies the sheet's set and closes the sheet; the files kept, or why it stopped, show under the roles. A second Add while one runs is ignored. */
  fun addTemplateSet() {
    val draft = mutableTemplateSet.value ?: return
    if (copying) return
    copying = true
    templateRead?.cancel()
    scope.launch {
      try {
        val (copy, read) = writes.withLock { withContext(io) { editor.copySet(draft.set) to editor.entries() } }
        mutableEntries.value = read
        mutableProblem.value = copy.problem ?: keptMessage(copy.kept)
        mutableTemplateSet.value = null
      } finally {
        copying = false
      }
    }
  }
}

internal fun keptMessage(kept: List<String>): String? {
  if (kept.isEmpty()) return null
  val files = kept.map { "$it$ROLE_EXTENSION" }
  val named = if (files.size == 1) files.single() else files.dropLast(1).joinToString(", ") + " and " + files.last()
  return "Kept $named, which ${if (files.size == 1) "was" else "were"} already there"
}
