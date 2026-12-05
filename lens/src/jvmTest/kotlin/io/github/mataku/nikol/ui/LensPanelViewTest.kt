package io.github.mataku.nikol.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ImageComposeScene
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.onSizeChanged
import io.github.mataku.nikol.lens.LensHost
import io.github.mataku.nikol.lens.LensNode
import io.github.mataku.nikol.lens.LensPanel
import io.github.mataku.nikol.lens.LensResult
import io.github.mataku.nikol.lens.LensSlot
import io.github.mataku.nikol.lens.LensTree
import io.github.mataku.nikol.lens.QuickJsEngine
import io.github.mataku.nikol.lens.RowAlign
import io.github.mataku.nikol.lens.TextStyle
import io.github.mataku.nikol.lens.lensTree
import io.github.mataku.nikol.terminal.Theme
import io.github.mataku.nikol.ui.mac.MacColors
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Image
import java.io.File
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class LensPanelViewTest {
  private val done = LensNode.Dot("status.done", size = 10)

  // A plan like the ones a timeline lens draws: two done tasks, a task with three children, and a pending task.
  private val plan = LensNode.Column(
    listOf(
      LensNode.Text("Ship the lens", TextStyle.HEADING),
      LensNode.Progress(listOf("status.done", "status.done", "status.inProgress", "status.blocked", "status.pending").map { LensNode.Segment(it, 0.2) }),
      LensNode.Scroll(
        listOf(
          LensNode.Item("Read the engine", dot = done, down = true, titleColor = "dim"),
          LensNode.Item("Wrap the engine", dot = done, up = true, down = true, titleColor = "dim"),
          LensNode.Item("Build the panel", "drawing the lines", LensNode.Dot("status.inProgress", size = 10), up = true, down = true),
          LensNode.Item("Tree of components", dot = LensNode.Dot("status.done", size = 7), rails = listOf(true), branch = true, down = true),
          LensNode.Item("Progress bar", dot = LensNode.Dot("status.inProgress", size = 7), rails = listOf(true), up = true, down = true),
          LensNode.Item("Lines", "needs a token", LensNode.Dot("status.blocked", size = 7), rails = listOf(true), up = true),
          LensNode.Item("Measure", dot = LensNode.Dot("status.pending", size = 10, filled = false), up = true),
        ),
      ),
    ),
    gap = 8,
  )

  private fun draw(tree: LensNode, width: Int = 280, height: Int = 500, density: Float = 1f): Bitmap {
    val scene = ImageComposeScene(width, height, Density(density)) {
      LensPanelView(LensPanel("Timeline", tree, error = null), Theme.DEFAULT, {}, Modifier.fillMaxSize(), topInset = 28.dp)
    }
    return Bitmap.makeFromImage(scene.render()).also { scene.close() }
  }

  @Test
  fun theProgressBarStartsWithTheFirstSegmentsColor() {
    val progress = LensNode.Progress(listOf("status.done", "status.inProgress").map { LensNode.Segment(it, 0.5) })
    val bitmap = draw(progress, height = 80)
    val doneColor = opaque(Theme.DEFAULT.agentMarks.unread)
    val rows = (0 until bitmap.height).filter { y -> (0 until bitmap.width).any { x -> bitmap.getColor(x, y) == doneColor } }
    val bar = rows[rows.size / 2]
    val background = bitmap.getColor(bitmap.width - 1, bar)
    val start = (0 until bitmap.width).first { x -> bitmap.getColor(x, bar) != background }
    assertEquals(doneColor, bitmap.getColor(start + 2, bar))
  }

  // The tall child is a column with a blocked dot at its top and another at its bottom, so the centre lies halfway between them.
  @Test
  fun aRowAlignedToTheCenterPutsAShortChildHalfwayDownATallOne() {
    fun middles(align: RowAlign): Pair<List<Int>, Int> {
      val blocked = LensNode.Dot("status.blocked", size = 10)
      val tall = LensNode.Column(listOf(blocked, LensNode.Spacer(40), blocked))
      val bitmap = draw(LensNode.Row(listOf(tall, LensNode.Dot("status.done", size = 10)), align = align))
      fun rowsWith(color: Int) = (0 until bitmap.height).filter { y -> (0 until bitmap.width).any { x -> bitmap.getColor(x, y) == color } }
      val blockedRows = rowsWith(opaque(Theme.DEFAULT.agentMarks.blocked))
      val split = blockedRows.zipWithNext().first { (a, b) -> b - a > 1 }
      val doneRows = rowsWith(opaque(Theme.DEFAULT.agentMarks.unread))
      return listOf((blockedRows.first() + split.first) / 2, (split.second + blockedRows.last()) / 2) to (doneRows.first() + doneRows.last()) / 2
    }
    val (topEnds, topDot) = middles(RowAlign.TOP)
    assertEquals(topEnds[0], topDot)
    val (ends, dot) = middles(RowAlign.CENTER)
    // Centring rounds to a whole pixel, and so does each middle here.
    assertTrue(abs((ends[0] + ends[1]) / 2 - dot) <= 1, "dot at $dot, ends at $ends")
  }

  @Test
  fun aPanelAndARowLeaveTheSpaceTheLensGivesOnEachAxis() {
    fun dotAt(tree: LensNode): Pair<Int, Int> {
      val bitmap = draw(tree)
      val doneColor = opaque(Theme.DEFAULT.agentMarks.unread)
      val points = (0 until bitmap.height).flatMap { y -> (0 until bitmap.width).filter { x -> bitmap.getColor(x, y) == doneColor }.map { it to y } }
      return points.minOf { it.first } to points.minOf { it.second }
    }
    val dot = LensNode.Dot("status.done", size = 10)
    val (x, y) = dotAt(LensNode.Panel(emptyList(), LensNode.Row(listOf(dot))))
    val (panelX, panelY) = dotAt(LensNode.Panel(emptyList(), LensNode.Row(listOf(dot)), paddingX = 4))
    assertEquals(-12 to 0, panelX - x to panelY - y)
    val (rowX, rowY) = dotAt(LensNode.Panel(emptyList(), LensNode.Row(listOf(dot), padding = 4, paddingX = 12, paddingY = 2)))
    assertEquals(12 to 2, rowX - x to rowY - y)
  }

  private fun inkOf(bitmap: Bitmap, color: Int): Pair<IntRange, Int> {
    val points = (0 until bitmap.height).flatMap { y -> (0 until bitmap.width).filter { x -> bitmap.getColor(x, y) == color }.map { it to y } }
    return points.minOf { it.first }..points.maxOf { it.first } to points.minOf { it.second }
  }

  // A lens that wants a little more room on one side changes that side alone, and the other keeps paddingX or padding.
  @Test
  fun eachSideOfARowColumnOrPanelCanBeSetAlone() {
    val doneColor = opaque(Theme.DEFAULT.agentMarks.unread)
    val dot = LensNode.Dot("status.done", size = 10)
    fun leftOf(tree: LensNode) = inkOf(draw(tree), doneColor).first.first
    fun rightOf(tree: LensNode) = inkOf(draw(tree), doneColor).first.last
    val left = leftOf(LensNode.Panel(emptyList(), LensNode.Row(listOf(dot))))
    assertEquals(20, leftOf(LensNode.Panel(emptyList(), LensNode.Row(listOf(dot), paddingX = 12, paddingLeft = 20))) - left)
    assertEquals(4, leftOf(LensNode.Column(listOf(dot), paddingX = 12, paddingLeft = 4)) - leftOf(LensNode.Column(listOf(dot))))
    assertEquals(-8, leftOf(LensNode.Panel(emptyList(), LensNode.Row(listOf(dot)), paddingLeft = 8)) - left)
    val right = rightOf(LensNode.Panel(emptyList(), LensNode.Row(listOf(LensNode.Fill, dot))))
    assertEquals(-12, rightOf(LensNode.Panel(emptyList(), LensNode.Row(listOf(LensNode.Fill, dot), paddingRight = 12))) - right)
    assertEquals(4, rightOf(LensNode.Panel(emptyList(), LensNode.Row(listOf(LensNode.Fill, dot)), paddingX = 20, paddingRight = 12)) - right)
  }

  // In a popup or the footer, a panel's header and body line up at the space the lens gives, and stay at the edge when it gives none, as before.
  @Test
  fun aPanelInAPopupLeavesItsSpaceBesideTheHeaderAndTheBody() {
    val doneColor = opaque(Theme.DEFAULT.agentMarks.unread)
    val errorColor = LensColors(Theme.DEFAULT).of("status.error").toArgb()
    fun ink(panel: LensNode.Panel): Pair<Int, Int> {
      val scene = ImageComposeScene(200, 80, Density(1f)) {
        NodeView(panel, LensColors(Theme.DEFAULT), LocalInterfaceText.current.style(13f, androidx.compose.ui.graphics.Color.White), {}, Modifier.size(200.dp, 80.dp))
      }
      val bitmap = Bitmap.makeFromImage(scene.render()).also { scene.close() }
      return inkOf(bitmap, errorColor).first.last to inkOf(bitmap, doneColor).first.first
    }
    // The header's parts sit at its right end, so its right edge moves with the right side and the body's left edge with the left.
    val header = listOf(LensNode.Dot("status.error", size = 10))
    val body = LensNode.Row(listOf(LensNode.Dot("status.done", size = 10)))
    val (headerRight, bodyLeft) = ink(LensNode.Panel(header, body))
    fun moved(panel: LensNode.Panel) = ink(panel).let { (right, left) -> right - headerRight to left - bodyLeft }
    assertEquals(-12 to 12, moved(LensNode.Panel(header, body, paddingX = 12)))
    assertEquals(-12 to 16, moved(LensNode.Panel(header, body, paddingX = 12, paddingLeft = 16)))
    assertEquals(-4 to 12, moved(LensNode.Panel(header, body, paddingX = 12, paddingRight = 4)))
  }

  // Rows sit with no gap between them, so the line joining two done tasks has no break where one row ends and the next begins.
  @Test
  fun theLineBetweenTwoDotsHasNoBreak() {
    val bitmap = draw(plan)
    val x = 24
    val doneColor = opaque(Theme.DEFAULT.agentMarks.unread)
    // Runs of the done colour down that column; the progress bar is 4 px tall, a top-level dot 10 px.
    val runs = (0 until bitmap.height).filter { bitmap.getColor(x, it) == doneColor }
      .fold(mutableListOf<IntRange>()) { found, y ->
        if (found.isNotEmpty() && found.last().last == y - 1) found[found.lastIndex] = found.last().first..y else found += y..y
        found
      }
      .filter { it.count() >= 6 }
    val background = opaque(Theme.DEFAULT.chrome)
    assertEquals(emptyList(), (runs[0].last + 1 until runs[1].first).filter { bitmap.getColor(x, it) == background })
  }

  @Test
  fun theAgentsExampleDrawsATreeFromNikolsStateAlone() {
    val host = object : LensHost {
      override fun readTextFile(path: String): String? = null

      override fun listFolder(path: String): String? = null

      override fun watchFolder(path: String) {}

      override fun timerAfter(millis: Long, id: String) {}

      override fun run(name: String, argsJson: String) {}
    }
    val state = """{"workspaces":[{"id":1,"name":"nikol","active":true,"tabs":[
      {"id":1,"name":"Claude Code","directory":"/src/nikol","active":true,"session":null,"agents":[{"app":"claude-code","name":"Fix the build","status":"working","unread":false,"message":""}]},
      {"id":2,"name":"fish","directory":"/src/nikol","active":false,"session":null,"agents":[]}]}],"focused":true}"""
    val tree = QuickJsEngine(host).use { engine ->
      assertIs<LensResult.Reply>(engine.load(File("examples/lenses/agents/main.js").readText()))
      assertIs<LensTree.Shown>(lensTree(assertIs<LensResult.Reply>(engine.dispatch("""{"start":true,"state":$state}""")).json)).node
    }
    assertEquals(3, assertIs<LensNode.Scroll>(tree).children.size)
    draw(tree)
  }

  @Test
  fun theSidebarExampleListsTheAgentsFromNikolsStateAlone() {
    val host = object : LensHost {
      override fun readTextFile(path: String): String? = null

      override fun listFolder(path: String): String? = null

      override fun watchFolder(path: String) {}

      override fun timerAfter(millis: Long, id: String) {}

      override fun run(name: String, argsJson: String) {}
    }
    val state = """{"workspaces":[{"id":1,"name":"nikol","active":true,"tabs":[
      {"id":1,"name":"Claude Code","directory":"/src/nikol","active":true,"session":null,"shown":true,"startedBy":null,"idleWorkers":0,
       "agents":[{"app":"claude-code","name":"Fix the build","status":"working","unread":false,"message":"","since":1000,"children":[]}]},
      {"id":2,"name":"fish","directory":"/src/nikol","active":false,"session":null,"shown":false,"startedBy":null,"idleWorkers":0,"agents":[]}]}],"focused":true,
      "sidebar":{"layout":"split"}}"""
    val tree = QuickJsEngine(host).use { engine ->
      assertIs<LensResult.Reply>(engine.load(File("examples/lenses/sidebar/main.js").readText()))
      assertIs<LensTree.Shown>(lensTree(assertIs<LensResult.Reply>(engine.dispatch("""{"start":true,"state":$state}""")).json, slot = LensSlot.SIDEBAR)).node
    }
    assertEquals(listOf("workspace.create", "workspace:1", "group:1", "tab:1:1"), buttonIds(tree))
    draw(tree)
  }

  private fun buttonIds(node: LensNode): List<String> = when (node) {
    is LensNode.Button -> listOf(node.id) + node.children.flatMap(::buttonIds)
    is LensNode.Column -> node.children.flatMap(::buttonIds)
    is LensNode.Row -> node.children.flatMap(::buttonIds)
    is LensNode.Scroll -> node.children.flatMap(::buttonIds)
    else -> emptyList()
  }

  @Test
  fun writesShotsWhenAsked() {
    val directory = System.getProperty("nikol.shots") ?: return
    File(directory).mkdirs()
    File(directory, "lens-tree.png").writeBytes(Image.makeFromBitmap(draw(plan, 560, 900, 2f)).encodeToData()!!.bytes)
  }

  // The inbox icon of the user's herdr lens as it is: only a viewBox, drawn in currentColor.
  private val inboxSvg = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round"><path d="M3 13.5 6.2 5.5h11.6L21 13.5V18a1.5 1.5 0 0 1-1.5 1.5h-15A1.5 1.5 0 0 1 3 18z"/><path d="M3 13.5h5.2l1.3 2.5h5l1.3-2.5H21"/></svg>"""

  private fun changedPixels(tree: LensNode): List<Pair<Int, Int>> {
    val blank = draw(LensNode.Spacer(24), density = 2f)
    val drawn = draw(tree, density = 2f)
    return (0 until drawn.height).flatMap { y -> (0 until drawn.width).filter { x -> drawn.getColor(x, y) != blank.getColor(x, y) }.map { x -> x to y } }
  }

  @Test
  fun anSvgIconIsDrawnAtItsSizeInTheThemesColor() {
    val icon = LensNode.Icon("inbox.svg", size = 24, color = "status.done", svg = inboxSvg)
    val changed = changedPixels(icon)
    val bitmap = draw(icon, density = 2f)
    val doneColor = opaque(Theme.DEFAULT.agentMarks.unread)
    assertTrue(changed.any { (x, y) -> bitmap.getColor(x, y) == doneColor }, "no pixel in the done colour")
    val width = changed.maxOf { it.first } - changed.minOf { it.first } + 1
    val height = changed.maxOf { it.second } - changed.minOf { it.second } + 1
    assertTrue(width in 30..48 && height in 20..48, "drawn ${width}x$height px for a 24dp icon at 2x")
  }

  @Test
  fun anSvgIconLoadsNoOtherFile() {
    val picture = File("app/src/jvmMain/resources/icon/nikol.png").absoluteFile
    assertTrue(picture.isFile)
    val svg = """<svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink" viewBox="0 0 24 24"><image href="${picture.toURI()}" xlink:href="${picture.toURI()}" width="24" height="24"/></svg>"""
    assertEquals(emptyList(), changedPixels(LensNode.Icon("x.svg", size = 24, svg = svg)))
  }

  @Test
  fun aTerminalTakesTheHeightLeftUnderTheRestOfTheTree() {
    var drawn = androidx.compose.ui.unit.IntSize.Zero
    val tree = LensNode.Column(listOf(LensNode.Text("iPhone 17"), LensNode.Terminal("screen"), LensNode.Text("Home · Lock")), gap = 8)
    val scene = ImageComposeScene(280, 500, Density(1f)) {
      androidx.compose.runtime.CompositionLocalProvider(
        LocalLensTerminal provides { id, modifier ->
          androidx.compose.foundation.layout.Box(modifier.then(androidx.compose.ui.Modifier.onSizeChanged { if (id == "screen") drawn = it }))
        },
      ) {
        LensPanelView(LensPanel("Simulators", tree, error = null), Theme.DEFAULT, {}, Modifier.fillMaxSize(), topInset = 28.dp)
      }
    }
    scene.render()
    scene.close()
    assertTrue(drawn.height > 350, "the terminal got ${drawn.height} px of 500")
    assertTrue(drawn.width > 200, "the terminal got ${drawn.width} px of 280")
  }

  private fun textHeight(text: LensNode): Int {
    var height = 0
    val scene = ImageComposeScene(280, 500, Density(1f)) {
      NodeView(text, LensColors(Theme.DEFAULT), LocalInterfaceText.current.style(13f, androidx.compose.ui.graphics.Color.White), {}, Modifier.onSizeChanged { height = it.height })
    }
    scene.render()
    scene.close()
    return height
  }

  @Test
  fun aTextsLineHeightIsAMultipleOfItsFontSize() {
    val lines = "one\ntwo\nthree"
    // Each of the two gaps between three lines grows by one font size, 13 px, from 1.0 to 2.0; each line's height is rounded to a pixel.
    val grown = textHeight(LensNode.Text(lines, lineHeight = 2.0)) - textHeight(LensNode.Text(lines, lineHeight = 1.0))
    assertTrue(grown in 2 * 13 - 1..2 * 13 + 1, "grew by $grown px")
    assertTrue(textHeight(LensNode.Text(lines)) < textHeight(LensNode.Text(lines, lineHeight = 2.0)))
  }

  @Test
  fun anItemsPaddingGoesAboveAndBelowItsTitle() {
    val title = textHeight(LensNode.Text("one"))
    assertEquals(2 * 4, textHeight(LensNode.Item("one")) - title)
    assertEquals(2 * 6, textHeight(LensNode.Item("one", padding = 6)) - title)
  }

  @Test
  fun aPaddedItemKeepsItsDotLevelWithItsTitle() {
    fun inkRows(node: LensNode, x: IntRange): IntRange {
      val scene = ImageComposeScene(200, 100, Density(1f)) {
        NodeView(node, LensColors(Theme.DEFAULT), LocalInterfaceText.current.style(13f, androidx.compose.ui.graphics.Color.White), {})
      }
      val bitmap = Bitmap.makeFromImage(scene.render()).also { scene.close() }
      val rows = (0 until bitmap.height).filter { y -> x.any { bitmap.getColor(it, y) ushr 24 != 0 } }
      return rows.first()..rows.last()
    }
    val item = LensNode.Item("H", dot = LensNode.Dot("status.done", size = 6), padding = 12)
    val dot = inkRows(item, 0 until 16)
    val title = inkRows(item, 20 until 200)
    val dotCentre = (dot.first + dot.last) / 2
    assertTrue(dotCentre in title, "dot at $dot, title at $title")
  }

  // Lines between dots run through the padding, so a padded item leaves no gap in them.
  @Test
  fun theLineBetweenTwoPaddedItemsHasNoBreak() {
    val items = LensNode.Scroll(
      listOf(
        LensNode.Item("a", dot = LensNode.Dot("status.done", size = 10), down = true, padding = 12),
        LensNode.Item("b", dot = LensNode.Dot("status.done", size = 10), up = true, padding = 12),
      ),
    )
    val scene = ImageComposeScene(200, 200, Density(1f)) {
      NodeView(items, LensColors(Theme.DEFAULT), LocalInterfaceText.current.style(13f, androidx.compose.ui.graphics.Color.White), {})
    }
    val bitmap = Bitmap.makeFromImage(scene.render()).also { scene.close() }
    val x = 8
    val inked = (0 until bitmap.height).filter { bitmap.getColor(x, it) ushr 24 != 0 }
    assertEquals((inked.first()..inked.last()).toList(), inked)
  }

  @Test
  fun anItemShowsTwoLinesOfTitleAndNoteUnlessToldOtherwise() {
    val long = (1..8).joinToString("\n") { "line $it" }
    val usual = textHeight(LensNode.Item(long, long))
    assertTrue(textHeight(LensNode.Item(long, long, maxLines = 0)) > usual)
    assertTrue(textHeight(LensNode.Item(long, long, noteMaxLines = 4)) > usual)
    assertTrue(textHeight(LensNode.Item(long, long, maxLines = 1, noteMaxLines = 1)) < usual)
  }

  @Test
  fun anItemsLineHeightSpacesItsTitleAndNote() {
    val title = "one\ntwo"
    val note = "three\nfour"
    val usual = textHeight(LensNode.Item(title, note, lineHeight = 1.0))
    // Title and note each have one gap between their two lines; at 2.0 the title's grows by 13 px and the note's by its smaller size.
    val grown = textHeight(LensNode.Item(title, note, lineHeight = 2.0)) - usual
    assertTrue(grown > 13 + 10, "grew by $grown px")
  }

  @Test
  fun aTallLineHeightKeepsTheFirstLineWhereItWas() {
    fun firstInk(text: LensNode.Text): Int {
      val scene = ImageComposeScene(200, 200, Density(1f)) {
        NodeView(text, LensColors(Theme.DEFAULT), LocalInterfaceText.current.style(13f, androidx.compose.ui.graphics.Color.White), {})
      }
      val bitmap = Bitmap.makeFromImage(scene.render()).also { scene.close() }
      return (0 until bitmap.height).first { y -> (0 until bitmap.width).any { x -> bitmap.getColor(x, y) ushr 24 != 0 } }
    }
    assertEquals(firstInk(LensNode.Text("H")), firstInk(LensNode.Text("H", lineHeight = 2.5)))
  }

  // Counted on the bar's middle row: the columns there that neither segment paints.
  private fun progressGap(gap: Int?): Int {
    val scene = ImageComposeScene(100, 4, Density(1f)) {
      val segments = listOf(LensNode.Segment("status.done", 0.5), LensNode.Segment("status.blocked", 0.5))
      NodeView(LensNode.Progress(segments, gap), LensColors(Theme.DEFAULT), LocalInterfaceText.current.style(13f, androidx.compose.ui.graphics.Color.White), {}, Modifier.size(100.dp, 4.dp))
    }
    val bitmap = Bitmap.makeFromImage(scene.render()).also { scene.close() }
    return (0 until bitmap.width).count { x -> bitmap.getColor(x, 2) ushr 24 == 0 }
  }

  @Test
  fun aProgressBarLeavesTheGapItsLensAsksForBetweenSegments() {
    assertEquals(1, progressGap(null))
    assertEquals(6, progressGap(6))
    assertEquals(0, progressGap(0))
  }

  @Test
  fun aSegmentTooNarrowForTheGapKeepsItsColour() {
    val segments = listOf(LensNode.Segment("status.done", 0.9), LensNode.Segment("status.blocked", 0.05), LensNode.Segment("status.error", 0.05))
    val scene = ImageComposeScene(200, 4, Density(1f)) {
      NodeView(LensNode.Progress(segments, gap = 16), LensColors(Theme.DEFAULT), LocalInterfaceText.current.style(13f, androidx.compose.ui.graphics.Color.White), {}, Modifier.size(200.dp, 4.dp))
    }
    val bitmap = Bitmap.makeFromImage(scene.render()).also { scene.close() }
    val shown = (0 until bitmap.width).map { x -> bitmap.getColor(x, 2) }.filter { it ushr 24 != 0 }.toSet()
    val colors = LensColors(Theme.DEFAULT)
    for (name in listOf("status.done", "status.blocked", "status.error")) assertTrue(colors.of(name).toArgb() in shown, "$name is not drawn")
  }

  private fun disclosureScene(open: Boolean, header: List<LensNode> = listOf(LensNode.Text("Plan")), onClick: (String) -> Unit = {}) =
    ImageComposeScene(200, 80, Density(1f)) {
      val tree = LensNode.Column(listOf(LensNode.Disclosure("plan", open, header)))
      NodeView(tree, LensColors(Theme.DEFAULT), LocalInterfaceText.current.style(13f, androidx.compose.ui.graphics.Color.White), onClick, Modifier.size(200.dp, 80.dp))
    }

  // The chevron is the only ink left of the header's parts, which start after its column.
  private fun chevronInk(open: Boolean, header: List<LensNode> = listOf(LensNode.Text("Plan"))): List<Pair<Int, Int>> {
    val scene = disclosureScene(open, header)
    val bitmap = Bitmap.makeFromImage(scene.render()).also { scene.close() }
    return (0 until 14).flatMap { x -> (0 until bitmap.height).map { y -> x to y } }.filter { (x, y) -> bitmap.getColor(x, y) ushr 24 > 0x40 }
  }

  @Test
  fun aClosedDisclosurePointsRightAndAnOpenOnePointsDown() {
    val closed = chevronInk(open = false)
    val open = chevronInk(open = true)
    assertTrue(closed.isNotEmpty() && open.isNotEmpty(), "no chevron drawn")
    fun width(ink: List<Pair<Int, Int>>) = ink.maxOf { it.first } - ink.minOf { it.first }
    fun height(ink: List<Pair<Int, Int>>) = ink.maxOf { it.second } - ink.minOf { it.second }
    assertTrue(height(closed) > width(closed), "closed: ${width(closed)} wide, ${height(closed)} tall")
    assertTrue(width(open) > height(open), "open: ${width(open)} wide, ${height(open)} tall")
    assertTrue(width(open) >= 8, "the chevron is ${width(open)} px wide, smaller than a header's mark should be")
  }

  @Test
  fun theChevronSitsInTheMiddleOfATallHeader() {
    val header = listOf(LensNode.Text("Plan"), LensNode.Progress(listOf(LensNode.Segment("status.done", 1.0))), LensNode.Text("1/1 tasks"))
    val scene = disclosureScene(open = false, header)
    val bitmap = Bitmap.makeFromImage(scene.render()).also { scene.close() }
    fun inkRows(xs: IntRange) = (0 until bitmap.height).filter { y -> xs.any { x -> bitmap.getColor(x, y) ushr 24 > 0x40 } }
    val chevron = inkRows(0 until 14)
    val content = inkRows(16 until bitmap.width)
    val chevronMiddle = (chevron.min() + chevron.max()) / 2f
    val contentMiddle = (content.min() + content.max()) / 2f
    assertTrue(abs(chevronMiddle - contentMiddle) <= 3f, "the chevron's middle is at $chevronMiddle px, the header's at $contentMiddle px")
  }

  @Test
  fun aClickAnywhereOnADisclosureHeaderSendsItsId() {
    val clicked = mutableListOf<String>()
    val scene = disclosureScene(open = false) { clicked += it }
    scene.render()
    scene.sendPointerEvent(PointerEventType.Press, Offset(190f, 8f), buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
    scene.sendPointerEvent(PointerEventType.Release, Offset(190f, 8f), buttons = PointerButtons(), button = PointerButton.Primary)
    scene.close()
    assertEquals(listOf("plan"), clicked)
  }

  @Test
  fun aButtonInADisclosureHeaderTakesItsOwnClick() {
    val clicked = mutableListOf<String>()
    val header = listOf(LensNode.Button("stop", listOf(LensNode.Text("Stop"))))
    val scene = disclosureScene(open = false, header) { clicked += it }
    scene.render()
    scene.sendPointerEvent(PointerEventType.Press, Offset(30f, 8f), buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
    scene.sendPointerEvent(PointerEventType.Release, Offset(30f, 8f), buttons = PointerButtons(), button = PointerButton.Primary)
    scene.close()
    assertEquals(listOf("stop"), clicked)
  }

  @Test
  fun aClickOnADisclosureLeavesTheFocusWhereItWas() {
    val terminal = FocusRequester()
    var terminalFocused = false
    val scene = ImageComposeScene(200, 80, Density(1f)) {
      Column {
        NodeView(LensNode.Disclosure("plan", open = false, listOf(LensNode.Text("Plan"))), LensColors(Theme.DEFAULT), LocalInterfaceText.current.style(13f, androidx.compose.ui.graphics.Color.White), {})
        Box(Modifier.size(20.dp).focusRequester(terminal).onFocusChanged { terminalFocused = it.isFocused }.focusable())
      }
      LaunchedEffect(Unit) { terminal.requestFocus() }
    }
    scene.render()
    scene.sendPointerEvent(PointerEventType.Press, Offset(8f, 8f), buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
    scene.sendPointerEvent(PointerEventType.Release, Offset(8f, 8f), buttons = PointerButtons(), button = PointerButton.Primary)
    scene.render()
    val focusedAfter = terminalFocused
    scene.close()
    assertTrue(focusedAfter, "focused after the click")
  }

  private fun switchScene(on: Boolean, onClick: (String) -> Unit = {}) = ImageComposeScene(100, 40, Density(1f)) {
    NodeView(LensNode.Switch("sound", on), LensColors(Theme.DEFAULT), LocalInterfaceText.current.style(13f, androidx.compose.ui.graphics.Color.White), onClick)
  }

  @Test
  fun aSwitchThatIsOnIsFilledWithTheAccentColor() {
    fun leftEnd(on: Boolean): Int {
      val scene = switchScene(on)
      return Bitmap.makeFromImage(scene.render()).also { scene.close() }.getColor(4, 7)
    }
    val accent = MacColors.from(Theme.DEFAULT).accent.toArgb()
    assertEquals(accent, leftEnd(on = true))
    assertTrue(leftEnd(on = false) != accent)
  }

  // The lens holds whether the switch is on and flips it on the click, so two clicks before its next render still flip it twice.
  @Test
  fun aClickOnASwitchSendsItsId() {
    val clicked = mutableListOf<String>()
    val scene = switchScene(on = false) { clicked += it }
    scene.render()
    scene.sendPointerEvent(PointerEventType.Press, Offset(13f, 7f), buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
    scene.sendPointerEvent(PointerEventType.Release, Offset(13f, 7f), buttons = PointerButtons(), button = PointerButton.Primary)
    scene.close()
    assertEquals(listOf("sound"), clicked)
  }

  @Test
  fun aClickOnASwitchLeavesTheFocusWhereItWas() {
    val terminal = FocusRequester()
    var terminalFocused = false
    val scene = ImageComposeScene(100, 80, Density(1f)) {
      Column {
        NodeView(LensNode.Switch("sound", on = false), LensColors(Theme.DEFAULT), LocalInterfaceText.current.style(13f, androidx.compose.ui.graphics.Color.White), {})
        Box(Modifier.size(20.dp).focusRequester(terminal).onFocusChanged { terminalFocused = it.isFocused }.focusable())
      }
      LaunchedEffect(Unit) { terminal.requestFocus() }
    }
    scene.render()
    assertTrue(terminalFocused, "focused before the click")
    scene.sendPointerEvent(PointerEventType.Press, Offset(13f, 7f), buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
    scene.sendPointerEvent(PointerEventType.Release, Offset(13f, 7f), buttons = PointerButtons(), button = PointerButton.Primary)
    scene.render()
    val focusedAfter = terminalFocused
    scene.close()
    assertTrue(focusedAfter, "focused after the click")
  }

  @Test
  fun aPanelsHeaderPartsSitInTheTitleRowAndTakeClicks() {
    val clicked = mutableListOf<String>()
    val tree = LensNode.Panel(listOf(LensNode.Switch("on", on = true)), LensNode.Text("Nothing waiting"))
    val scene = ImageComposeScene(280, 200, Density(1f)) {
      LensPanelView(LensPanel("Inbox", tree, error = null), Theme.DEFAULT, { clicked += it }, Modifier.fillMaxSize())
    }
    val bitmap = Bitmap.makeFromImage(scene.render())
    val accent = MacColors.from(Theme.DEFAULT).accent.toArgb()
    val switch = (0 until bitmap.width).flatMap { x -> (0 until bitmap.height).map { y -> x to y } }.filter { (x, y) -> bitmap.getColor(x, y) == accent }
    assertTrue(switch.isNotEmpty(), "no switch drawn")
    assertTrue(switch.maxOf { it.second } < 28, "the switch reaches ${switch.maxOf { it.second }} px, below the 28 px title row")
    assertTrue(switch.minOf { it.first } > 200, "the switch starts at ${switch.minOf { it.first }} px, not at the right end")
    val background = bitmap.getColor(bitmap.width - 1, 14)
    val rightMargin = bitmap.width - 1 - (0 until bitmap.width).last { x -> (0 until 28).any { y -> bitmap.getColor(x, y) != background } }
    assertTrue(rightMargin in 16..18, "the switch is $rightMargin px from the right edge, not the 16 px the name has on the left")
    val at = Offset(switch.minOf { it.first } + 4f, (switch.minOf { it.second } + switch.maxOf { it.second }) / 2f)
    scene.sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
    scene.sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons(), button = PointerButton.Primary)
    scene.close()
    assertEquals(listOf("on"), clicked)
  }

  @Test
  fun aFillInAPanelsHeaderKeepsThePartsBeforeItNextToTheName() {
    fun firstInkRightOfName(header: List<LensNode>): Int {
      val scene = ImageComposeScene(280, 60, Density(1f)) {
        LensPanelView(LensPanel("I", LensNode.Panel(header, body = null), error = null), Theme.DEFAULT, {}, Modifier.fillMaxSize())
      }
      val bitmap = Bitmap.makeFromImage(scene.render()).also { scene.close() }
      val background = opaque(Theme.DEFAULT.chrome)
      // Past the one-letter name, which ends well before 40 px.
      return (40 until bitmap.width).first { x -> (0 until 28).any { y -> bitmap.getColor(x, y) != background } }
    }
    val dot = LensNode.Dot("status.done", size = 10)
    assertTrue(firstInkRightOfName(listOf(dot)) > 200)
    assertTrue(firstInkRightOfName(listOf(LensNode.Spacer(40), dot, LensNode.Fill)) in 40..120)
  }

  @Test
  fun aLongNameLeavesRoomForTheSwitchInTheTitleRow() {
    val scene = ImageComposeScene(280, 60, Density(1f)) {
      LensPanelView(LensPanel("Inbox ".repeat(20), LensNode.Panel(listOf(LensNode.Fill, LensNode.Switch("on", on = true)), body = null), error = null), Theme.DEFAULT, {}, Modifier.fillMaxSize())
    }
    val bitmap = Bitmap.makeFromImage(scene.render()).also { scene.close() }
    val accent = MacColors.from(Theme.DEFAULT).accent.toArgb()
    assertTrue((200 until bitmap.width).any { x -> (0 until 28).any { y -> bitmap.getColor(x, y) == accent } }, "the switch was squeezed out by the name")
  }

  @Test
  fun inTheTitleBarAPanelsHeaderPartsTakeClicksAndItsNameDragsTheWindow() {
    val regions = io.github.mataku.nikol.view.TitleBarRegions()
    val tree = LensNode.Panel(listOf(LensNode.Switch("on", on = true)), body = null)
    val scene = ImageComposeScene(280, 100, Density(1f)) {
      androidx.compose.runtime.CompositionLocalProvider(LocalTitleBarRegions provides regions) {
        LensPanelView(LensPanel("Inbox", tree, error = null), Theme.DEFAULT, {}, Modifier.fillMaxSize(), topInset = 28.dp)
      }
    }
    val bitmap = Bitmap.makeFromImage(scene.render())
    val accent = MacColors.from(Theme.DEFAULT).accent.toArgb()
    val switch = (0 until bitmap.width).flatMap { x -> (0 until 28).map { y -> x to y } }.first { (x, y) -> bitmap.getColor(x, y) == accent }
    val clientAtSwitch = regions.isClientArea(switch.first + 2f, switch.second.toFloat())
    val clientAtName = regions.isClientArea(24f, 14f)
    scene.close()
    assertTrue(clientAtSwitch, "a click on the switch would move the window")
    assertTrue(!clientAtName, "the name no longer moves the window")
  }
}
