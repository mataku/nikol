package io.github.mataku.nikol.mod

import io.github.mataku.nikol.terminal.visibleText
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

sealed interface ModNode {
  /** [paddingX] and [paddingY], when given, replace [padding] as in a [Row]; [grow] shares the height left in the column around it, as a [Scroll]'s does. */
  data class Column(
    val children: List<ModNode>,
    val gap: Int = 0,
    val padding: Int = 0,
    val paddingX: Int? = null,
    val paddingY: Int? = null,
    val grow: Int = 0,
    val paddingLeft: Int? = null,
    val paddingRight: Int? = null,
    val align: ColumnAlign = ColumnAlign.START,
  ) : ModNode

  /** [paddingX] and [paddingY], when given, replace [padding] on the left and right or the top and bottom, and [paddingLeft] and [paddingRight] replace either on their own side. */
  data class Row(
    val children: List<ModNode>,
    val gap: Int = 0,
    val padding: Int = 0,
    val height: Int = 0,
    val align: RowAlign = RowAlign.TOP,
    val paddingX: Int? = null,
    val paddingY: Int? = null,
    val paddingLeft: Int? = null,
    val paddingRight: Int? = null,
  ) : ModNode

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
  ) : ModNode

  data class Dot(val color: String, val size: Int = 8, val filled: Boolean = true) : ModNode

  data class Segment(val color: String, val share: Double)

  /** [gap] is the space between segments in dp; without it, one pixel. */
  data class Progress(val segments: List<Segment>, val gap: Int? = null) : ModNode

  /** [rails] holds, for each depth, whether a line runs down through this row. */
  data class Rail(val rails: List<Boolean>, val branch: Boolean = false) : ModNode

  /** [grow], when above 0, makes the list take its share of the space left along its parent, the height in a column and the width in a row, as the other parts with a [grow] do, rather than only what it holds. */
  data class Scroll(
    val children: List<ModNode>,
    val gap: Int = 0,
    val reveal: String? = null,
    val grow: Int = 0,
    val orientation: ScrollOrientation = ScrollOrientation.VERTICAL,
  ) : ModNode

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
  ) : ModNode

  data class MenuItem(val id: String, val label: String)

  /**
   * [menu] opens on a right click and sends `"menu"` with the button's id and the item's.
   * [joinAbove] and [joinBelow] square the corners on that side, so that the fills of buttons stacked one under another read as one.
   */
  data class Button(
    val id: String,
    val children: List<ModNode>,
    val selected: Boolean = false,
    val tooltip: String? = null,
    val menu: List<MenuItem> = emptyList(),
    val joinAbove: Boolean = false,
    val joinBelow: Boolean = false,
  ) : ModNode

  data class Spacer(val size: Int) : ModNode

  /** Takes the width left in a row, so that what follows it sits at the right end; nothing in a column. */
  data object Fill : ModNode

  data class Icon(val name: String, val size: Int = 14, val color: String? = null, val svg: String? = null, val opacity: Double = 1.0) : ModNode

  /** Turns in steps on a timer that nikol runs, so that a mod never redraws to animate it; [track] colours the ring it turns on. */
  /** [stroke] is the ring's width as a share of its [size]. */
  data class Spinner(val size: Int = 14, val color: String? = null, val track: String? = null, val stroke: Double = SPINNER_STROKE) : ModNode

  /** The icon nikol shows for a coding agent, by the `app` the state gives; nothing for an app nikol has no icon for. */
  data class AgentIcon(val app: String) : ModNode

  /** How long ago [since] was, such as `5m`, which nikol keeps current without the mod drawing again; empty under a minute. */
  data class Age(val since: Long, val color: String? = null) : ModNode

  data object Divider : ModNode

  /**
   * The root of a panel or side mod's tree: [header] goes into the title row after the mod's name, [body] below it.
   * The parts sit at the right end of the row unless a [Fill] among them takes the width between.
   */
  /**
   * [paddingX] is the space left and right of the body, and of the header too where the header sits on a row above the body, in a popup or the footer.
   * Not given, it is [PANEL_PADDING_X] in a panel or side mod and none in a popup or the footer, so that popups and footers already drawn with a panel keep their look.
   * [paddingLeft] and [paddingRight] replace it on their own side.
   */
  data class Panel(val header: List<ModNode>, val body: ModNode?, val paddingX: Int? = null, val paddingLeft: Int? = null, val paddingRight: Int? = null) : ModNode

  /**
   * A header whose [children] sit beside a chevron, pointing down when [open]; a click anywhere on it sends `"click"` with [id].
   * The mod holds whether it is open and puts what it opens after it, so nikol never holds the content.
   */
  data class Disclosure(val id: String, val open: Boolean, val children: List<ModNode>) : ModNode

  /** Shows [on] as the mod gave it; a click sends `"click"` with [id], and the mod flips its own value and draws again. */
  data class Switch(val id: String, val on: Boolean) : ModNode

  /** A terminal nikol runs for the mod, which learns its tty from a `"terminal"` event and hands it to a program of its own. */
  data class Terminal(val id: String) : ModNode

  /**
   * A web page; nikol loads [url] when it differs from the one the mod gave before, so a link followed in the page stays.
   * [colorScheme] is what the page's `prefers-color-scheme` answers; without it the page follows the window.
   */
  data class WebView(val id: String, val url: String, val colorScheme: ColorScheme? = null) : ModNode

  /** A Markdown document that scrolls by itself; [cut] says the mod's text was longer than nikol keeps. The view keeps its scroll while [id] stays. */
  data class Markdown(val id: String, val text: String, val cut: Boolean = false) : ModNode

  /**
   * A field to type one line into, only in the sidebar and in a popup: it takes the keyboard when it shows, and shows [placeholder] while empty.
   * In the sidebar it starts with [value] selected, and Enter or leaving it sends `"submit"` with [id] and the text, and Escape sends `"cancel"`.
   * In a popup it starts with the cursor after [value], sends `"change"` with [id] and the text as it changes, and leaves Enter and Escape to the popup.
   */
  data class TextField(val id: String, val value: String, val placeholder: String = "") : ModNode

  data class Choice(val id: String, val label: String)

  data class Tabs(val id: String, val selected: String?, val items: List<Choice>) : ModNode

  data class Select(val id: String, val selected: String?, val items: List<Choice>) : ModNode

  data class Checkbox(val id: String, val checked: Boolean, val label: String = "") : ModNode

  data class Badge(val text: String, val color: String? = null, val filled: Boolean = false) : ModNode

  data class Card(val children: List<ModNode>, val padding: Int = CARD_PADDING, val gap: Int = 0) : ModNode

  data class CircularProgress(val value: Double, val size: Int = 14, val color: String? = null, val track: String? = null, val stroke: Double = SPINNER_STROKE) : ModNode

  data class Slider(val id: String, val value: Int, val min: Int = 0, val max: Int = 100, val step: Int = 1) : ModNode

  data class Link(val text: String, val url: String?) : ModNode
}

const val SPINNER_STROKE = 0.16

const val CARD_PADDING = 12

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

fun terminalIds(node: ModNode): Set<String> = idsOf(node) { (it as? ModNode.Terminal)?.id }

fun webViewIds(node: ModNode): Set<String> = idsOf(node) { (it as? ModNode.WebView)?.id }

fun markdownIds(node: ModNode): Set<String> = idsOf(node) { (it as? ModNode.Markdown)?.id }

fun textFieldIds(node: ModNode): Set<String> = idsOf(node) { (it as? ModNode.TextField)?.id }

fun hasSpinner(node: ModNode): Boolean = idsOf(node) { if (it is ModNode.Spinner) "" else null }.isNotEmpty()

/** Whether [node] holds a part that takes the height left, which makes it fill its panel. */
fun fillsPanel(node: ModNode): Boolean = terminalIds(node).isNotEmpty() || webViewIds(node).isNotEmpty() || markdownIds(node).isNotEmpty()

private fun idsOf(node: ModNode, idOf: (ModNode) -> String?): Set<String> = buildSet {
  fun visit(node: ModNode) {
    idOf(node)?.let(::add)
    when (node) {
      is ModNode.Column -> node.children.forEach(::visit)
      is ModNode.Row -> node.children.forEach(::visit)
      is ModNode.Scroll -> node.children.forEach(::visit)
      is ModNode.Button -> node.children.forEach(::visit)
      is ModNode.Disclosure -> node.children.forEach(::visit)
      is ModNode.Card -> node.children.forEach(::visit)
      is ModNode.Panel -> {
        node.header.forEach(::visit)
        node.body?.let(::visit)
      }
      else -> Unit
    }
  }
  visit(node)
}

sealed interface ModTree {
  data object Hidden : ModTree

  /** The mod returned the same tree as last time. */
  data object Unchanged : ModTree

  data class Shown(val node: ModNode) : ModTree

  data class Invalid(val message: String) : ModTree
}

const val MAX_MOD_DEPTH = 16
const val MAX_MOD_NODES = 2_000

// The same as the title row's inset, so that a body which keeps it starts where the mod's name does.
const val PANEL_PADDING_X = 16

// Each is a pseudo-terminal, of which the system has a few hundred for every program: a mod naming a new one on each render would use them up.
const val MAX_MOD_TERMINALS = 4

// Each web view starts a WebKit content process of its own.
const val MAX_MOD_WEB_VIEWS = 2

// One document per tree keeps the parse and the drawing of a tree within what one long file costs.
const val MAX_MOD_MARKDOWNS = 1
private const val MAX_URL = 2_048

/** The most items a button's menu keeps: a menu taller than the window would hide its last items. */
const val MAX_MENU_ITEMS = 16
private const val MAX_MENU_LABEL = 60
private const val MAX_APP = 40
private const val MAX_GROW = 10
private const val MAX_TERMINAL_ID = 100

fun modTree(reply: String, slot: ModSlot = ModSlot.RIGHT, svg: (String) -> String? = { null }): ModTree {
  val root = try {
    Json.parseToJsonElement(reply) as? JsonObject
  } catch (e: IllegalArgumentException) {
    null
  } ?: return ModTree.Invalid("the reply is not a JSON object")
  if ((root["same"] as? JsonPrimitive)?.booleanOrNull == true) return ModTree.Unchanged
  val tree = root["tree"] ?: JsonNull
  if (tree is JsonNull) return ModTree.Hidden
  return try {
    ModTree.Shown(Reader(svg, slot).node(tree, depth = 1))
  } catch (e: InvalidTree) {
    ModTree.Invalid(e.message ?: "invalid tree")
  }
}

private class InvalidTree(message: String) : Exception(message)

private class Reader(private val svg: (String) -> String?, private val slot: ModSlot) {
  private var nodes = 0
  private var fields = 0
  private val terminals = HashSet<String>()
  private val webViews = HashSet<String>()
  private var markdowns = 0

  // Every terminal, web view and Markdown view read so far, repeats included, so that a part can tell whether its children held one without walking them again.
  private var fillers = 0

  fun node(element: JsonElement, depth: Int): ModNode {
    if (depth > MAX_MOD_DEPTH) throw InvalidTree("the tree is deeper than $MAX_MOD_DEPTH")
    if (++nodes > MAX_MOD_NODES) throw InvalidTree("the tree has more than $MAX_MOD_NODES nodes")
    val fields = element as? JsonObject ?: throw InvalidTree("a node is not an object")
    return when (val type = fields.string("type")) {
      "column" -> ModNode.Column(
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
      )
      "row" -> ModNode.Row(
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
      "rail" -> ModNode.Rail(rails(fields), fields.boolean("branch") ?: false)
      "scroll" -> scroll(fields, depth)
      "item" -> item(fields)
      "button" -> button(fields, depth)
      "spacer" -> ModNode.Spacer(fields.int("size", 0, 200))
      "fill" -> ModNode.Fill
      "icon" -> icon(fields)
      "spinner" -> ModNode.Spinner(fields.int("size", 14, 48, min = 6), fields.string("color"), fields.string("track"), fields.share("stroke", SPINNER_STROKE, SPINNER_STROKES))
      "agentIcon" -> ModNode.AgentIcon(fields.string("app").orEmpty().take(MAX_APP))
      "age" -> ModNode.Age((fields["since"] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull ?: throw InvalidTree("an age needs since, a time in milliseconds"), fields.string("color"))
      "divider" -> ModNode.Divider
      "panel" -> panel(fields, depth)
      "disclosure" -> disclosure(fields, depth)
      "switch" -> ModNode.Switch(fields.string("id")?.ifBlank { null } ?: throw InvalidTree("a switch needs an id"), fields.boolean("on") ?: false)
      "terminal" -> terminal(fields)
      "webview" -> webView(fields)
      "markdown" -> markdown(fields)
      "textField" -> textField(fields)
      "tabs" -> tabs(fields)
      "select" -> select(fields)
      "checkbox" -> ModNode.Checkbox(
        id(fields, "a checkbox"),
        fields.boolean("checked") ?: false,
        oneLine(fields.string("label").orEmpty(), MAX_CHECKBOX_LABEL),
      )
      "badge" -> ModNode.Badge(oneLine(fields.string("text").orEmpty(), MAX_BADGE), fields.string("color"), fields.boolean("filled") ?: false)
      "card" -> card(fields, depth)
      "circularProgress" -> ModNode.CircularProgress(
        fields.share("value", 0.0, 0.0..1.0),
        fields.int("size", 14, 48, min = 8),
        fields.string("color"),
        fields.string("track"),
        fields.share("stroke", SPINNER_STROKE, SPINNER_STROKES),
      )
      "slider" -> slider(fields)
      "link" -> link(fields)
      else -> throw InvalidTree("unknown component \"${type.orEmpty().take(40)}\"")
    }
  }

  private fun scroll(fields: JsonObject, depth: Int): ModNode.Scroll {
    val orientation = if (fields.string("orientation") == "horizontal") ScrollOrientation.HORIZONTAL else ScrollOrientation.VERTICAL
    val before = fillers
    val children = children(fields, depth)
    // A part that takes the space left would have no end to fill along a row that scrolls without end.
    if (orientation == ScrollOrientation.HORIZONTAL && fillers > before) {
      throw InvalidTree("a horizontal scroll cannot hold a terminal, a web view or a markdown view")
    }
    return ModNode.Scroll(children, fields.int("gap", 0, 64), fields.string("reveal"), fields.int("grow", 0, MAX_GROW), orientation)
  }

  private fun tabs(fields: JsonObject): ModNode.Tabs {
    val id = id(fields, "tabs")
    if (slot == ModSlot.FOOTER) throw InvalidTree("tabs do not fit the footer")
    return ModNode.Tabs(id, fields.string("selected"), choices(fields, MAX_TABS, MAX_TAB_LABEL))
  }

  // A popup closes on a click outside it, and the list a select opens lies outside it.
  private fun select(fields: JsonObject): ModNode.Select {
    val id = id(fields, "a select")
    if (slot == ModSlot.FOOTER) throw InvalidTree("a select does not fit the footer")
    if (slot == ModSlot.POPUP) throw InvalidTree("a select cannot show in a popup")
    return ModNode.Select(id, fields.string("selected"), choices(fields, MAX_SELECT_ITEMS, MAX_MENU_LABEL))
  }

  private fun card(fields: JsonObject, depth: Int): ModNode.Card {
    if (slot == ModSlot.FOOTER) throw InvalidTree("a card does not fit the footer")
    val before = fillers
    val children = children(fields, depth)
    if (fillers > before) throw InvalidTree("a card cannot hold a terminal, a web view or a markdown view")
    return ModNode.Card(children, fields.int("padding", CARD_PADDING, 32), fields.int("gap", 0, 64))
  }

  private fun slider(fields: JsonObject): ModNode.Slider {
    val id = id(fields, "a slider")
    val min = fields.int("min", 0, MAX_SLIDER, min = -MAX_SLIDER)
    val max = fields.int("max", 100, MAX_SLIDER, min = -MAX_SLIDER).takeIf { it > min } ?: (min + 1)
    val step = fields.int("step", 1, max - min, min = 1).coerceAtLeast((max - min + MAX_SLIDER_STEPS - 1) / MAX_SLIDER_STEPS)
    val given = fields.int("value", min, max, min = min)
    val value = (min + (given - min + step / 2) / step * step).let { if (it > max) it - step else it }
    return ModNode.Slider(id, value, min, max, step)
  }

  private fun link(fields: JsonObject): ModNode.Link {
    val url = fields.string("url")?.takeIf { it.length <= MAX_URL && it.startsWith("https://") }?.let(::visibleText)
    val text = oneLine(fields.string("text").orEmpty(), MAX_LINK_TEXT).ifEmpty { oneLine(url.orEmpty(), MAX_LINK_TEXT) }
    return ModNode.Link(text, url)
  }

  private fun choices(fields: JsonObject, most: Int, longest: Int): List<ModNode.Choice> =
    (fields["items"] as? JsonArray).orEmpty().asSequence().mapNotNull { it as? JsonObject }.mapNotNull { item ->
      val id = item.string("id")?.ifBlank { null } ?: return@mapNotNull null
      val label = item.string("label")?.let { oneLine(it, longest) }?.ifEmpty { null } ?: return@mapNotNull null
      ModNode.Choice(id.take(MAX_TERMINAL_ID), label)
    }.take(most).toList()

  private fun id(fields: JsonObject, what: String): String =
    fields.string("id")?.ifBlank { null }?.take(MAX_TERMINAL_ID) ?: throw InvalidTree("$what ${if (what == "tabs") "need" else "needs"} an id")

  private fun text(fields: JsonObject) = ModNode.Text(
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
  )

  private fun dot(fields: JsonObject, color: String) = ModNode.Dot(color, fields.int("size", 8, 24, min = 2), fields.boolean("filled") ?: true)

  private fun progress(fields: JsonObject) = ModNode.Progress(
    (fields["segments"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.map { segment ->
      ModNode.Segment(segment.string("color") ?: "fg", ((segment["share"] as? JsonPrimitive)?.doubleOrNull ?: 0.0).coerceIn(0.0, 1.0))
    },
    fields.optionalInt("gap", MAX_PROGRESS_GAP),
  )

  private fun item(fields: JsonObject) = ModNode.Item(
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
  )

  private fun button(fields: JsonObject, depth: Int) = ModNode.Button(
    fields.string("id") ?: "",
    children(fields, depth),
    fields.boolean("selected") ?: false,
    fields.string("tooltip")?.let(::visibleText)?.ifBlank { null },
    menu(fields),
    fields.boolean("joinAbove") ?: false,
    fields.boolean("joinBelow") ?: false,
  )

  private fun menu(fields: JsonObject): List<ModNode.MenuItem> =
    (fields["menu"] as? JsonArray).orEmpty().asSequence().mapNotNull { it as? JsonObject }.mapNotNull { item ->
      val id = item.string("id")?.ifBlank { null } ?: return@mapNotNull null
      val label = item.string("label")?.let { menuLabel(it) }?.ifEmpty { null } ?: return@mapNotNull null
      ModNode.MenuItem(id.take(MAX_TERMINAL_ID), label)
    }.take(MAX_MENU_ITEMS).toList()

  // A terminal in the title row would get no height to draw in, and would still hold one of the mod's pseudo-terminals.
  private fun panel(fields: JsonObject, depth: Int): ModNode.Panel {
    if (depth != 1) throw InvalidTree("a panel can only be the root of the tree")
    val header = (fields["header"] as? JsonArray).orEmpty().map { node(it, depth + 1) }
    if (terminalIds(ModNode.Row(header)).isNotEmpty()) throw InvalidTree("a panel's header cannot hold a terminal")
    if (webViewIds(ModNode.Row(header)).isNotEmpty()) throw InvalidTree("a panel's header cannot hold a web view")
    if (markdownIds(ModNode.Row(header)).isNotEmpty()) throw InvalidTree("a panel's header cannot hold a markdown view")
    val body = fields["body"]?.takeIf { it !is JsonNull }?.let { node(it, depth + 1) }
    return ModNode.Panel(header, body, fields.optionalInt("paddingX", 64), fields.optionalInt("paddingLeft", 64), fields.optionalInt("paddingRight", 64))
  }

  // A part that takes the height left would get none in a header, and a second chevron in it would open nothing of its own.
  private fun disclosure(fields: JsonObject, depth: Int): ModNode.Disclosure {
    val id = fields.string("id")?.ifBlank { null }?.take(MAX_TERMINAL_ID) ?: throw InvalidTree("a disclosure needs an id")
    val header = children(fields, depth)
    val inside = ModNode.Column(header)
    if (fillsPanel(inside)) throw InvalidTree("a disclosure's header cannot hold a terminal, a web view or a markdown view")
    if (idsOf(inside) { if (it is ModNode.Disclosure) it.id else null }.isNotEmpty()) throw InvalidTree("a disclosure's header cannot hold another disclosure")
    return ModNode.Disclosure(id, fields.boolean("open") ?: false, header)
  }

  private fun icon(fields: JsonObject): ModNode.Icon {
    val name = fields.string("name").orEmpty()
    val text = when {
      name in MOD_ICONS -> null
      isSvgIcon(name) -> svg(name) ?: throw InvalidTree("cannot read the icon \"${name.take(80)}\" in the mod's folder")
      else -> throw InvalidTree("unknown icon \"${name.take(40)}\"")
    }
    return ModNode.Icon(name, fields.int("size", 14, 48, min = 6), fields.string("color"), text, fields.share("opacity", 1.0, 0.0..1.0))
  }

  private fun terminal(fields: JsonObject): ModNode.Terminal {
    val id = fields.string("id")?.ifBlank { null }?.take(MAX_TERMINAL_ID) ?: throw InvalidTree("a terminal needs an id")
    fillers++
    if (terminals.add(id) && terminals.size > MAX_MOD_TERMINALS) throw InvalidTree("the tree has more than $MAX_MOD_TERMINALS terminals")
    return ModNode.Terminal(id)
  }

  private fun webView(fields: JsonObject): ModNode.WebView {
    val id = fields.string("id")?.ifBlank { null }?.take(MAX_TERMINAL_ID) ?: throw InvalidTree("a web view needs an id")
    fillers++
    if (webViews.add(id) && webViews.size > MAX_MOD_WEB_VIEWS) throw InvalidTree("the tree has more than $MAX_MOD_WEB_VIEWS web views")
    val colorScheme = when (fields.string("colorScheme")) {
      "light" -> ColorScheme.LIGHT
      "dark" -> ColorScheme.DARK
      else -> null
    }
    return ModNode.WebView(id, fields.string("url").orEmpty().take(MAX_URL), colorScheme)
  }

  private fun markdown(fields: JsonObject): ModNode.Markdown {
    val id = fields.string("id")?.ifBlank { null }?.take(MAX_TERMINAL_ID) ?: throw InvalidTree("a markdown view needs an id")
    fillers++
    if (++markdowns > MAX_MOD_MARKDOWNS) throw InvalidTree("the tree has more than $MAX_MOD_MARKDOWNS markdown view")
    val text = fields.string("text").orEmpty()
    return ModNode.Markdown(id, text.take(MAX_MARKDOWN_CHARS), cut = fields.boolean("cut") == true || text.length > MAX_MARKDOWN_CHARS)
  }

  private fun textField(fields: JsonObject): ModNode.TextField {
    if (slot != ModSlot.SIDEBAR && slot != ModSlot.POPUP) throw InvalidTree("a text field shows only in the sidebar or a popup")
    if (++this.fields > 1) throw InvalidTree("a tree holds one text field at most")
    val id = fields.string("id")?.ifBlank { null }?.take(MAX_TERMINAL_ID) ?: throw InvalidTree("a text field needs an id")
    return ModNode.TextField(id, fieldText(fields.string("value")), fieldText(fields.string("placeholder")))
  }

  private fun fieldText(text: String?): String = visibleText(text.orEmpty().take(MAX_TEXT_FIELD * 4)).take(MAX_TEXT_FIELD)

  private fun rails(fields: JsonObject): List<Boolean> =
    (fields["rails"] as? JsonArray).orEmpty().map { (it as? JsonPrimitive)?.booleanOrNull ?: false }.take(MAX_MOD_DEPTH)

  private fun children(fields: JsonObject, depth: Int): List<ModNode> =
    (fields["children"] as? JsonArray).orEmpty().map { node(it, depth + 1) }
}

private fun menuLabel(text: String): String = oneLine(text, MAX_MENU_LABEL)

// One line, as a menu item is: a line break in a label would make the item two rows tall.
private fun oneLine(text: String, longest: Int): String =
  visibleText(text.take(longest * 4)).map { if (it.isISOControl()) ' ' else it }.joinToString("").trim().take(longest)

private const val ITEM_MAX_LINES = 2

private const val MAX_PROGRESS_GAP = 16

private const val ITEM_PADDING = 4

private val TEXT_LINE_HEIGHTS = 0.8..3.0

private fun JsonObject.lineHeight(): Double? =
  (get("lineHeight") as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.takeIf { !it.isNaN() }?.coerceIn(TEXT_LINE_HEIGHTS)

private fun JsonObject.share(key: String, default: Double, range: ClosedFloatingPointRange<Double>): Double =
  ((get(key) as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.takeIf { !it.isNaN() } ?: default).coerceIn(range)

private fun JsonObject.string(key: String): String? = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun JsonObject.boolean(key: String): Boolean? = (get(key) as? JsonPrimitive)?.booleanOrNull

private fun JsonObject.optionalInt(key: String, max: Int): Int? = (get(key) as? JsonPrimitive)?.intOrNull?.coerceIn(0, max)

private fun JsonObject.int(key: String, default: Int, max: Int, min: Int = 0): Int =
  ((get(key) as? JsonPrimitive)?.intOrNull ?: default).coerceIn(min, max)
