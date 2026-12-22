package io.github.mataku.nikol.lens.runtime.ui.golden

import io.github.mataku.nikol.lens.runtime.ColumnAlign
import io.github.mataku.nikol.lens.runtime.LensNode
import io.github.mataku.nikol.lens.runtime.LensNode.Badge
import io.github.mataku.nikol.lens.runtime.LensNode.Button
import io.github.mataku.nikol.lens.runtime.LensNode.Card
import io.github.mataku.nikol.lens.runtime.LensNode.Checkbox
import io.github.mataku.nikol.lens.runtime.LensNode.Choice
import io.github.mataku.nikol.lens.runtime.LensNode.Column
import io.github.mataku.nikol.lens.runtime.LensNode.Dot
import io.github.mataku.nikol.lens.runtime.LensNode.Icon
import io.github.mataku.nikol.lens.runtime.LensNode.Item
import io.github.mataku.nikol.lens.runtime.LensNode.Row
import io.github.mataku.nikol.lens.runtime.LensNode.Segment
import io.github.mataku.nikol.lens.runtime.LensNode.Text
import io.github.mataku.nikol.lens.runtime.RowAlign
import io.github.mataku.nikol.lens.runtime.ScrollOrientation
import io.github.mataku.nikol.lens.runtime.TextAlign
import io.github.mataku.nikol.lens.runtime.TextStyle
import kotlin.test.Test

/** Each lens component in its main states, drawn in a panel and compared with the picture recorded in `lens/runtime/src/jvmTest/snapshots/`. */
class LensComponentGoldenTest {
  private val statuses = listOf("dim", "status.pending", "status.inProgress", "status.blocked", "status.done", "status.error")

  private fun label(text: String) = Text(text, style = TextStyle.LABEL)

  private fun column(vararg children: LensNode, gap: Int = 8) = Column(children.toList(), gap = gap)

  private val minute = 60_000L

  @Test
  fun column() = golden(
    "column",
    240,
    column(
      label("gap 8, padding 8"),
      Column(listOf(Text("One"), Text("Two"), Text("Three")), gap = 8, padding = 8),
      label("align start, center, end"),
      Column(listOf(Dot("status.done", size = 10)), align = ColumnAlign.START),
      Column(listOf(Dot("status.done", size = 10)), align = ColumnAlign.CENTER),
      Column(listOf(Dot("status.done", size = 10)), align = ColumnAlign.END),
    ),
  )

  @Test
  fun row() = golden(
    "row",
    200,
    column(
      label("align top, center, bottom"),
      *RowAlign.entries.map { align ->
        Row(listOf(Column(listOf(Text("tall"), Text("child"))), Dot("status.inProgress", size = 10), Text(align.name.lowercase())), gap = 8, align = align)
      }.toTypedArray(),
    ),
  )

  @Test
  fun spacerAndFill() = golden(
    "spacer-fill",
    160,
    column(
      Row(listOf(Text("start"), LensNode.Fill, Text("end", grow = false))),
      Row(listOf(Dot("status.done"), LensNode.Spacer(24), Dot("status.blocked"))),
      Column(listOf(Text("above"), LensNode.Spacer(16), Text("below"))),
    ),
  )

  @Test
  fun scroll() = golden(
    "scroll",
    280,
    column(
      label("Horizontal"),
      LensNode.Scroll((1..12).map { Badge("chip $it") }, gap = 8, orientation = ScrollOrientation.HORIZONTAL),
      label("Vertical"),
      LensNode.Scroll((1..12).map { Item("Row $it", dot = Dot(if (it % 3 == 1) "status.done" else "dim", size = 10)) }, grow = 1),
    ).copy(grow = 1),
  )

  @Test
  fun divider() = golden("divider", 100, column(Text("Above"), LensNode.Divider(), Text("Below")))

  @Test
  fun verticalDivider() = golden("divider-vertical", 70, LensNode.Row(listOf(Text("Left", grow = false), LensNode.Divider(vertical = true), Text("Right", grow = false)), gap = 8))

  @Test
  fun card() = golden(
    "card",
    240,
    column(
      Card(
        listOf(label("Notifications"), Row(listOf(Text("Notify when an agent waits"), LensNode.Fill, LensNode.Switch("notify", true)), align = RowAlign.CENTER)),
        gap = 8,
      ),
      Card(
        listOf(Item("Build", note = "passed 2m ago", dot = Dot("status.done", size = 10)), Item("Deploy", note = "waiting", dot = Dot("status.blocked", size = 10))),
        padding = 8,
      ),
      gap = 12,
    ),
  )

  @Test
  fun panel() = golden(
    "panel",
    120,
    LensNode.Panel(
      header = listOf(Badge("3", color = "status.inProgress", filled = true), Button("add", listOf(Icon("plus"))), Button("clear", listOf(Icon("reload")))),
      body = column(Text("The header sits in the title row."), Text("Added 3 times", style = TextStyle.DIM)),
    ),
  )

  @Test
  fun text() = golden(
    "text",
    280,
    column(
      Text("heading", style = TextStyle.HEADING),
      Text("body, the default style"),
      Text("dim", style = TextStyle.DIM),
      Text("LABEL", style = TextStyle.LABEL),
      Text("note, as the message under an agent's name", style = TextStyle.NOTE),
      Text("bold, in status.done", bold = true, color = "status.done"),
      Text("opacity 0.5", opacity = 0.5),
      Text("fontSize: 18", fontSize = 18),
      Text("A long line that is cut at one line ends in an ellipsis", maxLines = 1),
      Row(listOf(Text("width: 80 cuts this text", width = 80, maxLines = 1), Text("end", align = TextAlign.END))),
      gap = 6,
    ),
  )

  @Test
  fun badge() = golden(
    "badge",
    260,
    column(
      label("Outlined"),
      *statuses.chunked(3).map { part -> Row(part.map { Badge(it.removePrefix("status."), color = it) }, gap = 4) }.toTypedArray(),
      label("Filled"),
      *statuses.chunked(3).map { part -> Row(part.map { Badge(it.removePrefix("status."), color = it, filled = true) }, gap = 4) }.toTypedArray(),
      label("No color"),
      Row(listOf(Badge("plain"), Badge("plain", filled = true)), gap = 4),
    ),
  )

  @Test
  fun link() = golden(
    "link",
    100,
    column(LensNode.Link("Nikol on GitHub", "https://github.com/mataku/nikol"), LensNode.Link("a file link, drawn as plain text", "file:///etc/hosts")),
  )

  @Test
  fun markdown() = golden(
    "markdown",
    460,
    LensNode.Markdown(
      "notes",
      """
      |# Release notes
      |
      |Some **bold**, some *emphasis* and some `code`.
      |
      |- [x] Draw lenses in the browser
      |- [ ] Publish the catalog
      |
      |> Text from a file is drawn, never run.
      |
      || Part | Where |
      ||---|---|
      || `ui.switch` | Inputs |
      || `ui.badge` | Text |
      |
      |---
      |
      |```js
      |ui.switch("wifi", on)
      |```
      """.trimMargin(),
    ),
    before = LensNode.Markdown("notes", ""),
  )

  @Test
  fun diff() = golden(
    "diff",
    300,
    LensNode.Diff(
      "src/greet.go",
      """
      |diff --git a/src/greet.go b/src/greet.go
      |index 3b18e51..a1f2c09 100644
      |--- a/src/greet.go
      |+++ b/src/greet.go
      |@@ -8,5 +8,7 @@ func greet(name string) string {
      | ${"\t"}if name == "" {
      |-${"\t"}${"\t"}return "Hello"
      |+${"\t"}${"\t"}return "こんにちは"
      | ${"\t"}}
      |+${"\t"}// A long line wraps, and its colour reaches the bottom of the row it takes up in the narrow side panel.
      | ${"\t"}return fmt.Sprintf("Hello, %s", name)
      | }
      |+var admin = "user${"\u202E"} // hidden"
      |""".trimMargin(),
    ),
    before = LensNode.Diff("src/greet.go", ""),
  )

  @Test
  fun button() = golden(
    "button",
    160,
    column(
      Button("count", listOf(Text("A plain button"))),
      label("Selected buttons joined into one block"),
      Column(
        listOf(
          Button("inbox", listOf(Text("Inbox")), selected = true, joinBelow = true),
          Button("today", listOf(Text("Today")), selected = true, joinAbove = true),
          Button("done", listOf(Text("Done"))),
        ),
      ),
    ),
  )

  @Test
  fun switch() = golden(
    "switch",
    100,
    column(
      Row(listOf(Text("On"), LensNode.Fill, LensNode.Switch("on", true)), align = RowAlign.CENTER),
      Row(listOf(Text("Off"), LensNode.Fill, LensNode.Switch("off", false)), align = RowAlign.CENTER),
    ),
  )

  @Test
  fun checkbox() = golden(
    "checkbox",
    120,
    column(
      Checkbox("checked", true, "Checked"),
      Checkbox("unchecked", false, "Unchecked"),
      Row(listOf(Checkbox("bare-on", true), Checkbox("bare-off", false)), gap = 8),
    ),
  )

  @Test
  fun slider() = golden(
    "slider",
    140,
    column(
      LensNode.Slider("min", 0),
      LensNode.Slider("middle", 40, step = 5),
      LensNode.Slider("max", 100),
      LensNode.Slider("negative", -3, min = -10, max = 10),
    ),
  )

  private val filters = listOf(Choice("all", "All"), Choice("running", "Running"), Choice("waiting", "Waiting"))

  @Test
  fun tabs() = golden(
    "tabs",
    160,
    column(LensNode.Tabs("first", "all", filters), LensNode.Tabs("middle", "running", filters), LensNode.Tabs("none", null, filters)),
  )

  @Test
  fun menuButton() = golden(
    "menu-button",
    60,
    column(
      Row(
        listOf(
          Text("Files", style = TextStyle.LABEL),
          LensNode.Fill,
          LensNode.MenuButton("order", listOf(Icon("sort", size = 24)), listOf(LensNode.MenuItem("name", "Name", checked = true), LensNode.MenuItem("date", "Date modified"))),
        ),
        align = RowAlign.CENTER,
      ),
    ),
  )

  @Test
  fun select() = golden(
    "select",
    100,
    column(
      Row(listOf(Text("Sort by"), LensNode.Fill, LensNode.Select("sort", "date", listOf(Choice("name", "Name"), Choice("date", "Date modified")))), align = RowAlign.CENTER),
      Row(listOf(Text("Nothing chosen"), LensNode.Fill, LensNode.Select("empty", null, listOf(Choice("a", "A")))), align = RowAlign.CENTER),
    ),
  )

  @Test
  fun disclosure() = golden(
    "disclosure",
    210,
    column(
      LensNode.Disclosure("open", true, listOf(Text("Open", style = TextStyle.LABEL))),
      Item("Parse the config", dot = Dot("status.done", size = 10)),
      LensNode.Disclosure(
        "closed",
        false,
        listOf(label("Closed"), LensNode.Progress(listOf(Segment("status.done", 3.0), Segment("dim", 2.0))), Text("3 of 5 done", style = TextStyle.NOTE)),
      ),
      LensNode.Disclosure("padded", false, listOf(label("Padded"), Text("4dp on every side", style = TextStyle.NOTE)), padding = 4),
    ),
  )

  @Test
  fun dot() = golden(
    "dot",
    100,
    column(
      Row(statuses.map { Dot(it, size = 10) }, gap = 8),
      Row(statuses.map { Dot(it, size = 10, filled = false) }, gap = 8),
      Row(listOf(Dot("status.done", size = 4), Dot("status.done"), Dot("status.done", size = 12), Dot("status.done", size = 16)), gap = 8, align = RowAlign.CENTER),
    ),
  )

  @Test
  fun item() = golden(
    "item",
    380,
    Column(
      listOf(
        Item("nikol", dot = Dot("status.inProgress", size = 10)),
        Item("Claude Code", note = "editing LensPanelView.kt", dot = Dot("status.inProgress", size = 10), rails = listOf(false), branch = true, down = true),
        Item("Codex", note = "waiting for approval", dot = Dot("status.blocked", size = 10), rails = listOf(false), up = true, down = true),
        Item("worker: tests", note = "done", dot = Dot("status.done", size = 10), rails = listOf(false, true), branch = true),
        Item("zsh", dot = Dot("dim", size = 10, filled = false), rails = listOf(false), up = true),
        Item("A title long enough to wrap onto a second line in the panel", note = "and a note", titleColor = "status.error"),
        Button(
          "plan",
          listOf(
            Item("Read the plan", dot = Dot("status.done", size = 10), down = true),
            Item("Draw it", dot = Dot("status.pending", size = 10, filled = false), up = true),
          ),
          selected = true,
        ),
      ),
    ),
  )

  @Test
  fun progress() = golden(
    "progress",
    120,
    column(
      LensNode.Progress(listOf(Segment("status.done", 4.0), Segment("dim", 6.0))),
      label("gap 4"),
      LensNode.Progress(listOf(Segment("status.done", 5.0), Segment("status.inProgress", 2.0), Segment("status.blocked", 1.0), Segment("dim", 2.0)), gap = 4),
      LensNode.Progress(listOf(Segment("status.error", 1.0))),
    ),
  )

  @Test
  fun closeButton() = golden(
    "close-button",
    100,
    Row(
      listOf(LensNode.CloseButton("default"), LensNode.CloseButton("larger", size = 32, color = "status.error")),
      gap = 8,
      align = RowAlign.CENTER,
    ),
  )

  @Test
  fun circularProgress() = golden(
    "circular-progress",
    100,
    Row(
      listOf(0.0, 0.25, 0.5, 0.75, 1.0).map { LensNode.CircularProgress(it, size = 20, color = "status.done") } +
        LensNode.CircularProgress(0.6, size = 32, color = "status.inProgress", track = "dim", stroke = 0.25),
      gap = 8,
      align = RowAlign.CENTER,
    ),
  )

  @Test
  fun spinner() = golden(
    "spinner",
    100,
    Row(
      listOf(LensNode.Spinner(), LensNode.Spinner(20, color = "status.inProgress"), LensNode.Spinner(32, color = "status.done", track = "dim", stroke = 0.25)),
      gap = 8,
      align = RowAlign.CENTER,
    ),
  )

  @Test
  fun age() = golden(
    "age",
    140,
    column(
      *listOf("Just now" to 0L, "Edited" to 5 * minute, "Reviewed" to 120 * minute, "Created" to 3 * 24 * 60 * minute).map { (text, ago) ->
        Row(listOf(Text(text), LensNode.Fill, LensNode.Age(GOLDEN_NOW - ago)), align = RowAlign.CENTER)
      }.toTypedArray(),
      Row(listOf(Text("In a color"), LensNode.Fill, LensNode.Age(GOLDEN_NOW - 7 * minute, color = "status.blocked")), align = RowAlign.CENTER),
    ),
  )

  @Test
  fun icon() = golden(
    "icon",
    200,
    column(
      *listOf("play", "stop", "reload", "branch", "plus", "sort").map { Row(listOf(Icon(it), Text(it)), gap = 8, align = RowAlign.CENTER) }.toTypedArray(),
      Row(listOf(Icon("play", size = 20, color = "status.done"), Icon("stop", size = 20, color = "status.error"), Icon("reload", size = 20, opacity = 0.4)), gap = 12),
    ),
  )

  private fun railRow(rails: List<Boolean>, branch: Boolean, name: String) = Row(listOf(LensNode.Rail(rails, branch), Text(name, maxLines = 1)), gap = 6)

  // The rows sit with no gap, so that the lines meet across them.
  @Test
  fun rail() = golden(
    "rail",
    150,
    column(
      label("docs"),
      railRow(listOf(true), true, "development"),
      railRow(listOf(true, true), true, "agents.md"),
      railRow(listOf(true, false), true, "ui.md"),
      railRow(listOf(false), true, "lenses"),
      railRow(listOf(false, false), true, "basics.md"),
      gap = 0,
    ),
  )

  // No cursor is drawn, which would blink by the wall clock and not by the scene's frames: the field that ends with the keyboard has its value selected, and the other has no keyboard.
  @Test
  fun textField() = golden(
    "text-field",
    130,
    column(
      label("Placeholder"),
      LensNode.TextField("empty", "", placeholder = "Filter files…"),
      label("Value, selected"),
      LensNode.TextField("rename", "work"),
    ),
  )

  // The places below broke once while each component on its own looked right.

  @Test
  fun rowsInAHorizontalScroll() = golden(
    "scroll-horizontal-rows",
    100,
    LensNode.Scroll(
      listOf(
        Row(listOf(Column(listOf(Dot("status.done", size = 10))), Text("Alpha"), LensNode.Fill), gap = 4, align = RowAlign.CENTER),
        Item("Beta", dot = Dot("status.blocked", size = 10)),
        LensNode.Disclosure("d", false, listOf(Text("Gamma"))),
      ),
      gap = 8,
      orientation = ScrollOrientation.HORIZONTAL,
    ),
  )

  @Test
  fun aSliderInACard() = golden(
    "card-slider",
    120,
    Card(listOf(Row(listOf(Text("Volume"), LensNode.Fill, Text("40", style = TextStyle.DIM, grow = false))), LensNode.Slider("volume", 40)), gap = 8),
  )

  @Test
  fun tabsInAPanelHeader() = golden(
    "panel-header-tabs",
    100,
    LensNode.Panel(header = listOf(LensNode.Fill, LensNode.Tabs("view", "all", filters)), body = Text("The tabs sit in the title row.")),
  )
}
