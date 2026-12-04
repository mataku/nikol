package io.github.mataku.nikol.mod

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ModTreeTest {
  @Test
  fun readsATreeOfEveryComponent() {
    val reply = """
      {"tree":{"type":"column","gap":4,"children":[
        {"type":"text","text":"Plan","style":"heading","maxLines":1},
        {"type":"progress","segments":[{"color":"status.done","share":0.5},{"color":"status.pending","share":0.5}]},
        {"type":"row","children":[{"type":"rail","rails":[true,false],"branch":true},{"type":"dot","color":"status.inProgress","size":7,"filled":true}]},
        {"type":"scroll","children":[{"type":"button","id":"t1","children":[{"type":"text","text":"Task"}]}]},
        {"type":"spacer","size":8}
      ]}}
    """

    val tree = assertIs<ModTree.Shown>(modTree(reply)).node
    assertEquals(
      ModNode.Column(
        listOf(
          ModNode.Text("Plan", TextStyle.HEADING, maxLines = 1),
          ModNode.Progress(listOf(ModNode.Segment("status.done", 0.5), ModNode.Segment("status.pending", 0.5))),
          ModNode.Row(listOf(ModNode.Rail(listOf(true, false), branch = true), ModNode.Dot("status.inProgress", size = 7, filled = true))),
          ModNode.Scroll(listOf(ModNode.Button("t1", listOf(ModNode.Text("Task"))))),
          ModNode.Spacer(8),
        ),
        gap = 4,
      ),
      tree,
    )
  }

  @Test
  fun readsWhatAPopupDrawsWith() {
    val reply = """
      {"tree":{"type":"column","children":[
        {"type":"row","height":30,"children":[
          {"type":"text","text":"web","width":150,"align":"end"},
          {"type":"text","text":"3 running","grow":false},
          {"type":"icon","name":"play","size":11,"color":"dim"},
          {"type":"spinner","size":12}
        ]},
        {"type":"divider"},
        {"type":"scroll","reveal":"row-2","children":[
          {"type":"button","id":"row-2","selected":true,"tooltip":"Start\u202e","children":[]}
        ]}
      ]}}
    """
    assertEquals(
      ModNode.Column(
        listOf(
          ModNode.Row(
            listOf(
              ModNode.Text("web", width = 150, align = TextAlign.END),
              ModNode.Text("3 running", grow = false),
              ModNode.Icon("play", size = 11, color = "dim"),
              ModNode.Spinner(size = 12),
            ),
            height = 30,
          ),
          ModNode.Divider,
          ModNode.Scroll(listOf(ModNode.Button("row-2", emptyList(), selected = true, tooltip = "Start")), reveal = "row-2"),
        ),
      ),
      assertIs<ModTree.Shown>(modTree(reply)).node,
    )
  }

  @Test
  fun readsWhereARowPlacesItsChildrenVertically() {
    val reply = """
      {"tree":{"type":"column","children":[
        {"type":"row","align":"center","children":[]},
        {"type":"row","align":"top","children":[]},
        {"type":"row","align":"middle","children":[]},
        {"type":"row","children":[]}
      ]}}
    """
    assertEquals(
      ModNode.Column(
        listOf(
          ModNode.Row(emptyList(), align = RowAlign.CENTER),
          ModNode.Row(emptyList(), align = RowAlign.TOP),
          ModNode.Row(emptyList(), align = RowAlign.TOP),
          ModNode.Row(emptyList(), align = RowAlign.TOP),
        ),
      ),
      assertIs<ModTree.Shown>(modTree(reply)).node,
    )
  }

  @Test
  fun readsTheSpaceARowLeavesOnEachAxisAndThePanelLeavesBesideItsBody() {
    val reply = """
      {"tree":{"type":"panel","paddingX":4,"header":[],"body":{"type":"column","children":[
        {"type":"row","padding":4,"paddingX":12,"children":[]},
        {"type":"row","paddingY":2,"children":[]},
        {"type":"row","paddingX":99,"paddingY":-1,"children":[]}
      ]}}}
    """
    assertEquals(
      ModNode.Panel(
        emptyList(),
        ModNode.Column(
          listOf(
            ModNode.Row(emptyList(), padding = 4, paddingX = 12),
            ModNode.Row(emptyList(), paddingY = 2),
            ModNode.Row(emptyList(), paddingX = 64, paddingY = 0),
          ),
        ),
        paddingX = 4,
      ),
      assertIs<ModTree.Shown>(modTree(reply)).node,
    )
    val plain = """{"tree":{"type":"panel","header":[],"body":null}}"""
    assertEquals(ModNode.Panel(emptyList(), null), assertIs<ModTree.Shown>(modTree(plain)).node)
  }

  @Test
  fun readsTheLooksTheSidebarsRowsAreDrawnWith() {
    val reply = """
      {"tree":{"type":"column","paddingX":4,"paddingY":8,"grow":1,"children":[
        {"type":"text","text":"3m","style":"note","opacity":0.5,"bold":true},
        {"type":"spinner","size":12,"stroke":0.22},
        {"type":"icon","name":"plus","opacity":0.8}
      ]}}
    """

    assertEquals(
      ModNode.Column(
        listOf(ModNode.Text("3m", TextStyle.NOTE, opacity = 0.5, bold = true), ModNode.Spinner(12, stroke = 0.22), ModNode.Icon("plus", opacity = 0.8)),
        paddingX = 4,
        paddingY = 8,
        grow = 1,
      ),
      assertIs<ModTree.Shown>(modTree(reply)).node,
    )
  }

  @Test
  fun anOpacityOrAStrokeOutsideItsRangeIsKeptInside() {
    val reply = """{"tree":{"type":"row","children":[{"type":"text","text":"a","opacity":3},{"type":"spinner","stroke":0.9}]}}"""
    val row = assertIs<ModNode.Row>(assertIs<ModTree.Shown>(modTree(reply)).node)
    assertEquals(1.0 to 0.4, assertIs<ModNode.Text>(row.children[0]).opacity to assertIs<ModNode.Spinner>(row.children[1]).stroke)
  }

  @Test
  fun eachSideOfAPaddingIsReadAndBounded() {
    val reply = """{"tree":{"type":"panel","paddingLeft":8,"paddingRight":200,"header":[],"body":{"type":"column","paddingLeft":4,"children":[{"type":"row","paddingRight":12,"children":[]}]}}}"""
    val panel = assertIs<ModNode.Panel>(assertIs<ModTree.Shown>(modTree(reply)).node)
    assertEquals(Triple(null, 8, 64), Triple(panel.paddingX, panel.paddingLeft, panel.paddingRight))
    val below = assertIs<ModNode.Panel>(assertIs<ModTree.Shown>(modTree(reply.replace("200", "-1"))).node)
    assertEquals(0, below.paddingRight)
    val column = assertIs<ModNode.Column>(panel.body)
    assertEquals(4, column.paddingLeft)
    assertEquals(12, assertIs<ModNode.Row>(column.children.single()).paddingRight)
  }

  @Test
  fun aTextFieldIsReadOnlyWhereTheSlotAllowsOne() {
    val reply = """{"tree":{"type":"textField","id":"rename:1","value":"nikol"}}"""
    assertEquals(ModNode.TextField("rename:1", "nikol"), assertIs<ModTree.Shown>(modTree(reply, slot = ModSlot.SIDEBAR)).node)
    assertEquals("a text field shows only in the sidebar or a popup", assertIs<ModTree.Invalid>(modTree(reply)).message)
  }

  @Test
  fun aTextFieldsPlaceholderIsCleanedAndCut() {
    val reply = """{"tree":{"type":"textField","id":"q","value":"","placeholder":"Search\u202e sessions${"x".repeat(300)}"}}"""
    val field = assertIs<ModNode.TextField>(assertIs<ModTree.Shown>(modTree(reply, slot = ModSlot.SIDEBAR)).node)
    assertEquals("Search sessions" + "x".repeat(MAX_TEXT_FIELD - 15), field.placeholder)
  }

  // A second field would take the focus from the first as soon as it showed.
  @Test
  fun aTreeHoldsOneTextFieldWithAnId() {
    val two = """{"tree":{"type":"column","children":[{"type":"textField","id":"a","value":""},{"type":"textField","id":"b","value":""}]}}"""
    assertEquals("a tree holds one text field at most", assertIs<ModTree.Invalid>(modTree(two, slot = ModSlot.SIDEBAR)).message)
    assertIs<ModTree.Invalid>(modTree("""{"tree":{"type":"textField","value":"x"}}""", slot = ModSlot.SIDEBAR))
  }

  @Test
  fun aTextFieldsValueIsCleanedAndCut() {
    val reply = """{"tree":{"type":"textField","id":"a","value":"ni\u202ekol${"x".repeat(300)}"}}"""
    val field = assertIs<ModNode.TextField>(assertIs<ModTree.Shown>(modTree(reply, slot = ModSlot.SIDEBAR)).node)
    assertEquals("nikol" + "x".repeat(MAX_TEXT_FIELD - 5), field.value)
  }

  @Test
  fun readsWhatALeftSidebarDrawsWith() {
    val reply = """
      {"tree":{"type":"column","children":[
        {"type":"text","text":"Workspaces","style":"label"},
        {"type":"scroll","grow":1,"children":[
          {"type":"button","id":"w1","joinAbove":true,"joinBelow":true,"menu":[{"id":"rename","label":"Rename"},{"id":"close","label":"Close"}],"children":[
            {"type":"row","children":[{"type":"agentIcon","app":"claude-code"},{"type":"age","since":1700000000000,"color":"dim"},{"type":"spinner","track":"status.pending"}]}
          ]}
        ]}
      ]}}
    """

    assertEquals(
      ModNode.Column(
        listOf(
          ModNode.Text("Workspaces", TextStyle.LABEL),
          ModNode.Scroll(
            listOf(
              ModNode.Button(
                "w1",
                listOf(ModNode.Row(listOf(ModNode.AgentIcon("claude-code"), ModNode.Age(1_700_000_000_000, "dim"), ModNode.Spinner(track = "status.pending")))),
                menu = listOf(ModNode.MenuItem("rename", "Rename"), ModNode.MenuItem("close", "Close")),
                joinAbove = true,
                joinBelow = true,
              ),
            ),
            grow = 1,
          ),
        ),
      ),
      assertIs<ModTree.Shown>(modTree(reply)).node,
    )
  }

  // A label is shown in nikol's own menu, so it gets the same cleaning as any text a mod shows; an item without an id could not be told apart.
  @Test
  fun aMenuKeepsItemsWithAnIdAndALabelCleanedAndCut() {
    val items = (1..30).joinToString(",") { """{"id":"i$it","label":"Item $it"}""" }
    val reply = """{"tree":{"type":"button","id":"b","children":[],"menu":[{"id":"","label":"Empty"},{"label":"No id"},{"id":"x","label":"Close\u202e"},{"id":"y","label":"Close\nNow"},$items]}}"""
    val menu = assertIs<ModNode.Button>(assertIs<ModTree.Shown>(modTree(reply)).node).menu
    assertEquals(listOf(ModNode.MenuItem("x", "Close"), ModNode.MenuItem("y", "Close Now")), menu.take(2))
    assertEquals(MAX_MENU_ITEMS, menu.size)
  }

  @Test
  fun anAgeNeedsTheTimeItCountsFrom() {
    assertIs<ModTree.Invalid>(modTree("""{"tree":{"type":"age"}}"""))
    assertIs<ModTree.Invalid>(modTree("""{"tree":{"type":"age","since":"yesterday"}}"""))
  }

  @Test
  fun readsASwitchByItsIdAndWhetherItIsOn() {
    val reply = """{"tree":{"type":"row","children":[{"type":"switch","id":"sound","on":true},{"type":"switch","id":"badge"}]}}"""
    assertEquals(
      ModNode.Row(listOf(ModNode.Switch("sound", on = true), ModNode.Switch("badge", on = false))),
      assertIs<ModTree.Shown>(modTree(reply)).node,
    )
  }

  @Test
  fun aSwitchWithoutAnIdIsRefused() {
    assertIs<ModTree.Invalid>(modTree("""{"tree":{"type":"switch","on":true}}"""))
  }

  @Test
  fun readsTheGapBetweenAProgressBarsSegmentsWithinItsBounds() {
    fun gapOf(json: String) = assertIs<ModNode.Progress>(assertIs<ModTree.Shown>(modTree("""{"tree":{"type":"progress","segments":[]$json}}""")).node).gap
    assertEquals(null, gapOf(""))
    assertEquals(4, gapOf(""","gap":4"""))
    assertEquals(16, gapOf(""","gap":90"""))
    assertEquals(0, gapOf(""","gap":-2"""))
  }

  @Test
  fun readsADisclosureByItsIdWhetherItIsOpenAndTheHeaderItHolds() {
    val reply = """{"tree":{"type":"column","children":[""" +
      """{"type":"disclosure","id":"plan:a","open":true,"children":[{"type":"text","text":"Refactor"},{"type":"progress","segments":[{"color":"status.done","share":0.5}]}]},""" +
      """{"type":"disclosure","id":"plan:b"}]}}"""
    assertEquals(
      ModNode.Column(
        listOf(
          ModNode.Disclosure("plan:a", open = true, listOf(ModNode.Text("Refactor"), ModNode.Progress(listOf(ModNode.Segment("status.done", 0.5))))),
          ModNode.Disclosure("plan:b", open = false, emptyList()),
        ),
      ),
      assertIs<ModTree.Shown>(modTree(reply)).node,
    )
  }

  @Test
  fun aDisclosureWithoutAnIdIsRefused() {
    assertIs<ModTree.Invalid>(modTree("""{"tree":{"type":"disclosure","open":true,"children":[]}}"""))
    assertIs<ModTree.Invalid>(modTree("""{"tree":{"type":"disclosure","id":" ","children":[]}}"""))
  }

  @Test
  fun aDisclosureHeaderCannotHoldAPartThatTakesTheHeightLeftOrAnotherDisclosure() {
    for (part in listOf("""{"type":"terminal","id":"t"}""", """{"type":"webview","id":"w"}""", """{"type":"markdown","id":"m","text":"x"}""", """{"type":"disclosure","id":"d"}""")) {
      val inside = """{"type":"column","children":[$part]}"""
      assertIs<ModTree.Invalid>(modTree("""{"tree":{"type":"disclosure","id":"d0","children":[$inside]}}"""), part)
    }
  }

  @Test
  fun aSpinnerInADisclosureHeaderIsFound() {
    val tree = assertIs<ModTree.Shown>(modTree("""{"tree":{"type":"disclosure","id":"d","children":[{"type":"spinner"}]}}""")).node
    assertTrue(hasSpinner(tree))
  }

  @Test
  fun readsAPanelWithPartsForItsHeader() {
    val reply = """{"tree":{"type":"panel","header":[{"type":"text","text":"6"},{"type":"fill"},{"type":"switch","id":"on","on":true}],"body":{"type":"text","text":"Nothing waiting"}}}"""
    assertEquals(
      ModNode.Panel(listOf(ModNode.Text("6"), ModNode.Fill, ModNode.Switch("on", on = true)), ModNode.Text("Nothing waiting")),
      assertIs<ModTree.Shown>(modTree(reply)).node,
    )
  }

  @Test
  fun aPanelWithoutABodyShowsOnlyItsHeader() {
    assertEquals(
      ModNode.Panel(listOf(ModNode.Switch("on", on = false)), body = null),
      assertIs<ModTree.Shown>(modTree("""{"tree":{"type":"panel","header":[{"type":"switch","id":"on"}]}}""")).node,
    )
  }

  @Test
  fun aPanelInsideATreeIsRefused() {
    assertIs<ModTree.Invalid>(modTree("""{"tree":{"type":"column","children":[{"type":"panel","header":[]}]}}"""))
  }

  @Test
  fun aTerminalInAPanelsHeaderIsRefused() {
    assertIs<ModTree.Invalid>(modTree("""{"tree":{"type":"panel","header":[{"type":"terminal","id":"t"}]}}"""))
  }

  @Test
  fun anUnknownIconIsRefused() {
    assertIs<ModTree.Invalid>(modTree("""{"tree":{"type":"icon","name":"rocket"}}"""))
  }

  @Test
  fun readsAnItem() {
    val reply = """{"tree":{"type":"item","title":"Build","note":"half way","dot":"status.inProgress","size":7,"filled":true,"rails":[true],"branch":true,"up":true,"down":false,"titleColor":"dim"}}"""
    assertEquals(
      ModNode.Item("Build", "half way", ModNode.Dot("status.inProgress", size = 7, filled = true), listOf(true), branch = true, up = true, down = false, titleColor = "dim"),
      assertIs<ModTree.Shown>(modTree(reply)).node,
    )
  }

  @Test
  fun readsTheLineHeightAndLineLimitsOfAnItem() {
    fun item(options: String) = assertIs<ModNode.Item>(assertIs<ModTree.Shown>(modTree("""{"tree":{"type":"item","title":"t","note":"n"$options}}""")).node)
    assertEquals(ModNode.Item("t", "n", lineHeight = 1.5, maxLines = 0, noteMaxLines = 4), item(""","lineHeight":1.5,"maxLines":0,"noteMaxLines":4"""))
    assertEquals(ModNode.Item("t", "n", maxLines = 2, noteMaxLines = 2), item(""))
    assertEquals(ModNode.Item("t", "n", lineHeight = 3.0, maxLines = 100, noteMaxLines = 0), item(""","lineHeight":9,"maxLines":500,"noteMaxLines":-3"""))
    assertEquals(null, item(""","lineHeight":NaN""").lineHeight)
    assertEquals(4, item("").padding)
    assertEquals(6, item(""","padding":6""").padding)
    assertEquals(32, item(""","padding":900""").padding)
  }

  @Test
  fun aNullTreeHidesThePanel() {
    assertEquals(ModTree.Hidden, modTree("""{"tree":null}"""))
  }

  @Test
  fun theSameTreeAsLastTimeIsUnchanged() {
    assertEquals(ModTree.Unchanged, modTree("""{"same":true}"""))
  }

  @Test
  fun anUnknownComponentIsAnError() {
    val invalid = assertIs<ModTree.Invalid>(modTree("""{"tree":{"type":"iframe"}}"""))
    assertTrue("iframe" in invalid.message, invalid.message)
  }

  @Test
  fun aTreeDeeperThanTheLimitIsAnError() {
    val deep = (1..20).fold("""{"type":"text","text":"x"}""") { inner, _ -> """{"type":"column","children":[$inner]}""" }
    assertIs<ModTree.Invalid>(modTree("""{"tree":$deep}"""))
  }

  @Test
  fun aTreeWithTooManyNodesIsAnError() {
    val many = List(2_001) { """{"type":"spacer","size":1}""" }.joinToString(",")
    assertIs<ModTree.Invalid>(modTree("""{"tree":{"type":"column","children":[$many]}}"""))
  }

  @Test
  fun textFromTheModLosesInvisibleFormatting() {
    val tree = assertIs<ModTree.Shown>(modTree("""{"tree":{"type":"text","text":"a‮b​c"}}""")).node
    assertEquals(ModNode.Text("abc"), tree)
  }

  @Test
  fun readsTheLineHeightOfAText() {
    fun lineHeight(value: String) = assertIs<ModNode.Text>(assertIs<ModTree.Shown>(modTree("""{"tree":{"type":"text","text":"x","lineHeight":$value}}""")).node).lineHeight
    assertEquals(1.5, lineHeight("1.5"))
    assertEquals(2.0, lineHeight("2"))
    assertEquals(0.8, lineHeight("0.1"))
    assertEquals(3.0, lineHeight("40"))
    assertEquals(3.0, lineHeight("1e400"))
    assertEquals(null, lineHeight("NaN"))
    assertEquals(null, lineHeight("\"1.5\""))
    assertEquals(null, lineHeight("null"))
    assertEquals(null, assertIs<ModNode.Text>(assertIs<ModTree.Shown>(modTree("""{"tree":{"type":"text","text":"x"}}""")).node).lineHeight)
  }

  @Test
  fun sharesAndSizesAreKeptInRange() {
    val tree = assertIs<ModTree.Shown>(modTree("""{"tree":{"type":"column","children":[{"type":"progress","segments":[{"color":"fg","share":-3}]},{"type":"dot","color":"fg","size":900}]}}""")).node
    assertEquals(
      ModNode.Column(listOf(ModNode.Progress(listOf(ModNode.Segment("fg", 0.0))), ModNode.Dot("fg", size = 24, filled = true))),
      tree,
    )
  }

  @Test
  fun readsAFillAndTheBranchIcon() {
    val reply = """{"tree":{"type":"row","children":[{"type":"icon","name":"branch"},{"type":"fill"},{"type":"text","text":"x"}]}}"""
    assertEquals(
      ModNode.Row(listOf(ModNode.Icon("branch"), ModNode.Fill, ModNode.Text("x"))),
      assertIs<ModTree.Shown>(modTree(reply)).node,
    )
  }

  @Test
  fun anSvgIconCarriesTheTextOfItsFile() {
    val reply = """{"tree":{"type":"icon","name":"icons/check.svg","size":16,"color":"dim"}}"""
    assertEquals(
      ModNode.Icon("icons/check.svg", 16, "dim", svg = "<svg/>"),
      assertIs<ModTree.Shown>(modTree(reply) { if (it == "icons/check.svg") "<svg/>" else null }).node,
    )
  }

  @Test
  fun anSvgIconThatCannotBeReadIsRefused() {
    assertIs<ModTree.Invalid>(modTree("""{"tree":{"type":"icon","name":"missing.svg"}}""") { null })
    assertIs<ModTree.Invalid>(modTree("""{"tree":{"type":"icon","name":"../other/check.svg"}}""") { error("a path out of the folder is not read") })
  }

  @Test
  fun readsATerminalByItsId() {
    assertEquals(
      ModNode.Column(listOf(ModNode.Text("bar"), ModNode.Terminal("screen"))),
      assertIs<ModTree.Shown>(modTree("""{"tree":{"type":"column","children":[{"type":"text","text":"bar"},{"type":"terminal","id":"screen"}]}}""")).node,
    )
    assertIs<ModTree.Invalid>(modTree("""{"tree":{"type":"terminal"}}"""))
    assertEquals(setOf("a", "b"), terminalIds(ModNode.Column(listOf(ModNode.Terminal("a"), ModNode.Row(listOf(ModNode.Terminal("b")))))))
  }

  @Test
  fun aTreeWithMoreThanFourTerminalsIsRefused() {
    fun tree(vararg ids: String) = modTree("""{"tree":{"type":"column","children":[${ids.joinToString(",") { """{"type":"terminal","id":"$it"}""" }}]}}""")
    assertIs<ModTree.Shown>(tree("a", "b", "c", "d", "a"))
    assertIs<ModTree.Invalid>(tree("a", "b", "c", "d", "e"))
  }

  @Test
  fun readsAWebViewByItsIdWithItsUrl() {
    assertEquals(
      ModNode.Column(listOf(ModNode.WebView("preview", "http://localhost:5173"))),
      assertIs<ModTree.Shown>(modTree("""{"tree":{"type":"column","children":[{"type":"webview","id":"preview","url":"http://localhost:5173"}]}}""")).node,
    )
    assertEquals(ModNode.WebView("p", ""), assertIs<ModTree.Shown>(modTree("""{"tree":{"type":"webview","id":"p"}}""")).node)
    assertIs<ModTree.Invalid>(modTree("""{"tree":{"type":"webview","url":"http://localhost"}}"""))
    assertTrue(fillsPanel(ModNode.Column(listOf(ModNode.WebView("p", "")))))
    assertFalse(fillsPanel(ModNode.Column(listOf(ModNode.Text("bar")))))
  }

  @Test
  fun aWebViewTakesTheColorSchemeTheModGivesAndInheritsOtherwise() {
    fun scheme(value: String) = assertIs<ModNode.WebView>(assertIs<ModTree.Shown>(modTree("""{"tree":{"type":"webview","id":"p","colorScheme":$value}}""")).node).colorScheme
    assertEquals(ColorScheme.DARK, scheme("\"dark\""))
    assertEquals(ColorScheme.LIGHT, scheme("\"light\""))
    assertNull(scheme("\"sepia\""))
    assertNull(scheme("true"))
    assertNull(assertIs<ModNode.WebView>(assertIs<ModTree.Shown>(modTree("""{"tree":{"type":"webview","id":"p"}}""")).node).colorScheme)
  }

  @Test
  fun aWebViewCannotSitInAPanelsHeader() {
    assertIs<ModTree.Invalid>(modTree("""{"tree":{"type":"panel","header":[{"type":"webview","id":"p"}]}}"""))
  }

  @Test
  fun aTreeWithMoreThanTwoWebViewsIsRefused() {
    fun tree(vararg ids: String) = modTree("""{"tree":{"type":"column","children":[${ids.joinToString(",") { """{"type":"webview","id":"$it"}""" }}]}}""")
    assertIs<ModTree.Shown>(tree("a", "b", "a"))
    assertIs<ModTree.Invalid>(tree("a", "b", "c"))
  }

  @Test
  fun aMarkdownViewKeepsItsTextAndFillsThePanel() {
    val node = assertIs<ModTree.Shown>(modTree("""{"tree":{"type":"column","children":[{"type":"markdown","id":"doc","text":"# Hi"}]}}""")).node
    assertEquals(ModNode.Column(listOf(ModNode.Markdown("doc", "# Hi"))), node)
    assertTrue(fillsPanel(node))
    assertIs<ModTree.Invalid>(modTree("""{"tree":{"type":"markdown","text":"# Hi"}}"""))
  }

  @Test
  fun aMarkdownViewCannotSitInAPanelsHeaderAndATreeHoldsOne() {
    assertIs<ModTree.Invalid>(modTree("""{"tree":{"type":"panel","header":[{"type":"markdown","id":"d"}]}}"""))
    assertIs<ModTree.Invalid>(modTree("""{"tree":{"type":"column","children":[{"type":"markdown","id":"a"},{"type":"markdown","id":"b"}]}}"""))
  }

  @Test
  fun aMarkdownTextLongerThanTheLimitIsCut() {
    val long = "a".repeat(MAX_MARKDOWN_CHARS + 1)
    assertEquals(ModNode.Markdown("d", long.take(MAX_MARKDOWN_CHARS), cut = true), assertIs<ModTree.Shown>(modTree("""{"tree":{"type":"markdown","id":"d","text":"$long"}}""")).node)
    assertEquals(ModNode.Markdown("d", "a", cut = true), assertIs<ModTree.Shown>(modTree("""{"tree":{"type":"markdown","id":"d","text":"a","cut":true}}""")).node)
  }


  private fun shown(tree: String, slot: ModSlot = ModSlot.RIGHT) = assertIs<ModTree.Shown>(modTree("""{"tree":$tree}""", slot = slot)).node

  private fun refused(tree: String, slot: ModSlot = ModSlot.RIGHT) = assertIs<ModTree.Invalid>(modTree("""{"tree":$tree}""", slot = slot)).message

  @Test
  fun aScrollIsVerticalUnlessHorizontalIsGiven() {
    assertEquals(ScrollOrientation.VERTICAL, assertIs<ModNode.Scroll>(shown("""{"type":"scroll"}""")).orientation)
    assertEquals(ScrollOrientation.VERTICAL, assertIs<ModNode.Scroll>(shown("""{"type":"scroll","orientation":"diagonal"}""")).orientation)
    assertEquals(
      ModNode.Scroll(listOf(ModNode.Text("a")), gap = 4, reveal = "b", grow = 2, orientation = ScrollOrientation.HORIZONTAL),
      shown("""{"type":"scroll","orientation":"horizontal","gap":4,"reveal":"b","grow":2,"children":[{"type":"text","text":"a"}]}"""),
    )
  }

  @Test
  fun aHorizontalScrollCannotHoldAPartThatTakesTheSpaceLeft() {
    assertEquals(
      "a horizontal scroll cannot hold a terminal, a web view or a markdown view",
      refused("""{"type":"scroll","orientation":"horizontal","children":[{"type":"row","children":[{"type":"terminal","id":"t"}]}]}"""),
    )
    assertIs<ModNode.Scroll>(shown("""{"type":"scroll","children":[{"type":"terminal","id":"t"}]}"""))
  }

  @Test
  fun aHorizontalScrollMayStandInTheFooter() {
    assertIs<ModNode.Scroll>(shown("""{"type":"scroll","orientation":"horizontal"}""", ModSlot.FOOTER))
  }

  @Test
  fun aColumnPlacesItsChildrenAcrossAndARowMayAlignToTheBottom() {
    assertEquals(ColumnAlign.START, assertIs<ModNode.Column>(shown("""{"type":"column"}""")).align)
    assertEquals(ColumnAlign.CENTER, assertIs<ModNode.Column>(shown("""{"type":"column","align":"center"}""")).align)
    assertEquals(ColumnAlign.END, assertIs<ModNode.Column>(shown("""{"type":"column","align":"end"}""")).align)
    assertEquals(ColumnAlign.START, assertIs<ModNode.Column>(shown("""{"type":"column","align":"middle"}""")).align)
    assertEquals(RowAlign.BOTTOM, assertIs<ModNode.Row>(shown("""{"type":"row","align":"bottom"}""")).align)
    assertEquals(RowAlign.CENTER, assertIs<ModNode.Row>(shown("""{"type":"row","align":"center"}""")).align)
    assertEquals(RowAlign.TOP, assertIs<ModNode.Row>(shown("""{"type":"row","align":"left"}""")).align)
  }

  @Test
  fun readsTabsWithTheirItemsOnOneLineEach() {
    assertEquals(
      ModNode.Tabs("filter", "unread", listOf(ModNode.Choice("all", "All"), ModNode.Choice("unread", "Un read"))),
      shown("""{"type":"tabs","id":"filter","selected":"unread","items":[{"id":"all","label":"All"},{"id":"unread","label":"Un\nread‮"},{"id":"","label":"x"},{"id":"y"}]}"""),
    )
    assertEquals("tabs need an id", refused("""{"type":"tabs","items":[]}"""))
  }

  @Test
  fun tabsKeepEightItemsWithShortLabels() {
    val items = (1..10).joinToString(",") { """{"id":"t$it","label":"${"x".repeat(40)}"}""" }
    val tabs = assertIs<ModNode.Tabs>(shown("""{"type":"tabs","id":"t","items":[$items]}"""))
    assertEquals(MAX_TABS, tabs.items.size)
    assertEquals(MAX_TAB_LABEL, tabs.items.first().label.length)
    assertNull(tabs.selected)
  }

  @Test
  fun tabsCardsAndSelectsDoNotFitTheFooter() {
    assertEquals("tabs do not fit the footer", refused("""{"type":"tabs","id":"t"}""", ModSlot.FOOTER))
    assertEquals("a card does not fit the footer", refused("""{"type":"card"}""", ModSlot.FOOTER))
    assertEquals("a select does not fit the footer", refused("""{"type":"select","id":"s"}""", ModSlot.FOOTER))
  }

  @Test
  fun aSelectIsRefusedInAPopup() {
    assertEquals("a select cannot show in a popup", refused("""{"type":"select","id":"s"}""", ModSlot.POPUP))
    assertIs<ModNode.Tabs>(shown("""{"type":"tabs","id":"t"}""", ModSlot.POPUP))
  }

  @Test
  fun readsASelectWithUpToThirtyTwoItems() {
    val items = (1..40).joinToString(",") { """{"id":"s$it","label":"Folder $it"}""" }
    val select = assertIs<ModNode.Select>(shown("""{"type":"select","id":"folder","selected":"s2","items":[$items]}""", ModSlot.SIDEBAR))
    assertEquals("folder", select.id)
    assertEquals("s2", select.selected)
    assertEquals(MAX_SELECT_ITEMS, select.items.size)
    assertEquals(ModNode.Choice("s1", "Folder 1"), select.items.first())
    assertEquals("a select needs an id", refused("""{"type":"select"}"""))
  }

  @Test
  fun readsACheckboxWithItsLabel() {
    assertEquals(ModNode.Checkbox("done:1", true, "Write tests"), shown("""{"type":"checkbox","id":"done:1","checked":true,"label":"Write​ tests"}"""))
    assertEquals(ModNode.Checkbox("c", false, ""), shown("""{"type":"checkbox","id":"c"}"""))
    assertEquals("a checkbox needs an id", refused("""{"type":"checkbox","checked":true}"""))
  }

  @Test
  fun aBadgeHoldsOneShortLine() {
    assertEquals(ModNode.Badge("3 running", "status.inProgress", filled = true), shown("""{"type":"badge","text":"3\nrunning","color":"status.inProgress","filled":true}"""))
    assertEquals(MAX_BADGE, assertIs<ModNode.Badge>(shown("""{"type":"badge","text":"${"b".repeat(40)}"}""")).text.length)
    assertEquals(ModNode.Badge(""), shown("""{"type":"badge"}"""))
  }

  @Test
  fun aCardHoldsItsChildrenWithBoundedSpace() {
    assertEquals(ModNode.Card(listOf(ModNode.Text("a")), padding = 12, gap = 0), shown("""{"type":"card","children":[{"type":"text","text":"a"}]}"""))
    assertEquals(ModNode.Card(emptyList(), padding = 32, gap = 64), shown("""{"type":"card","padding":100,"gap":100}"""))
    assertEquals("a card cannot hold a terminal, a web view or a markdown view", refused("""{"type":"card","children":[{"type":"markdown","id":"m"}]}"""))
    assertEquals(
      "a card cannot hold a terminal, a web view or a markdown view",
      refused("""{"type":"column","children":[{"type":"terminal","id":"t"},{"type":"card","children":[{"type":"terminal","id":"t"}]}]}"""),
    )
    assertEquals(setOf("t"), terminalIds(ModNode.Card(listOf(ModNode.Terminal("t")))))
    assertTrue(hasSpinner(ModNode.Card(listOf(ModNode.Spinner()))))
  }

  @Test
  fun aCircularProgressKeepsItsValueAndSizeInRange() {
    assertEquals(ModNode.CircularProgress(0.25, size = 20, color = "status.done", track = "dim", stroke = 0.2), shown("""{"type":"circularProgress","value":0.25,"size":20,"color":"status.done","track":"dim","stroke":0.2}"""))
    assertEquals(ModNode.CircularProgress(1.0, size = 48), shown("""{"type":"circularProgress","value":3,"size":100}"""))
    assertEquals(ModNode.CircularProgress(0.0, size = 8), shown("""{"type":"circularProgress","value":-1,"size":1}"""))
  }

  @Test
  fun aSliderSnapsItsValueToItsSteps() {
    assertEquals(ModNode.Slider("opacity", 40, min = 0, max = 100, step = 10), shown("""{"type":"slider","id":"opacity","value":43,"min":0,"max":100,"step":10}"""))
    assertEquals(ModNode.Slider("s", 100, min = 0, max = 100, step = 1), shown("""{"type":"slider","id":"s","value":500}"""))
    assertEquals("a slider needs an id", refused("""{"type":"slider","value":1}"""))
  }

  @Test
  fun aSliderKeepsItsRangeBoundedAndAtMostAThousandSteps() {
    val wide = assertIs<ModNode.Slider>(shown("""{"type":"slider","id":"s","value":0,"min":-50000,"max":50000,"step":1}"""))
    assertEquals(-MAX_SLIDER, wide.min)
    assertEquals(MAX_SLIDER, wide.max)
    assertTrue((wide.max - wide.min) / wide.step <= MAX_SLIDER_STEPS)
    val backwards = assertIs<ModNode.Slider>(shown("""{"type":"slider","id":"s","value":5,"min":10,"max":3}"""))
    assertEquals(10, backwards.min)
    assertEquals(11, backwards.max)
    assertEquals(10, backwards.value)
  }

  @Test
  fun aLinkOpensOnlyHttps() {
    assertEquals(ModNode.Link("Docs", "https://example.com/a"), shown("""{"type":"link","text":"Docs‮","url":"https://example.com/a"}"""))
    assertEquals(ModNode.Link("Home", null), shown("""{"type":"link","text":"Home","url":"file:///etc/passwd"}"""))
    assertEquals(ModNode.Link("x", null), shown("""{"type":"link","text":"x","url":"https://${"a".repeat(3000)}"}"""))
    assertEquals(ModNode.Link("https://a b", "https://a\nb"), shown("""{"type":"link","url":"https://a\nb"}"""))
    assertEquals(ModNode.Link("https://example.com", "https://example.com"), shown("""{"type":"link","url":"https://example.com"}"""))
  }
}
