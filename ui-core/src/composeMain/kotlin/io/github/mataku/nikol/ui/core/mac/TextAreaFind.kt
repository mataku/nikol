package io.github.mataku.nikol.ui.core.mac

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.selectAll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.ui.core.findMatches
import io.github.mataku.nikol.ui.core.matchFrom
import io.github.mataku.nikol.ui.core.stepMatch
import io.github.mataku.nikol.ui.core.textFindLabel
import kotlinx.coroutines.flow.filterNotNull

/**
 * Where a window sends its Find commands: to the text field of several lines that has the keyboard, in itself or in its find bar.
 * Each call says whether such a field took it; with the keyboard elsewhere nothing is searched.
 */
class TextFinds {
  internal var target: TextFindTarget? = null

  /** Opens the field's find bar, or gives an open one the keyboard again. */
  fun open(): Boolean = target?.also { it.open() } != null

  /** Goes to the next match, or the one before; opens the bar when it is closed. */
  fun step(forward: Boolean): Boolean = target?.also { it.step(forward) } != null
}

/** The window's [TextFinds], or null where no field can be searched. */
val LocalTextFinds = compositionLocalOf<TextFinds?> { null }

internal interface TextFindTarget {
  fun open()

  fun step(forward: Boolean)
}

/** The search in one text field's text: the query, where it matches, and which match is the current one. */
internal class TextAreaFind(private val field: TextFieldState) : TextFindTarget {
  var open by mutableStateOf(false)
    private set
  var query by mutableStateOf("")
    private set
  private var chosen by mutableIntStateOf(0)

  /** Goes up each time the bar is to take the keyboard. */
  var focusRequests by mutableIntStateOf(0)
    private set

  /** Goes up each time the user asks for a match: by opening the bar, changing the query or going to the next one. */
  // Not the match's place in the text, which also changes as the user types above it: the field would leave the cursor for the match at every key.
  var shows by mutableIntStateOf(0)
    private set

  // The field's selection when the user last asked for a match since the bar opened, or null when they have not.
  private var askedAt: TextRange? = null

  /** True from an Escape that closed the bar until that key is let go: held, it repeats, and the repeats are not the form's Cancel. */
  var escapeHeld = false

  // Follows the text too, which the user can change under an open bar.
  val matches: List<Int> by derivedStateOf { if (open) findMatches(field.text, query) else emptyList() }
  val current: Int get() = chosen.coerceIn(0, (matches.size - 1).coerceAtLeast(0))
  val label: String get() = textFindLabel(query, current, matches.size)

  override fun open() {
    if (!open) {
      open = true
      chosen = matchFrom(matches, field.selection.min)
      askedAt = null
      shows++
    }
    focusRequests++
  }

  override fun step(forward: Boolean) {
    if (!open) return open()
    chosen = stepMatch(current, matches.size, forward)
    askedAt = field.selection
    shows++
  }

  fun search(text: String) {
    if (text == query) return
    query = text
    chosen = matchFrom(matches, field.selection.min)
    askedAt = field.selection
    shows++
  }

  /**
   * Closes the bar and leaves the current match selected in the field, as macOS does, so that the user goes on from it. Only a match they went to is selected,
   * and not once they have put the cursor elsewhere in the field: the next key typed would replace a match they are not looking at.
   */
  fun close(byEscape: Boolean = false) {
    val at = matches.getOrNull(current)
    val end = at?.plus(query.length)
    val went = askedAt != null && askedAt == field.selection
    open = false
    escapeHeld = byEscape
    if (went && at != null && end != null && end <= field.text.length) field.edit { selection = TextRange(at, end) }
  }
}

/** The find bar of [find] over its field, with the look and the keys of the terminal's: Return and Shift-Return go through the matches, and Escape closes the bar, after which [onClosed] gives the field the keyboard back. */
@Composable
internal fun TextAreaFindBar(find: TextAreaFind, colors: MacColors, tag: String, onClosed: () -> Unit, modifier: Modifier = Modifier) {
  val query = remember { TextFieldState(find.query) }
  val focus = remember { FocusRequester() }
  LaunchedEffect(find.focusRequests) {
    query.edit { selectAll() }
    focus.requestFocus()
  }
  LaunchedEffect(query) {
    // The query waits for the input method to commit, so that half-typed readings are not searched.
    snapshotFlow { query.text.toString().takeIf { query.composition == null } }.filterNotNull().collect(find::search)
  }
  val close = { byEscape: Boolean ->
    find.close(byEscape)
    onClosed()
  }
  val keys = Modifier
    .focusRequester(focus)
    .onPreviewKeyEvent { event ->
      if (event.type != KeyEventType.KeyDown || query.composition != null || event.isMetaPressed || event.isAltPressed || event.isCtrlPressed) return@onPreviewKeyEvent false
      when (event.key) {
        Key.Enter, Key.NumPadEnter -> find.step(forward = !event.isShiftPressed)
        Key.Escape -> if (event.isShiftPressed) return@onPreviewKeyEvent false else close(true)
        else -> return@onPreviewKeyEvent false
      }
      true
    }
    // Neither key goes on to the form around the field, which would take the Escape that drops a composition as its Cancel; nor does Command-Period while text is composed.
    .onKeyEvent { it.type == KeyEventType.KeyDown && (it.key == Key.Enter || it.key == Key.NumPadEnter || it.key == Key.Escape || (it.key == Key.Period && query.composition != null)) }
  val look = remember(colors) {
    FindBarLook(
      fill = colors.popupFill(),
      outline = colors.border,
      text = TextStyle(color = colors.text, fontSize = 13.sp),
      small = TextStyle(color = colors.mutedText, fontSize = 11.sp),
      muted = colors.mutedText,
    )
  }
  FindBarFrame(query, find.label, look, onUp = { find.step(forward = false) }, onDown = { find.step(forward = true) }, onClose = { close(false) }, keys, modifier, tag = "$tag-find")
}

/** Scrolls the field so that the current match of [find] shows; [layout] gives the text as it is laid out. */
@Composable
internal fun ShowCurrentMatch(find: TextAreaFind, scroll: ScrollState, layout: () -> TextLayoutResult?) {
  LaunchedEffect(find.shows) {
    val result = layout() ?: return@LaunchedEffect
    val at = find.matches.getOrNull(find.current)
    if (at == null || at > result.layoutInput.text.length) return@LaunchedEffect
    val line = result.getLineForOffset(at)
    val top = result.getLineTop(line).toInt()
    val bottom = result.getLineBottom(line).toInt()
    // A match already in sight stays where it is; one out of sight comes a third of the way down, clear of the bar at the field's top.
    if (top >= scroll.value && bottom <= scroll.value + scroll.viewportSize) return@LaunchedEffect
    scroll.scrollTo((top - scroll.viewportSize / 3).coerceAtLeast(0))
  }
}

/** Marks the matches of [find] behind the text of the field this is set on, the current one in [current] and the others in [other]. Read while drawing, so that going through the matches composes nothing again. */
internal fun Modifier.findMarks(find: TextAreaFind, scroll: ScrollState, layout: () -> TextLayoutResult?, current: Color, other: Color): Modifier = drawBehind {
  if (!find.open) return@drawBehind
  val matches = find.matches
  val length = find.query.length
  val result = layout() ?: return@drawBehind
  val shown = find.current
  val from = scroll.value.toFloat()
  clipRect {
    translate(top = -from) {
      matches.forEachIndexed { index, at ->
        if (at + length > result.layoutInput.text.length) return@forEachIndexed
        val line = result.getLineForOffset(at)
        if (result.getLineBottom(line) < from || result.getLineTop(line) > from + size.height) return@forEachIndexed
        drawPath(result.getPathForRange(at, at + length), if (index == shown) current else other)
      }
    }
  }
}

/** What a text field needs to be searched: [fieldModifier] for the field itself, [onTextLayout] for its text as laid out, and [Bar] over it. */
internal class TextAreaSearch(
  private val find: TextAreaFind,
  private val finds: TextFinds,
  private val colors: MacColors,
  private val ownFocus: FocusRequester,
  val fieldModifier: Modifier,
  val onTextLayout: (() -> TextLayoutResult?) -> Unit,
) {
  /** The window's Find commands reach this field while the keyboard is in it or in its bar. */
  fun focusChanged(hasFocus: Boolean) {
    if (hasFocus) finds.target = find else forget()
  }

  fun forget() {
    if (finds.target === find) finds.target = null
  }

  @Composable
  fun Bar(tag: String, modifier: Modifier) {
    if (find.open) TextAreaFindBar(find, colors, tag, onClosed = { ownFocus.requestFocus() }, modifier)
  }
}

/** The search of [field] for the window's [LocalTextFinds], or null where there is none or the field is not one to search ([enabled]). */
@Composable
internal fun rememberTextAreaSearch(field: TextFieldState, scroll: ScrollState, colors: MacColors, enabled: Boolean): TextAreaSearch? {
  val finds = LocalTextFinds.current.takeIf { enabled } ?: return null
  val find = remember(field) { TextAreaFind(field) }
  val layout = remember { arrayOfNulls<() -> TextLayoutResult?>(1) }
  val laidOut = remember { { layout[0]?.invoke() } }
  val search = remember(find, finds, colors) {
    val ownFocus = FocusRequester()
    // Escape in the field closes an open find bar before it reaches the form, whose Cancel it is otherwise.
    val closesFind = Modifier.onPreviewKeyEvent { event ->
      when {
        event.key != Key.Escape -> false
        // The key that closed the bar, still held: its repeats stop here, and letting it go ends that.
        find.escapeHeld -> (event.type == KeyEventType.KeyDown).also { down -> if (!down) find.escapeHeld = false }
        find.open && event.type == KeyEventType.KeyDown && field.composition == null -> true.also { find.close(byEscape = true) }
        else -> false
      }
    }
    val marks = Modifier.findMarks(find, scroll, laidOut, colors.accent.copy(alpha = 0.55f), colors.accent.copy(alpha = 0.2f))
    TextAreaSearch(find, finds, colors, ownFocus, Modifier.focusRequester(ownFocus).then(marks).then(closesFind), onTextLayout = { layout[0] = it })
  }
  // By the field's search rather than by what is built around it, which the theme's colors build anew: the field would lose the window's Find commands while it has the keyboard.
  DisposableEffect(find, finds) { onDispose { if (finds.target === find) finds.target = null } }
  ShowCurrentMatch(find, scroll, laidOut)
  return search
}
