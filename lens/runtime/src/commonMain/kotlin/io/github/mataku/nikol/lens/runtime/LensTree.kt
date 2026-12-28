package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.core.LENS_ICONS
import io.github.mataku.nikol.lens.core.LensSlot
import io.github.mataku.nikol.lens.core.MAX_BUTTON_LABEL
import io.github.mataku.nikol.lens.core.MAX_DIFF_CHARS
import io.github.mataku.nikol.lens.core.MAX_MARKDOWN_CHARS
import io.github.mataku.nikol.lens.core.isSvgIcon
import io.github.mataku.nikol.lens.core.visibleText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

enum class TextStyle { BODY, HEADING, DIM, LABEL, NOTE }

enum class TextAlign { START, END }

enum class RowAlign { TOP, CENTER, BOTTOM }

enum class ColumnAlign { START, CENTER, END }

enum class ScrollOrientation { VERTICAL, HORIZONTAL }

enum class ColorScheme { LIGHT, DARK }

sealed interface LensNode {
  /**
   * [paddingX] and [paddingY], when given, replace [padding] as in a [Row]; [grow] shares the height left in the column around it, as a [Scroll]'s does.
   * Columns with the same [reorder] stacked in one column or list can be dragged into another order, which sends `"reorder"` with the dragged one's [id].
   */
  data class Column(
    val children: List<LensNode>,
    val gap: Int = 0,
    val padding: Int = 0,
    val paddingX: Int? = null,
    val paddingY: Int? = null,
    val grow: Int = 0,
    val paddingLeft: Int? = null,
    val paddingRight: Int? = null,
    val align: ColumnAlign = ColumnAlign.START,
    val id: String? = null,
    val reorder: String? = null,
  ) : LensNode

  /** [paddingX] and [paddingY], when given, replace [padding] on the left and right or the top and bottom, and [paddingLeft] and [paddingRight] replace either on their own side. */
  data class Row(
    val children: List<LensNode>,
    val gap: Int = 0,
    val padding: Int = 0,
    val height: Int = 0,
    val align: RowAlign = RowAlign.TOP,
    val paddingX: Int? = null,
    val paddingY: Int? = null,
    val paddingLeft: Int? = null,
    val paddingRight: Int? = null,
  ) : LensNode

  data class Text(
    val text: String,
    val style: TextStyle = TextStyle.BODY,
    val maxLines: Int = 0,
    val color: String? = null,
    val width: Int = 0,
    val align: TextAlign = TextAlign.START,
    val grow: Boolean = true,
    val lineHeight: Double? = null,
    val opacity: Double = 1.0,
    val bold: Boolean = false,
    val fontSize: Int? = null,
  ) : LensNode

  data class Dot(val color: String, val size: Int = 8, val filled: Boolean = true) : LensNode

  data class Segment(val color: String, val share: Double)

  /** [gap] is the space between segments in dp; without it, one pixel. */
  data class Progress(val segments: List<Segment>, val gap: Int? = null) : LensNode

  /** [rails] holds, for each depth, whether a line runs down through this row. */
  data class Rail(val rails: List<Boolean>, val branch: Boolean = false) : LensNode

  /** [grow], when above 0, makes the list take its share of the space left along its parent, the height in a column and the width in a row, as the other parts with a [grow] do, rather than only what it holds. */
  data class Scroll(
    val children: List<LensNode>,
    val gap: Int = 0,
    val reveal: String? = null,
    val grow: Int = 0,
    val orientation: ScrollOrientation = ScrollOrientation.VERTICAL,
  ) : LensNode

  /**
   * One line of a list or tree: its lines, a dot, a title and a note, drawn as one so that lines meet across rows.
   * The item sits at depth `rails.size`; `rails[i]` says whether the line of depth `i` passes through this row.
   * [up] and [down] join the dot to its previous and next sibling, and [branch] joins it to its parent's line.
   */
  data class Item(
    val title: String,
    val note: String = "",
    val dot: Dot? = null,
    val rails: List<Boolean> = emptyList(),
    val branch: Boolean = false,
    val up: Boolean = false,
    val down: Boolean = false,
    val titleColor: String? = null,
    val lineHeight: Double? = null,
    val maxLines: Int = ITEM_MAX_LINES,
    val noteMaxLines: Int = ITEM_MAX_LINES,
    val padding: Int = ITEM_PADDING,
    val fontSize: Int? = null,
    val noteFontSize: Int? = null,
  ) : LensNode

  /** [checked] marks the item in a menu button's menu, such as the choice in use; a button's right-click menu does not read it. */
  data class MenuItem(val id: String, val label: String, val checked: Boolean = false)

  /**
   * [menu] opens on a right click and sends `"menu"` with the button's id and the item's.
   * [joinAbove] and [joinBelow] square the corners on that side, so that the fills of buttons stacked one under another read as one.
   */
  data class Button(
    val id: String,
    val children: List<LensNode>,
    val selected: Boolean = false,
    val tooltip: String? = null,
    val menu: List<MenuItem> = emptyList(),
    val joinAbove: Boolean = false,
    val joinBelow: Boolean = false,
  ) : LensNode

  /** Its children; a click opens [items] under it and sends no `"click"`, and choosing one sends `"menu"` with [id] and the item's. */
  data class MenuButton(val id: String, val children: List<LensNode>, val items: List<MenuItem>, val tooltip: String? = null) : LensNode

  /** Nikol's ×; a click sends `"click"` with [id], and the lens decides what it closes. */
  data class CloseButton(val id: String, val size: Int = CLOSE_BUTTON_SIZE, val color: String? = null, val tooltip: String? = null) : LensNode

  data class Spacer(val size: Int) : LensNode

  /** Takes the width left in a row, so that what follows it sits at the right end; nothing in a column. */
  data object Fill : LensNode

  data class Icon(val name: String, val size: Int = 14, val color: String? = null, val svg: String? = null, val opacity: Double = 1.0) : LensNode

  /** Turns in steps on a timer that nikol runs, so that a lens never redraws to animate it; [track] colours the ring it turns on. */
  /** [stroke] is the ring's width as a share of its [size]. */
  data class Spinner(val size: Int = 14, val color: String? = null, val track: String? = null, val stroke: Double = SPINNER_STROKE) : LensNode

  /** The icon nikol shows for a coding agent, by the `app` the state gives; nothing for an app nikol has no icon for. */
  data class AgentIcon(val app: String) : LensNode

  /** How long ago [since] was, such as `5m`, which nikol keeps current without the lens drawing again; empty under a minute. */
  data class Age(val since: Long, val color: String? = null, val fontSize: Int? = null) : LensNode

  /** A thin line across a column, or down a row when [vertical]. */
  data class Divider(val vertical: Boolean = false) : LensNode

  /**
   * One of the buttons of the tab bar, for the lens or the pane named [id], which Nikol draws as it draws every header button and which opens and closes what it names.
   * [icon], [label] and [tooltip], when given, replace those of the manifest's "button"; [svg] is the text of [icon] when it is a file of the header lens.
   */
  data class HeaderButton(val id: String, val icon: String? = null, val label: String? = null, val tooltip: String? = null, val svg: String? = null, val fontSize: Int? = null) : LensNode

  /**
   * The root of a panel or side lens's tree: [header] goes into the title row after the lens's name, [body] below it.
   * The parts sit at the right end of the row unless a [Fill] among them takes the width between.
   */
  /**
   * [paddingX] is the space left and right of the body, and of the header too where the header sits on a row above the body, in a popup or the footer.
   * Not given, it is [PANEL_PADDING_X] in a panel or side lens and none in a popup or the footer, so that popups and footers already drawn with a panel keep their look.
   * [paddingLeft] and [paddingRight] replace it on their own side.
   */
  /** [showTitle] false leaves the lens's name out of a panel's or side lens's title row, such as for a detail view whose header starts with a back button. */
  data class Panel(
    val header: List<LensNode>,
    val body: LensNode?,
    val paddingX: Int? = null,
    val paddingLeft: Int? = null,
    val paddingRight: Int? = null,
    val showTitle: Boolean = true,
  ) : LensNode

  /**
   * A header whose [children] sit beside a chevron, pointing down when [open]; a click anywhere on it sends `"click"` with [id].
   * The lens holds whether it is open and puts what it opens after it, so nikol never holds the content.
   */
  /** [padding] is the space in dp between the edge its hover fill reaches and the chevron and [children], on every side. */
  data class Disclosure(val id: String, val open: Boolean, val children: List<LensNode>, val padding: Int = 0) : LensNode

  /** Shows [on] as the lens gave it; a click sends `"click"` with [id], and the lens flips its own value and draws again. */
  data class Switch(val id: String, val on: Boolean) : LensNode

  /** A terminal nikol runs for the lens, which learns its tty from a `"terminal"` event and hands it to a program of its own. */
  data class Terminal(val id: String) : LensNode

  /**
   * A web page; nikol loads [url] when it differs from the one the lens gave before, so a link followed in the page stays.
   * [colorScheme] is what the page's `prefers-color-scheme` answers; without it the page follows the window.
   */
  data class WebView(val id: String, val url: String, val colorScheme: ColorScheme? = null) : LensNode

  /** A Markdown document that scrolls by itself; [cut] says the lens's text was longer than nikol keeps. The view keeps its scroll while [id] stays. */
  data class Markdown(val id: String, val text: String, val cut: Boolean = false) : LensNode

  /** A unified diff, as `git diff` prints it, that scrolls by itself; [cut] says the lens's text was longer than nikol keeps. The view keeps its scroll while [id] stays. */
  data class Diff(val id: String, val text: String, val cut: Boolean = false) : LensNode

  /**
   * A field to type one line into, only in the sidebar and in a popup: it takes the keyboard when it shows, and shows [placeholder] while empty.
   * In the sidebar it starts with [value] selected, and Enter or leaving it sends `"submit"` with [id] and the text, and Escape sends `"cancel"`.
   * In a popup it starts with the cursor after [value], sends `"change"` with [id] and the text as it changes, and leaves Enter and Escape to the popup.
   */
  data class TextField(val id: String, val value: String, val placeholder: String = "", val fontSize: Int? = null) : LensNode

  data class Choice(val id: String, val label: String)

  data class Tabs(val id: String, val selected: String?, val items: List<Choice>) : LensNode

  data class Select(val id: String, val selected: String?, val items: List<Choice>) : LensNode

  data class Checkbox(val id: String, val checked: Boolean, val label: String = "") : LensNode

  data class Badge(val text: String, val color: String? = null, val filled: Boolean = false) : LensNode

  data class Card(val children: List<LensNode>, val padding: Int = CARD_PADDING, val gap: Int = 0) : LensNode

  data class CircularProgress(val value: Double, val size: Int = 14, val color: String? = null, val track: String? = null, val stroke: Double = SPINNER_STROKE) : LensNode

  data class Slider(val id: String, val value: Int, val min: Int = 0, val max: Int = 100, val step: Int = 1) : LensNode

  data class Link(val text: String, val url: String?) : LensNode
}

const val SPINNER_STROKE = 0.16

const val CARD_PADDING = 12

/** The longest tooltip of a close button; a tooltip is a short hint shown under the mouse. */
const val MAX_TOOLTIP = 200

/** The size of Nikol's own × in a pane's title row, in dp. */
const val CLOSE_BUTTON_SIZE = 16

// A segmented control wider than a side panel would cut its last items.
const val MAX_TABS = 8
const val MAX_TAB_LABEL = 24
const val MAX_SELECT_ITEMS = 32
const val MAX_BADGE = 16

const val MAX_SLIDER = 10_000

// Past this, a step is narrower than a pixel of the slider, and each pixel dragged would send a value of its own.
const val MAX_SLIDER_STEPS = 1_000
private const val MAX_LINK_TEXT = 500
private const val MAX_CHECKBOX_LABEL = 200

private val SPINNER_STROKES = 0.05..0.4

/** The most characters a text field starts with; a workspace name is a few words. */
const val MAX_TEXT_FIELD = 200

fun terminalIds(node: LensNode): Set<String> = idsOf(node) { (it as? LensNode.Terminal)?.id }

fun webViewIds(node: LensNode): Set<String> = idsOf(node) { (it as? LensNode.WebView)?.id }

/** Which of the parts a manifest's permissions gate [node] holds, in one walk, since the tree is checked on every render. */
fun gatedParts(node: LensNode): Set<GatedPart> = idsOf(node) {
  when (it) {
    is LensNode.Terminal -> GatedPart.TERMINAL.name
    is LensNode.WebView -> GatedPart.WEBVIEW.name
    else -> null
  }
}.mapTo(HashSet(), GatedPart::valueOf)

enum class GatedPart { TERMINAL, WEBVIEW }

fun markdownIds(node: LensNode): Set<String> = idsOf(node) { (it as? LensNode.Markdown)?.id }

fun diffIds(node: LensNode): Set<String> = idsOf(node) { (it as? LensNode.Diff)?.id }

fun textFieldIds(node: LensNode): Set<String> = idsOf(node) { (it as? LensNode.TextField)?.id }

fun hasSpinner(node: LensNode): Boolean = idsOf(node) { if (it is LensNode.Spinner) "" else null }.isNotEmpty()

/** Whether [node] holds a part that takes the height left, which makes it fill its panel. */
fun fillsPanel(node: LensNode): Boolean = terminalIds(node).isNotEmpty() || webViewIds(node).isNotEmpty() || markdownIds(node).isNotEmpty() || diffIds(node).isNotEmpty()

private fun idsOf(node: LensNode, idOf: (LensNode) -> String?): Set<String> = buildSet {
  fun visit(node: LensNode) {
    idOf(node)?.let(::add)
    when (node) {
      is LensNode.Column -> node.children.forEach(::visit)
      is LensNode.Row -> node.children.forEach(::visit)
      is LensNode.Scroll -> node.children.forEach(::visit)
      is LensNode.Button -> node.children.forEach(::visit)
      is LensNode.MenuButton -> node.children.forEach(::visit)
      is LensNode.Disclosure -> node.children.forEach(::visit)
      is LensNode.Card -> node.children.forEach(::visit)
      is LensNode.Panel -> {
        node.header.forEach(::visit)
        node.body?.let(::visit)
      }
      else -> Unit
    }
  }
  visit(node)
}

sealed interface LensTree {
  data object Hidden : LensTree

  /** The lens returned the same tree as last time. */
  data object Unchanged : LensTree

  data class Shown(val node: LensNode) : LensTree

  data class Invalid(val message: String) : LensTree
}

const val MAX_LENS_DEPTH = 16
const val MAX_LENS_NODES = 2_000

// The same as the title row's inset, so that a body which keeps it starts where the lens's name does.
const val PANEL_PADDING_X = 16

// Each is a pseudo-terminal, of which the system has a few hundred for every program: a lens naming a new one on each render would use them up.
const val MAX_LENS_TERMINALS = 4

// Each web view starts a WebKit content process of its own.
const val MAX_LENS_WEB_VIEWS = 2

// One document per tree keeps the parse and the drawing of a tree within what one long file costs.
const val MAX_LENS_MARKDOWNS = 1

// The same bound as a Markdown document's, for the same reason.
const val MAX_LENS_DIFFS = 1
private const val MAX_URL = 2_048

/** The most items a button's menu keeps: a menu taller than the window would hide its last items. */
const val MAX_MENU_ITEMS = 16
private const val MAX_MENU_LABEL = 60

/** The longest name of a group of columns reordered together. */
const val MAX_REORDER_GROUP = 32
private const val MAX_APP = 40
private const val MAX_GROW = 10
private const val MAX_TERMINAL_ID = 100

fun lensTree(reply: String, slot: LensSlot = LensSlot.RIGHT, svg: (String) -> String? = { null }): LensTree {
  val root = try {
    Json.parseToJsonElement(reply) as? JsonObject
  } catch (e: IllegalArgumentException) {
    null
  } ?: return LensTree.Invalid("the reply is not a JSON object")
  if ((root["same"] as? JsonPrimitive)?.booleanOrNull == true) return LensTree.Unchanged
  val tree = root["tree"] ?: JsonNull
  if (tree is JsonNull) return LensTree.Hidden
  return try {
    LensTree.Shown(Reader(svg, slot).node(tree, depth = 1))
  } catch (e: InvalidTree) {
    LensTree.Invalid(e.message ?: "invalid tree")
  }
}

private class InvalidTree(message: String) : Exception(message)

private class Reader(private val svg: (String) -> String?, private val slot: LensSlot) {
  private var nodes = 0
  private var fields = 0
  private val terminals = HashSet<String>()
  private val webViews = HashSet<String>()
  private var markdowns = 0
  private var diffs = 0

  // Every terminal, web view, Markdown view and diff view read so far, repeats included, so that a part can tell whether its children held one without walking them again.
  private var fillers = 0

  fun node(element: JsonElement, depth: Int): LensNode {
    if (depth > MAX_LENS_DEPTH) throw InvalidTree("the tree is deeper than $MAX_LENS_DEPTH")
    if (++nodes > MAX_LENS_NODES) throw InvalidTree("the tree has more than $MAX_LENS_NODES nodes")
    val fields = element as? JsonObject ?: throw InvalidTree("a node is not an object")
    val type = fields.string("type")
    if (slot == LensSlot.HEADER) return headerNode(type, fields, depth)
    return when (type) {
      "column" -> column(fields, depth)
      "row" -> LensNode.Row(
        children(fields, depth),
        fields.int("gap", 0, 64),
        fields.int("padding", 0, 64),
        fields.int("height", 0, 200),
        when (fields.string("align")) {
          "center" -> RowAlign.CENTER
          "bottom" -> RowAlign.BOTTOM
          else -> RowAlign.TOP
        },
        fields.optionalInt("paddingX", 64),
        fields.optionalInt("paddingY", 64),
        fields.optionalInt("paddingLeft", 64),
        fields.optionalInt("paddingRight", 64),
      )
      "text" -> text(fields)
      "dot" -> dot(fields, fields.string("color") ?: "fg")
      "progress" -> progress(fields)
      "rail" -> LensNode.Rail(rails(fields), fields.boolean("branch") ?: false)
      "scroll" -> scroll(fields, depth)
      "item" -> item(fields)
      "button" -> button(fields, depth)
      "menuButton" -> menuButton(fields, depth)
      "closeButton" -> closeButton(fields)
      "spacer" -> LensNode.Spacer(fields.int("size", 0, 200))
      "fill" -> LensNode.Fill
      "icon" -> icon(fields)
      "spinner" -> LensNode.Spinner(fields.int("size", 14, 48, min = 6), fields.string("color"), fields.string("track"), fields.share("stroke", SPINNER_STROKE, SPINNER_STROKES))
      "agentIcon" -> LensNode.AgentIcon(fields.string("app").orEmpty().take(MAX_APP))
      "age" -> LensNode.Age((fields["since"] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull ?: throw InvalidTree("an age needs since, a time in milliseconds"), fields.string("color"), fields.fontSize("fontSize"))
      "divider" -> divider(fields)
      "headerButton" -> throw InvalidTree("a header button shows only in the header")
      "panel" -> panel(fields, depth)
      "disclosure" -> disclosure(fields, depth)
      "switch" -> LensNode.Switch(fields.string("id")?.ifBlank { null } ?: throw InvalidTree("a switch needs an id"), fields.boolean("on") ?: false)
      "terminal" -> terminal(fields)
      "webview" -> webView(fields)
      "markdown" -> markdown(fields)
      "diff" -> diff(fields)
      "textField" -> textField(fields)
      "tabs" -> tabs(fields)
      "select" -> select(fields)
      "checkbox" -> LensNode.Checkbox(
        id(fields, "a checkbox"),
        fields.boolean("checked") ?: false,
        oneLine(fields.string("label").orEmpty(), MAX_CHECKBOX_LABEL),
      )
      "badge" -> LensNode.Badge(oneLine(fields.string("text").orEmpty(), MAX_BADGE), fields.string("color"), fields.boolean("filled") ?: false)
      "card" -> card(fields, depth)
      "circularProgress" -> LensNode.CircularProgress(
        fields.share("value", 0.0, 0.0..1.0),
        fields.int("size", 14, 48, min = 8),
        fields.string("color"),
        fields.string("track"),
        fields.share("stroke", SPINNER_STROKE, SPINNER_STROKES),
      )
      "slider" -> slider(fields)
      "link" -> link(fields)
      null -> throw InvalidTree("unknown component \"\"")
      else -> throw InvalidTree("unknown component \"${type.take(40)}\"")
    }
  }

  // The header shares the tab bar with the tabs, so it takes only parts one line high that keep their own width:
  // a fill or a growing text would take the width the tabs need, and a list or a field has no height to show in.
  private fun headerNode(type: String?, fields: JsonObject, depth: Int): LensNode = when (type) {
    "row" -> LensNode.Row(children(fields, depth), fields.int("gap", 0, 64), align = RowAlign.CENTER)
    "headerButton" -> headerButton(fields)
    "button" -> button(fields, depth)
    "icon" -> icon(fields)
    "text" -> text(fields).copy(grow = false)
    "badge" -> LensNode.Badge(oneLine(fields.string("text").orEmpty(), MAX_BADGE), fields.string("color"), fields.boolean("filled") ?: false)
    "spinner" -> LensNode.Spinner(fields.int("size", 14, 48, min = 6), fields.string("color"), fields.string("track"), fields.share("stroke", SPINNER_STROKE, SPINNER_STROKES))
    "spacer" -> LensNode.Spacer(fields.int("size", 0, 200))
    "fill" -> LensNode.Spacer(0)
    "divider" -> divider(fields)
    null -> throw InvalidTree("unknown component \"\"")
    else -> throw InvalidTree("${type.take(40)} does not fit the header")
  }

  private fun headerButton(fields: JsonObject): LensNode.HeaderButton {
    val id = id(fields, "a header button")
    val icon = fields.string("icon")?.ifBlank { null }
    val svg = when {
      icon == null || icon in LENS_ICONS -> null
      isSvgIcon(icon) -> svg(icon) ?: throw InvalidTree("cannot read the icon \"${icon.take(80)}\" in the lens's folder")
      else -> throw InvalidTree("unknown icon \"${icon.take(40)}\"")
    }
    return LensNode.HeaderButton(
      id,
      icon,
      fields.string("label")?.let { oneLine(it, MAX_BUTTON_LABEL) }?.ifEmpty { null },
      fields.string("tooltip")?.let { oneLine(it, MAX_TOOLTIP) }?.ifEmpty { null },
      svg,
      fields.fontSize("fontSize"),
    )
  }

  private fun divider(fields: JsonObject) = LensNode.Divider(vertical = fields.string("orientation") == "vertical")

  private fun column(fields: JsonObject, depth: Int): LensNode.Column {
    val id = fields.string("id")?.ifBlank { null }?.take(MAX_TERMINAL_ID)
    val reorder = fields.string("reorder")?.let { oneLine(it, MAX_REORDER_GROUP) }?.ifEmpty { null }
    if (reorder != null && id == null) throw InvalidTree("a column with reorder needs an id")
    return LensNode.Column(
      children(fields, depth),
      fields.int("gap", 0, 64),
      fields.int("padding", 0, 64),
      fields.optionalInt("paddingX", 64),
      fields.optionalInt("paddingY", 64),
      fields.int("grow", 0, MAX_GROW),
      fields.optionalInt("paddingLeft", 64),
      fields.optionalInt("paddingRight", 64),
      when (fields.string("align")) {
        "center" -> ColumnAlign.CENTER
        "end" -> ColumnAlign.END
        else -> ColumnAlign.START
      },
      id,
      reorder,
    )
  }

  private fun scroll(fields: JsonObject, depth: Int): LensNode.Scroll {
    val orientation = if (fields.string("orientation") == "horizontal") ScrollOrientation.HORIZONTAL else ScrollOrientation.VERTICAL
    val before = fillers
    val children = children(fields, depth)
    // A part that takes the space left would have no end to fill along a row that scrolls without end.
    if (orientation == ScrollOrientation.HORIZONTAL && fillers > before) {
      throw InvalidTree("a horizontal scroll cannot hold a terminal, a web view, a markdown view or a diff view")
    }
    return LensNode.Scroll(children, fields.int("gap", 0, 64), fields.string("reveal"), fields.int("grow", 0, MAX_GROW), orientation)
  }

  private fun tabs(fields: JsonObject): LensNode.Tabs {
    val id = id(fields, "tabs")
    if (slot == LensSlot.FOOTER) throw InvalidTree("tabs do not fit the footer")
    return LensNode.Tabs(id, fields.string("selected"), choices(fields, MAX_TABS, MAX_TAB_LABEL))
  }

  // A popup closes on a click outside it, and the list a select opens lies outside it.
  private fun select(fields: JsonObject): LensNode.Select {
    val id = id(fields, "a select")
    if (slot == LensSlot.FOOTER) throw InvalidTree("a select does not fit the footer")
    if (slot == LensSlot.POPUP) throw InvalidTree("a select cannot show in a popup")
    return LensNode.Select(id, fields.string("selected"), choices(fields, MAX_SELECT_ITEMS, MAX_MENU_LABEL))
  }

  private fun card(fields: JsonObject, depth: Int): LensNode.Card {
    if (slot == LensSlot.FOOTER) throw InvalidTree("a card does not fit the footer")
    val before = fillers
    val children = children(fields, depth)
    if (fillers > before) throw InvalidTree("a card cannot hold a terminal, a web view, a markdown view or a diff view")
    return LensNode.Card(children, fields.int("padding", CARD_PADDING, 32), fields.int("gap", 0, 64))
  }

  private fun slider(fields: JsonObject): LensNode.Slider {
    val id = id(fields, "a slider")
    val min = fields.int("min", 0, MAX_SLIDER, min = -MAX_SLIDER)
    val max = fields.int("max", 100, MAX_SLIDER, min = -MAX_SLIDER).takeIf { it > min } ?: (min + 1)
    val step = fields.int("step", 1, max - min, min = 1).coerceAtLeast((max - min + MAX_SLIDER_STEPS - 1) / MAX_SLIDER_STEPS)
    val given = fields.int("value", min, max, min = min)
    val value = (min + (given - min + step / 2) / step * step).let { if (it > max) it - step else it }
    return LensNode.Slider(id, value, min, max, step)
  }

  private fun link(fields: JsonObject): LensNode.Link {
    val url = fields.string("url")?.takeIf { it.length <= MAX_URL && it.startsWith("https://") }?.let(::visibleText)
    val text = oneLine(fields.string("text").orEmpty(), MAX_LINK_TEXT).ifEmpty { oneLine(url.orEmpty(), MAX_LINK_TEXT) }
    return LensNode.Link(text, url)
  }

  private fun choices(fields: JsonObject, most: Int, longest: Int): List<LensNode.Choice> =
    (fields["items"] as? JsonArray).orEmpty().asSequence().mapNotNull { it as? JsonObject }.mapNotNull { item ->
      val id = item.string("id")?.ifBlank { null } ?: return@mapNotNull null
      val label = item.string("label")?.let { oneLine(it, longest) }?.ifEmpty { null } ?: return@mapNotNull null
      LensNode.Choice(id.take(MAX_TERMINAL_ID), label)
    }.take(most).toList()

  private fun id(fields: JsonObject, what: String): String =
    fields.string("id")?.ifBlank { null }?.take(MAX_TERMINAL_ID) ?: throw InvalidTree("$what ${if (what == "tabs") "need" else "needs"} an id")

  private fun text(fields: JsonObject) = LensNode.Text(
    visibleText(fields.string("text").orEmpty()),
    when (fields.string("style")) {
      "heading" -> TextStyle.HEADING
      "dim" -> TextStyle.DIM
      "label" -> TextStyle.LABEL
      "note" -> TextStyle.NOTE
      else -> TextStyle.BODY
    },
    fields.int("maxLines", 0, 100),
    fields.string("color"),
    fields.int("width", 0, 2000),
    if (fields.string("align") == "end") TextAlign.END else TextAlign.START,
    fields.boolean("grow") ?: true,
    fields.lineHeight(),
    fields.share("opacity", 1.0, 0.0..1.0),
    fields.boolean("bold") ?: false,
    fields.fontSize("fontSize"),
  )

  private fun dot(fields: JsonObject, color: String) = LensNode.Dot(color, fields.int("size", 8, 24, min = 2), fields.boolean("filled") ?: true)

  private fun progress(fields: JsonObject) = LensNode.Progress(
    (fields["segments"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.map { segment ->
      LensNode.Segment(segment.string("color") ?: "fg", ((segment["share"] as? JsonPrimitive)?.doubleOrNull?.takeIf { !it.isNaN() } ?: 0.0).coerceIn(SEGMENT_SHARES))
    },
    fields.optionalInt("gap", MAX_PROGRESS_GAP),
  )

  private fun item(fields: JsonObject) = LensNode.Item(
    title = visibleText(fields.string("title").orEmpty()),
    note = visibleText(fields.string("note").orEmpty()),
    dot = fields.string("dot")?.let { dot(fields, it) },
    rails = rails(fields),
    branch = fields.boolean("branch") ?: false,
    up = fields.boolean("up") ?: false,
    down = fields.boolean("down") ?: false,
    titleColor = fields.string("titleColor"),
    lineHeight = fields.lineHeight(),
    maxLines = fields.int("maxLines", ITEM_MAX_LINES, 100),
    noteMaxLines = fields.int("noteMaxLines", ITEM_MAX_LINES, 100),
    padding = fields.int("padding", ITEM_PADDING, 32),
    fontSize = fields.fontSize("fontSize"),
    noteFontSize = fields.fontSize("noteFontSize"),
  )

  private fun button(fields: JsonObject, depth: Int) = LensNode.Button(
    fields.string("id") ?: "",
    children(fields, depth),
    fields.boolean("selected") ?: false,
    fields.string("tooltip")?.let(::visibleText)?.ifBlank { null },
    menu(fields, "menu", checks = false),
    fields.boolean("joinAbove") ?: false,
    fields.boolean("joinBelow") ?: false,
  )

  private fun closeButton(fields: JsonObject) = LensNode.CloseButton(
    id(fields, "a close button"),
    fields.int("size", CLOSE_BUTTON_SIZE, 48, min = 8),
    fields.string("color"),
    fields.string("tooltip")?.let { oneLine(it, MAX_TOOLTIP) }?.ifBlank { null },
  )

  // The footer and a popup have nowhere to send the item, as for a button's menu, and a popup would close on the click in the list.
  private fun menuButton(fields: JsonObject, depth: Int): LensNode.MenuButton {
    val id = id(fields, "a menu button")
    if (slot == LensSlot.FOOTER) throw InvalidTree("a menu button does not fit the footer")
    if (slot == LensSlot.POPUP) throw InvalidTree("a menu button cannot show in a popup")
    val children = children(fields, depth)
    if (fillsPanel(LensNode.Column(children))) throw InvalidTree("a menu button cannot hold a terminal, a web view, a markdown view or a diff view")
    return LensNode.MenuButton(id, children, menu(fields, "items", checks = true), fields.string("tooltip")?.let { oneLine(it, MAX_TOOLTIP) }?.ifBlank { null })
  }

  private fun menu(fields: JsonObject, key: String, checks: Boolean): List<LensNode.MenuItem> =
    (fields[key] as? JsonArray).orEmpty().asSequence().mapNotNull { it as? JsonObject }.mapNotNull { item ->
      val id = item.string("id")?.ifBlank { null } ?: return@mapNotNull null
      val label = item.string("label")?.let { menuLabel(it) }?.ifEmpty { null } ?: return@mapNotNull null
      LensNode.MenuItem(id.take(MAX_TERMINAL_ID), label, checks && item.boolean("checked") == true)
    }.take(MAX_MENU_ITEMS).toList()

  // A terminal in the title row would get no height to draw in, and would still hold one of the lens's pseudo-terminals.
  private fun panel(fields: JsonObject, depth: Int): LensNode.Panel {
    if (depth != 1) throw InvalidTree("a panel can only be the root of the tree")
    val header = (fields["header"] as? JsonArray).orEmpty().map { node(it, depth + 1) }
    if (terminalIds(LensNode.Row(header)).isNotEmpty()) throw InvalidTree("a panel's header cannot hold a terminal")
    if (webViewIds(LensNode.Row(header)).isNotEmpty()) throw InvalidTree("a panel's header cannot hold a web view")
    if (markdownIds(LensNode.Row(header)).isNotEmpty()) throw InvalidTree("a panel's header cannot hold a markdown view")
    if (diffIds(LensNode.Row(header)).isNotEmpty()) throw InvalidTree("a panel's header cannot hold a diff view")
    val body = fields["body"]?.takeIf { it !is JsonNull }?.let { node(it, depth + 1) }
    return LensNode.Panel(header, body, fields.optionalInt("paddingX", 64), fields.optionalInt("paddingLeft", 64), fields.optionalInt("paddingRight", 64), fields.boolean("showTitle") ?: true)
  }

  // A part that takes the height left would get none in a header, and a second chevron in it would open nothing of its own.
  private fun disclosure(fields: JsonObject, depth: Int): LensNode.Disclosure {
    val id = fields.string("id")?.ifBlank { null }?.take(MAX_TERMINAL_ID) ?: throw InvalidTree("a disclosure needs an id")
    val header = children(fields, depth)
    val inside = LensNode.Column(header)
    if (fillsPanel(inside)) throw InvalidTree("a disclosure's header cannot hold a terminal, a web view, a markdown view or a diff view")
    if (idsOf(inside) { if (it is LensNode.Disclosure) it.id else null }.isNotEmpty()) throw InvalidTree("a disclosure's header cannot hold another disclosure")
    return LensNode.Disclosure(id, fields.boolean("open") ?: false, header, fields.int("padding", 0, 32))
  }

  private fun icon(fields: JsonObject): LensNode.Icon {
    val name = fields.string("name").orEmpty()
    val text = when {
      name in LENS_ICONS -> null
      isSvgIcon(name) -> svg(name) ?: throw InvalidTree("cannot read the icon \"${name.take(80)}\" in the lens's folder")
      else -> throw InvalidTree("unknown icon \"${name.take(40)}\"")
    }
    return LensNode.Icon(name, fields.int("size", 14, 48, min = 6), fields.string("color"), text, fields.share("opacity", 1.0, 0.0..1.0))
  }

  private fun terminal(fields: JsonObject): LensNode.Terminal {
    val id = fields.string("id")?.ifBlank { null }?.take(MAX_TERMINAL_ID) ?: throw InvalidTree("a terminal needs an id")
    fillers++
    if (terminals.add(id) && terminals.size > MAX_LENS_TERMINALS) throw InvalidTree("the tree has more than $MAX_LENS_TERMINALS terminals")
    return LensNode.Terminal(id)
  }

  private fun webView(fields: JsonObject): LensNode.WebView {
    val id = fields.string("id")?.ifBlank { null }?.take(MAX_TERMINAL_ID) ?: throw InvalidTree("a web view needs an id")
    fillers++
    if (webViews.add(id) && webViews.size > MAX_LENS_WEB_VIEWS) throw InvalidTree("the tree has more than $MAX_LENS_WEB_VIEWS web views")
    val colorScheme = when (fields.string("colorScheme")) {
      "light" -> ColorScheme.LIGHT
      "dark" -> ColorScheme.DARK
      else -> null
    }
    return LensNode.WebView(id, fields.string("url").orEmpty().take(MAX_URL), colorScheme)
  }

  private fun markdown(fields: JsonObject): LensNode.Markdown {
    val id = fields.string("id")?.ifBlank { null }?.take(MAX_TERMINAL_ID) ?: throw InvalidTree("a markdown view needs an id")
    fillers++
    if (++markdowns > MAX_LENS_MARKDOWNS) throw InvalidTree("the tree has more than $MAX_LENS_MARKDOWNS markdown view")
    val text = fields.string("text").orEmpty()
    return LensNode.Markdown(id, text.take(MAX_MARKDOWN_CHARS), cut = fields.boolean("cut") == true || text.length > MAX_MARKDOWN_CHARS)
  }

  private fun diff(fields: JsonObject): LensNode.Diff {
    val id = fields.string("id")?.ifBlank { null }?.take(MAX_TERMINAL_ID) ?: throw InvalidTree("a diff view needs an id")
    fillers++
    if (++diffs > MAX_LENS_DIFFS) throw InvalidTree("the tree has more than $MAX_LENS_DIFFS diff view")
    val text = fields.string("text").orEmpty()
    return LensNode.Diff(id, text.take(MAX_DIFF_CHARS), cut = fields.boolean("cut") == true || text.length > MAX_DIFF_CHARS)
  }

  private fun textField(fields: JsonObject): LensNode.TextField {
    if (slot != LensSlot.SIDEBAR && slot != LensSlot.POPUP) throw InvalidTree("a text field shows only in the sidebar or a popup")
    if (++this.fields > 1) throw InvalidTree("a tree holds one text field at most")
    val id = fields.string("id")?.ifBlank { null }?.take(MAX_TERMINAL_ID) ?: throw InvalidTree("a text field needs an id")
    return LensNode.TextField(id, fieldText(fields.string("value")), fieldText(fields.string("placeholder")), fields.fontSize("fontSize"))
  }

  private fun fieldText(text: String?): String = visibleText(text.orEmpty().take(MAX_TEXT_FIELD * 4)).take(MAX_TEXT_FIELD)

  private fun rails(fields: JsonObject): List<Boolean> =
    (fields["rails"] as? JsonArray).orEmpty().map { (it as? JsonPrimitive)?.booleanOrNull ?: false }.take(MAX_LENS_DEPTH)

  private fun children(fields: JsonObject, depth: Int): List<LensNode> =
    (fields["children"] as? JsonArray).orEmpty().map { node(it, depth + 1) }
}

private fun menuLabel(text: String): String = oneLine(text, MAX_MENU_LABEL)

// One line, as a menu item is: a line break in a label would make the item two rows tall.
private fun oneLine(text: String, longest: Int): String =
  visibleText(text.take(longest * 4)).map { if (it.isISOControl()) ' ' else it }.joinToString("").trim().take(longest)

private const val ITEM_MAX_LINES = 2

private const val MAX_PROGRESS_GAP = 16

// A share is read against the others of its bar, so it may be a count or a size in bytes; bounded so that their sum stays finite.
private val SEGMENT_SHARES = 0.0..1e15

private const val ITEM_PADDING = 4

private val TEXT_LINE_HEIGHTS = 0.8..3.0

private val TEXT_FONT_SIZES = 8..32

private fun JsonObject.lineHeight(): Double? =
  (get("lineHeight") as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.takeIf { !it.isNaN() }?.coerceIn(TEXT_LINE_HEIGHTS)

private fun JsonObject.fontSize(key: String): Int? =
  (get(key) as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull?.coerceIn(TEXT_FONT_SIZES)

private fun JsonObject.share(key: String, default: Double, range: ClosedFloatingPointRange<Double>): Double =
  ((get(key) as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.takeIf { !it.isNaN() } ?: default).coerceIn(range)

private fun JsonObject.string(key: String): String? = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun JsonObject.boolean(key: String): Boolean? = (get(key) as? JsonPrimitive)?.booleanOrNull

private fun JsonObject.optionalInt(key: String, max: Int): Int? = (get(key) as? JsonPrimitive)?.intOrNull?.coerceIn(0, max)

private fun JsonObject.int(key: String, default: Int, max: Int, min: Int = 0): Int =
  ((get(key) as? JsonPrimitive)?.intOrNull ?: default).coerceIn(min, max)
