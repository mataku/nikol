package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.core.LensSlot
import io.github.mataku.nikol.lens.core.MAX_DIFF_CHARS
import io.github.mataku.nikol.lens.core.MAX_MARKDOWN_CHARS
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LensTreeTest {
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

    val tree = assertIs<LensTree.Shown>(lensTree(reply)).node
    assertEquals(
      LensNode.Column(
        listOf(
          LensNode.Text("Plan", TextStyle.HEADING, maxLines = 1),
          LensNode.Progress(listOf(LensNode.Segment("status.done", 0.5), LensNode.Segment("status.pending", 0.5))),
          LensNode.Row(listOf(LensNode.Rail(listOf(true, false), branch = true), LensNode.Dot("status.inProgress", size = 7, filled = true))),
          LensNode.Scroll(listOf(LensNode.Button("t1", listOf(LensNode.Text("Task"))))),
          LensNode.Spacer(8),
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
      LensNode.Column(
        listOf(
          LensNode.Row(
            listOf(
              LensNode.Text("web", width = 150, align = TextAlign.END),
              LensNode.Text("3 running", grow = false),
              LensNode.Icon("play", size = 11, color = "dim"),
              LensNode.Spinner(size = 12),
            ),
            height = 30,
          ),
          LensNode.Divider(),
          LensNode.Scroll(listOf(LensNode.Button("row-2", emptyList(), selected = true, tooltip = "Start")), reveal = "row-2"),
        ),
      ),
      assertIs<LensTree.Shown>(lensTree(reply)).node,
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
      LensNode.Column(
        listOf(
          LensNode.Row(emptyList(), align = RowAlign.CENTER),
          LensNode.Row(emptyList(), align = RowAlign.TOP),
          LensNode.Row(emptyList(), align = RowAlign.TOP),
          LensNode.Row(emptyList(), align = RowAlign.TOP),
        ),
      ),
      assertIs<LensTree.Shown>(lensTree(reply)).node,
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
      LensNode.Panel(
        emptyList(),
        LensNode.Column(
          listOf(
            LensNode.Row(emptyList(), padding = 4, paddingX = 12),
            LensNode.Row(emptyList(), paddingY = 2),
            LensNode.Row(emptyList(), paddingX = 64, paddingY = 0),
          ),
        ),
        paddingX = 4,
      ),
      assertIs<LensTree.Shown>(lensTree(reply)).node,
    )
    val plain = """{"tree":{"type":"panel","header":[],"body":null}}"""
    assertEquals(LensNode.Panel(emptyList(), null), assertIs<LensTree.Shown>(lensTree(plain)).node)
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
      LensNode.Column(
        listOf(LensNode.Text("3m", TextStyle.NOTE, opacity = 0.5, bold = true), LensNode.Spinner(12, stroke = 0.22), LensNode.Icon("plus", opacity = 0.8)),
        paddingX = 4,
        paddingY = 8,
        grow = 1,
      ),
      assertIs<LensTree.Shown>(lensTree(reply)).node,
    )
  }

  @Test
  fun anOpacityOrAStrokeOutsideItsRangeIsKeptInside() {
    val reply = """{"tree":{"type":"row","children":[{"type":"text","text":"a","opacity":3},{"type":"spinner","stroke":0.9}]}}"""
    val row = assertIs<LensNode.Row>(assertIs<LensTree.Shown>(lensTree(reply)).node)
    assertEquals(1.0 to 0.4, assertIs<LensNode.Text>(row.children[0]).opacity to assertIs<LensNode.Spinner>(row.children[1]).stroke)
  }

  @Test
  fun eachSideOfAPaddingIsReadAndBounded() {
    val reply = """{"tree":{"type":"panel","paddingLeft":8,"paddingRight":200,"header":[],"body":{"type":"column","paddingLeft":4,"children":[{"type":"row","paddingRight":12,"children":[]}]}}}"""
    val panel = assertIs<LensNode.Panel>(assertIs<LensTree.Shown>(lensTree(reply)).node)
    assertEquals(Triple(null, 8, 64), Triple(panel.paddingX, panel.paddingLeft, panel.paddingRight))
    val below = assertIs<LensNode.Panel>(assertIs<LensTree.Shown>(lensTree(reply.replace("200", "-1"))).node)
    assertEquals(0, below.paddingRight)
    val column = assertIs<LensNode.Column>(panel.body)
    assertEquals(4, column.paddingLeft)
    assertEquals(12, assertIs<LensNode.Row>(column.children.single()).paddingRight)
  }

  @Test
  fun aTextFieldIsReadOnlyWhereTheSlotAllowsOne() {
    val reply = """{"tree":{"type":"textField","id":"rename:1","value":"nikol"}}"""
    assertEquals(LensNode.TextField("rename:1", "nikol"), assertIs<LensTree.Shown>(lensTree(reply, slot = LensSlot.SIDEBAR)).node)
    assertEquals("a text field shows only in the sidebar or a popup", assertIs<LensTree.Invalid>(lensTree(reply)).message)
  }

  @Test
  fun aTextFieldsPlaceholderIsCleanedAndCut() {
    val reply = """{"tree":{"type":"textField","id":"q","value":"","placeholder":"Search\u202e sessions${"x".repeat(300)}"}}"""
    val field = assertIs<LensNode.TextField>(assertIs<LensTree.Shown>(lensTree(reply, slot = LensSlot.SIDEBAR)).node)
    assertEquals("Search sessions" + "x".repeat(MAX_TEXT_FIELD - 15), field.placeholder)
  }

  // A second field would take the focus from the first as soon as it showed.
  @Test
  fun aTreeHoldsOneTextFieldWithAnId() {
    val two = """{"tree":{"type":"column","children":[{"type":"textField","id":"a","value":""},{"type":"textField","id":"b","value":""}]}}"""
    assertEquals("a tree holds one text field at most", assertIs<LensTree.Invalid>(lensTree(two, slot = LensSlot.SIDEBAR)).message)
    assertIs<LensTree.Invalid>(lensTree("""{"tree":{"type":"textField","value":"x"}}""", slot = LensSlot.SIDEBAR))
  }

  @Test
  fun aTextFieldsValueIsCleanedAndCut() {
    val reply = """{"tree":{"type":"textField","id":"a","value":"ni\u202ekol${"x".repeat(300)}"}}"""
    val field = assertIs<LensNode.TextField>(assertIs<LensTree.Shown>(lensTree(reply, slot = LensSlot.SIDEBAR)).node)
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
      LensNode.Column(
        listOf(
          LensNode.Text("Workspaces", TextStyle.LABEL),
          LensNode.Scroll(
            listOf(
              LensNode.Button(
                "w1",
                listOf(LensNode.Row(listOf(LensNode.AgentIcon("claude-code"), LensNode.Age(1_700_000_000_000, "dim"), LensNode.Spinner(track = "status.pending")))),
                menu = listOf(LensNode.MenuItem("rename", "Rename"), LensNode.MenuItem("close", "Close")),
                joinAbove = true,
                joinBelow = true,
              ),
            ),
            grow = 1,
          ),
        ),
      ),
      assertIs<LensTree.Shown>(lensTree(reply)).node,
    )
  }

  // A label is shown in nikol's own menu, so it gets the same cleaning as any text a lens shows; an item without an id could not be told apart.
  @Test
  fun aMenuKeepsItemsWithAnIdAndALabelCleanedAndCut() {
    val items = (1..30).joinToString(",") { """{"id":"i$it","label":"Item $it"}""" }
    val reply = """{"tree":{"type":"button","id":"b","children":[],"menu":[{"id":"","label":"Empty"},{"label":"No id"},{"id":"x","label":"Close\u202e"},{"id":"y","label":"Close\nNow"},$items]}}"""
    val menu = assertIs<LensNode.Button>(assertIs<LensTree.Shown>(lensTree(reply)).node).menu
    assertEquals(listOf(LensNode.MenuItem("x", "Close"), LensNode.MenuItem("y", "Close Now")), menu.take(2))
    assertEquals(MAX_MENU_ITEMS, menu.size)
  }

  @Test
  fun readsAMenuButtonWithItsItemsAndTheOneChecked() {
    val items = (1..30).joinToString(",") { """{"id":"i$it","label":"Item $it"}""" }
    val reply = """{"tree":{"type":"menuButton","id":"order","tooltip":"Order\u202e","children":[{"type":"icon","name":"sort"}],
      "items":[{"id":"","label":"Empty"},{"id":"manual","label":"Manual\norder"},{"id":"recent","label":"Last updated first","checked":true},{"id":"z","label":"Z","checked":"yes"},$items]}}"""
    val button = assertIs<LensNode.MenuButton>(assertIs<LensTree.Shown>(lensTree(reply, LensSlot.SIDEBAR)).node)
    assertEquals("order", button.id)
    assertEquals("Order", button.tooltip)
    assertEquals(listOf(LensNode.Icon("sort")), button.children)
    assertEquals(listOf(LensNode.MenuItem("manual", "Manual order"), LensNode.MenuItem("recent", "Last updated first", checked = true), LensNode.MenuItem("z", "Z")), button.items.take(3))
    assertEquals(MAX_MENU_ITEMS, button.items.size)
  }

  // Only a menu button shows a check: in a right-click menu the items are actions, which have no state to mark.
  @Test
  fun aButtonsOwnMenuReadsNoCheck() {
    val reply = """{"tree":{"type":"button","id":"b","children":[],"menu":[{"id":"x","label":"Close","checked":true}]}}"""
    assertEquals(listOf(LensNode.MenuItem("x", "Close")), assertIs<LensNode.Button>(assertIs<LensTree.Shown>(lensTree(reply)).node).menu)
  }

  @Test
  fun aMenuButtonNeedsAnIdAndAPlaceThatCanSendItsItem() {
    assertEquals("a menu button needs an id", refused("""{"type":"menuButton","children":[]}""", LensSlot.SIDEBAR))
    assertEquals("a menu button does not fit the footer", refused("""{"type":"menuButton","id":"m"}""", LensSlot.FOOTER))
    assertEquals("a menu button cannot show in a popup", refused("""{"type":"menuButton","id":"m"}""", LensSlot.POPUP))
    assertEquals("menuButton does not fit the header", refused("""{"type":"menuButton","id":"m"}""", LensSlot.HEADER))
    assertEquals(
      "a menu button cannot hold a terminal, a web view, a markdown view or a diff view",
      refused("""{"type":"menuButton","id":"m","children":[{"type":"markdown","id":"d","text":"x"}]}""", LensSlot.RIGHT),
    )
  }

  @Test
  fun aSpinnerInsideAMenuButtonIsFound() {
    assertTrue(hasSpinner(LensNode.MenuButton("m", listOf(LensNode.Spinner()), emptyList())))
  }

  @Test
  fun anAgeNeedsTheTimeItCountsFrom() {
    assertIs<LensTree.Invalid>(lensTree("""{"tree":{"type":"age"}}"""))
    assertIs<LensTree.Invalid>(lensTree("""{"tree":{"type":"age","since":"yesterday"}}"""))
  }

  @Test
  fun readsASwitchByItsIdAndWhetherItIsOn() {
    val reply = """{"tree":{"type":"row","children":[{"type":"switch","id":"sound","on":true},{"type":"switch","id":"badge"}]}}"""
    assertEquals(
      LensNode.Row(listOf(LensNode.Switch("sound", on = true), LensNode.Switch("badge", on = false))),
      assertIs<LensTree.Shown>(lensTree(reply)).node,
    )
  }

  @Test
  fun readsACloseButtonWithItsSizeColorAndTooltip() {
    val reply = """{"tree":{"type":"row","children":[{"type":"closeButton","id":"dismiss"},{"type":"closeButton","id":"row-1","size":24,"color":"fg","tooltip":"Remove"}]}}"""
    assertEquals(
      LensNode.Row(listOf(LensNode.CloseButton("dismiss"), LensNode.CloseButton("row-1", size = 24, color = "fg", tooltip = "Remove"))),
      assertIs<LensTree.Shown>(lensTree(reply)).node,
    )
  }

  @Test
  fun aCloseButtonSizeIsHeldBetween8And48() {
    fun size(given: String) = (assertIs<LensTree.Shown>(lensTree("""{"tree":{"type":"closeButton","id":"x","size":$given}}""")).node as LensNode.CloseButton).size
    assertEquals(listOf(8, 48, 16), listOf(size("2"), size("500"), size("\"big\"")))
  }

  @Test
  fun aCloseButtonTooltipIsCutAndCleaned() {
    val long = "a".repeat(MAX_TOOLTIP + 50)
    val node = assertIs<LensTree.Shown>(lensTree("""{"tree":{"type":"closeButton","id":"x","tooltip":"‮$long"}}""")).node as LensNode.CloseButton
    assertEquals("a".repeat(MAX_TOOLTIP), node.tooltip)
  }

  @Test
  fun aCloseButtonWithoutAnIdIsRefused() {
    assertIs<LensTree.Invalid>(lensTree("""{"tree":{"type":"closeButton"}}"""))
    assertIs<LensTree.Invalid>(lensTree("""{"tree":{"type":"closeButton","id":" "}}"""))
  }

  @Test
  fun aSwitchWithoutAnIdIsRefused() {
    assertIs<LensTree.Invalid>(lensTree("""{"tree":{"type":"switch","on":true}}"""))
  }

  @Test
  fun readsTheGapBetweenAProgressBarsSegmentsWithinItsBounds() {
    fun gapOf(json: String) = assertIs<LensNode.Progress>(assertIs<LensTree.Shown>(lensTree("""{"tree":{"type":"progress","segments":[]$json}}""")).node).gap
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
      LensNode.Column(
        listOf(
          LensNode.Disclosure("plan:a", open = true, listOf(LensNode.Text("Refactor"), LensNode.Progress(listOf(LensNode.Segment("status.done", 0.5))))),
          LensNode.Disclosure("plan:b", open = false, emptyList()),
        ),
      ),
      assertIs<LensTree.Shown>(lensTree(reply)).node,
    )
  }

  @Test
  fun aDisclosuresPaddingIsReadAndKeptWithinItsRange() {
    fun padding(value: String) =
      assertIs<LensNode.Disclosure>(assertIs<LensTree.Shown>(lensTree("""{"tree":{"type":"disclosure","id":"d","padding":$value,"children":[]}}""")).node).padding
    assertEquals(4, padding("4"))
    assertEquals(32, padding("99"))
    assertEquals(0, padding("-4"))
  }

  @Test
  fun aDisclosureWithoutAnIdIsRefused() {
    assertIs<LensTree.Invalid>(lensTree("""{"tree":{"type":"disclosure","open":true,"children":[]}}"""))
    assertIs<LensTree.Invalid>(lensTree("""{"tree":{"type":"disclosure","id":" ","children":[]}}"""))
  }

  @Test
  fun aDisclosureHeaderCannotHoldAPartThatTakesTheHeightLeftOrAnotherDisclosure() {
    for (part in listOf("""{"type":"terminal","id":"t"}""", """{"type":"webview","id":"w"}""", """{"type":"markdown","id":"m","text":"x"}""", """{"type":"disclosure","id":"d"}""")) {
      val inside = """{"type":"column","children":[$part]}"""
      assertIs<LensTree.Invalid>(lensTree("""{"tree":{"type":"disclosure","id":"d0","children":[$inside]}}"""), part)
    }
  }

  @Test
  fun aSpinnerInADisclosureHeaderIsFound() {
    val tree = assertIs<LensTree.Shown>(lensTree("""{"tree":{"type":"disclosure","id":"d","children":[{"type":"spinner"}]}}""")).node
    assertTrue(hasSpinner(tree))
  }

  @Test
  fun readsAPanelWithPartsForItsHeader() {
    val reply = """{"tree":{"type":"panel","header":[{"type":"text","text":"6"},{"type":"fill"},{"type":"switch","id":"on","on":true}],"body":{"type":"text","text":"Nothing waiting"}}}"""
    assertEquals(
      LensNode.Panel(listOf(LensNode.Text("6"), LensNode.Fill, LensNode.Switch("on", on = true)), LensNode.Text("Nothing waiting")),
      assertIs<LensTree.Shown>(lensTree(reply)).node,
    )
  }

  @Test
  fun aPanelWithoutABodyShowsOnlyItsHeader() {
    assertEquals(
      LensNode.Panel(listOf(LensNode.Switch("on", on = false)), body = null),
      assertIs<LensTree.Shown>(lensTree("""{"tree":{"type":"panel","header":[{"type":"switch","id":"on"}]}}""")).node,
    )
  }

  @Test
  fun aPanelInsideATreeIsRefused() {
    assertIs<LensTree.Invalid>(lensTree("""{"tree":{"type":"column","children":[{"type":"panel","header":[]}]}}"""))
  }

  @Test
  fun aTerminalInAPanelsHeaderIsRefused() {
    assertIs<LensTree.Invalid>(lensTree("""{"tree":{"type":"panel","header":[{"type":"terminal","id":"t"}]}}"""))
  }

  @Test
  fun anUnknownIconIsRefused() {
    assertIs<LensTree.Invalid>(lensTree("""{"tree":{"type":"icon","name":"rocket"}}"""))
  }

  @Test
  fun readsAnItem() {
    val reply = """{"tree":{"type":"item","title":"Build","note":"half way","dot":"status.inProgress","size":7,"filled":true,"rails":[true],"branch":true,"up":true,"down":false,"titleColor":"dim"}}"""
    assertEquals(
      LensNode.Item("Build", "half way", LensNode.Dot("status.inProgress", size = 7, filled = true), listOf(true), branch = true, up = true, down = false, titleColor = "dim"),
      assertIs<LensTree.Shown>(lensTree(reply)).node,
    )
  }

  @Test
  fun readsTheLineHeightAndLineLimitsOfAnItem() {
    fun item(options: String) = assertIs<LensNode.Item>(assertIs<LensTree.Shown>(lensTree("""{"tree":{"type":"item","title":"t","note":"n"$options}}""")).node)
    assertEquals(LensNode.Item("t", "n", lineHeight = 1.5, maxLines = 0, noteMaxLines = 4), item(""","lineHeight":1.5,"maxLines":0,"noteMaxLines":4"""))
    assertEquals(LensNode.Item("t", "n", maxLines = 2, noteMaxLines = 2), item(""))
    assertEquals(LensNode.Item("t", "n", lineHeight = 3.0, maxLines = 100, noteMaxLines = 0), item(""","lineHeight":9,"maxLines":500,"noteMaxLines":-3"""))
    assertEquals(null, item(""","lineHeight":NaN""").lineHeight)
    assertEquals(4, item("").padding)
    assertEquals(6, item(""","padding":6""").padding)
    assertEquals(32, item(""","padding":900""").padding)
  }

  @Test
  fun aNullTreeHidesThePanel() {
    assertEquals(LensTree.Hidden, lensTree("""{"tree":null}"""))
  }

  @Test
  fun theSameTreeAsLastTimeIsUnchanged() {
    assertEquals(LensTree.Unchanged, lensTree("""{"same":true}"""))
  }

  @Test
  fun anUnknownComponentIsAnError() {
    val invalid = assertIs<LensTree.Invalid>(lensTree("""{"tree":{"type":"iframe"}}"""))
    assertTrue("iframe" in invalid.message, invalid.message)
  }

  @Test
  fun aTreeDeeperThanTheLimitIsAnError() {
    val deep = (1..20).fold("""{"type":"text","text":"x"}""") { inner, _ -> """{"type":"column","children":[$inner]}""" }
    assertIs<LensTree.Invalid>(lensTree("""{"tree":$deep}"""))
  }

  @Test
  fun aTreeWithTooManyNodesIsAnError() {
    val many = List(2_001) { """{"type":"spacer","size":1}""" }.joinToString(",")
    assertIs<LensTree.Invalid>(lensTree("""{"tree":{"type":"column","children":[$many]}}"""))
  }

  @Test
  fun textFromTheLensLosesInvisibleFormatting() {
    val tree = assertIs<LensTree.Shown>(lensTree("""{"tree":{"type":"text","text":"a‮b​c"}}""")).node
    assertEquals(LensNode.Text("abc"), tree)
  }

  @Test
  fun readsTheLineHeightOfAText() {
    fun lineHeight(value: String) = assertIs<LensNode.Text>(assertIs<LensTree.Shown>(lensTree("""{"tree":{"type":"text","text":"x","lineHeight":$value}}""")).node).lineHeight
    assertEquals(1.5, lineHeight("1.5"))
    assertEquals(2.0, lineHeight("2"))
    assertEquals(0.8, lineHeight("0.1"))
    assertEquals(3.0, lineHeight("40"))
    assertEquals(3.0, lineHeight("1e400"))
    assertEquals(null, lineHeight("NaN"))
    assertEquals(null, lineHeight("\"1.5\""))
    assertEquals(null, lineHeight("null"))
    assertEquals(null, assertIs<LensNode.Text>(assertIs<LensTree.Shown>(lensTree("""{"tree":{"type":"text","text":"x"}}""")).node).lineHeight)
  }

  @Test
  fun progressKeepsSharesAboveOneInProportion() {
    val tree = assertIs<LensTree.Shown>(
      lensTree("""{"tree":{"type":"progress","segments":[{"color":"fg","share":5},{"color":"dim","share":2},{"color":"fg","share":0.5},{"color":"dim","share":1e999}]}}"""),
    ).node
    assertEquals(listOf(5.0, 2.0, 0.5, 1e15), assertIs<LensNode.Progress>(tree).segments.map { it.share })
  }

  @Test
  fun sharesAndSizesAreKeptInRange() {
    val tree = assertIs<LensTree.Shown>(lensTree("""{"tree":{"type":"column","children":[{"type":"progress","segments":[{"color":"fg","share":-3}]},{"type":"dot","color":"fg","size":900}]}}""")).node
    assertEquals(
      LensNode.Column(listOf(LensNode.Progress(listOf(LensNode.Segment("fg", 0.0))), LensNode.Dot("fg", size = 24, filled = true))),
      tree,
    )
  }

  @Test
  fun readsAFillAndTheBranchIcon() {
    val reply = """{"tree":{"type":"row","children":[{"type":"icon","name":"branch"},{"type":"fill"},{"type":"text","text":"x"}]}}"""
    assertEquals(
      LensNode.Row(listOf(LensNode.Icon("branch"), LensNode.Fill, LensNode.Text("x"))),
      assertIs<LensTree.Shown>(lensTree(reply)).node,
    )
  }

  @Test
  fun anSvgIconCarriesTheTextOfItsFile() {
    val reply = """{"tree":{"type":"icon","name":"icons/check.svg","size":16,"color":"dim"}}"""
    assertEquals(
      LensNode.Icon("icons/check.svg", 16, "dim", svg = "<svg/>"),
      assertIs<LensTree.Shown>(lensTree(reply) { if (it == "icons/check.svg") "<svg/>" else null }).node,
    )
  }

  @Test
  fun anSvgIconThatCannotBeReadIsRefused() {
    assertIs<LensTree.Invalid>(lensTree("""{"tree":{"type":"icon","name":"missing.svg"}}""") { null })
    assertIs<LensTree.Invalid>(lensTree("""{"tree":{"type":"icon","name":"../other/check.svg"}}""") { error("a path out of the folder is not read") })
  }

  @Test
  fun readsATerminalByItsId() {
    assertEquals(
      LensNode.Column(listOf(LensNode.Text("bar"), LensNode.Terminal("screen"))),
      assertIs<LensTree.Shown>(lensTree("""{"tree":{"type":"column","children":[{"type":"text","text":"bar"},{"type":"terminal","id":"screen"}]}}""")).node,
    )
    assertIs<LensTree.Invalid>(lensTree("""{"tree":{"type":"terminal"}}"""))
    assertEquals(setOf("a", "b"), terminalIds(LensNode.Column(listOf(LensNode.Terminal("a"), LensNode.Row(listOf(LensNode.Terminal("b")))))))
  }

  @Test
  fun aTreeWithMoreThanFourTerminalsIsRefused() {
    fun tree(vararg ids: String) = lensTree("""{"tree":{"type":"column","children":[${ids.joinToString(",") { """{"type":"terminal","id":"$it"}""" }}]}}""")
    assertIs<LensTree.Shown>(tree("a", "b", "c", "d", "a"))
    assertIs<LensTree.Invalid>(tree("a", "b", "c", "d", "e"))
  }

  @Test
  fun readsAWebViewByItsIdWithItsUrl() {
    assertEquals(
      LensNode.Column(listOf(LensNode.WebView("preview", "http://localhost:5173"))),
      assertIs<LensTree.Shown>(lensTree("""{"tree":{"type":"column","children":[{"type":"webview","id":"preview","url":"http://localhost:5173"}]}}""")).node,
    )
    assertEquals(LensNode.WebView("p", ""), assertIs<LensTree.Shown>(lensTree("""{"tree":{"type":"webview","id":"p"}}""")).node)
    assertIs<LensTree.Invalid>(lensTree("""{"tree":{"type":"webview","url":"http://localhost"}}"""))
    assertTrue(fillsPanel(LensNode.Column(listOf(LensNode.WebView("p", "")))))
    assertFalse(fillsPanel(LensNode.Column(listOf(LensNode.Text("bar")))))
  }

  @Test
  fun aWebViewTakesTheColorSchemeTheLensGivesAndInheritsOtherwise() {
    fun scheme(value: String) = assertIs<LensNode.WebView>(assertIs<LensTree.Shown>(lensTree("""{"tree":{"type":"webview","id":"p","colorScheme":$value}}""")).node).colorScheme
    assertEquals(ColorScheme.DARK, scheme("\"dark\""))
    assertEquals(ColorScheme.LIGHT, scheme("\"light\""))
    assertNull(scheme("\"sepia\""))
    assertNull(scheme("true"))
    assertNull(assertIs<LensNode.WebView>(assertIs<LensTree.Shown>(lensTree("""{"tree":{"type":"webview","id":"p"}}""")).node).colorScheme)
  }

  @Test
  fun aWebViewCannotSitInAPanelsHeader() {
    assertIs<LensTree.Invalid>(lensTree("""{"tree":{"type":"panel","header":[{"type":"webview","id":"p"}]}}"""))
  }

  @Test
  fun aTreeWithMoreThanTwoWebViewsIsRefused() {
    fun tree(vararg ids: String) = lensTree("""{"tree":{"type":"column","children":[${ids.joinToString(",") { """{"type":"webview","id":"$it"}""" }}]}}""")
    assertIs<LensTree.Shown>(tree("a", "b", "a"))
    assertIs<LensTree.Invalid>(tree("a", "b", "c"))
  }

  @Test
  fun aMarkdownViewKeepsItsTextAndFillsThePanel() {
    val node = assertIs<LensTree.Shown>(lensTree("""{"tree":{"type":"column","children":[{"type":"markdown","id":"doc","text":"# Hi"}]}}""")).node
    assertEquals(LensNode.Column(listOf(LensNode.Markdown("doc", "# Hi"))), node)
    assertTrue(fillsPanel(node))
    assertIs<LensTree.Invalid>(lensTree("""{"tree":{"type":"markdown","text":"# Hi"}}"""))
  }

  @Test
  fun aMarkdownViewCannotSitInAPanelsHeaderAndATreeHoldsOne() {
    assertIs<LensTree.Invalid>(lensTree("""{"tree":{"type":"panel","header":[{"type":"markdown","id":"d"}]}}"""))
    assertIs<LensTree.Invalid>(lensTree("""{"tree":{"type":"column","children":[{"type":"markdown","id":"a"},{"type":"markdown","id":"b"}]}}"""))
  }

  @Test
  fun aPanelShowsItsTitleUnlessItSaysNot() {
    assertEquals(true, (shown("""{"type":"panel","header":[]}""") as LensNode.Panel).showTitle)
    assertEquals(false, (shown("""{"type":"panel","header":[],"showTitle":false}""") as LensNode.Panel).showTitle)
  }

  @Test
  fun aDiffViewKeepsItsTextAndFillsThePanel() {
    val node = assertIs<LensTree.Shown>(lensTree("""{"tree":{"type":"column","children":[{"type":"diff","id":"a.txt","text":"@@ -1 +1 @@"}]}}""")).node
    assertEquals(LensNode.Column(listOf(LensNode.Diff("a.txt", "@@ -1 +1 @@"))), node)
    assertTrue(fillsPanel(node))
    assertIs<LensTree.Invalid>(lensTree("""{"tree":{"type":"diff","text":"x"}}"""))
  }

  @Test
  fun aDiffViewCannotSitInAHeaderACardOrAHorizontalScrollAndATreeHoldsOne() {
    for (tree in listOf(
      """{"type":"panel","header":[{"type":"diff","id":"d"}]}""",
      """{"type":"card","children":[{"type":"diff","id":"d"}]}""",
      """{"type":"scroll","orientation":"horizontal","children":[{"type":"diff","id":"d"}]}""",
      """{"type":"disclosure","id":"x","children":[{"type":"diff","id":"d"}]}""",
      """{"type":"column","children":[{"type":"diff","id":"a"},{"type":"diff","id":"b"}]}""",
    )) {
      assertIs<LensTree.Invalid>(lensTree("""{"tree":$tree}"""), tree)
    }
  }

  @Test
  fun aDiffTextLongerThanTheLimitIsCut() {
    val long = "a".repeat(MAX_DIFF_CHARS + 1)
    assertEquals(LensNode.Diff("d", long.take(MAX_DIFF_CHARS), cut = true), assertIs<LensTree.Shown>(lensTree("""{"tree":{"type":"diff","id":"d","text":"$long"}}""")).node)
    assertEquals(LensNode.Diff("d", "a", cut = true), assertIs<LensTree.Shown>(lensTree("""{"tree":{"type":"diff","id":"d","text":"a","cut":true}}""")).node)
  }

  @Test
  fun aMarkdownTextLongerThanTheLimitIsCut() {
    val long = "a".repeat(MAX_MARKDOWN_CHARS + 1)
    assertEquals(LensNode.Markdown("d", long.take(MAX_MARKDOWN_CHARS), cut = true), assertIs<LensTree.Shown>(lensTree("""{"tree":{"type":"markdown","id":"d","text":"$long"}}""")).node)
    assertEquals(LensNode.Markdown("d", "a", cut = true), assertIs<LensTree.Shown>(lensTree("""{"tree":{"type":"markdown","id":"d","text":"a","cut":true}}""")).node)
  }


  @Test
  fun readsTheFontSizeOfATextWithinItsRange() {
    fun fontSize(value: String) = assertIs<LensNode.Text>(shown("""{"type":"text","text":"x","fontSize":$value}""")).fontSize
    assertEquals(15, fontSize("15"))
    assertEquals(8, fontSize("2"))
    assertEquals(8, fontSize("-4"))
    assertEquals(32, fontSize("400"))
    assertEquals(null, fontSize("\"15\""))
    assertEquals(null, fontSize("12.5"))
    assertEquals(null, fontSize("null"))
    assertEquals(null, assertIs<LensNode.Text>(shown("""{"type":"text","text":"x"}""")).fontSize)
  }

  @Test
  fun readsTheFontSizeOfEveryPartThatDrawsText() {
    assertEquals(LensNode.Item("t", "n", fontSize = 15, noteFontSize = 10), shown("""{"type":"item","title":"t","note":"n","fontSize":15,"noteFontSize":10}"""))
    assertEquals(LensNode.Item("t", "n", fontSize = 32, noteFontSize = 8), shown("""{"type":"item","title":"t","note":"n","fontSize":99,"noteFontSize":1}"""))
    assertEquals(LensNode.Age(1_000, fontSize = 10), shown("""{"type":"age","since":1000,"fontSize":10}"""))
    assertEquals(LensNode.Age(1_000), shown("""{"type":"age","since":1000}"""))
    assertEquals(LensNode.TextField("a", "x", fontSize = 16), shown("""{"type":"textField","id":"a","value":"x","fontSize":16}""", LensSlot.SIDEBAR))
    assertEquals(LensNode.HeaderButton("a", fontSize = 12), shown("""{"type":"headerButton","id":"a","fontSize":12}""", LensSlot.HEADER))
    assertEquals(LensNode.Text("x", grow = false, fontSize = 12), shown("""{"type":"text","text":"x","fontSize":12}""", LensSlot.HEADER))
  }

  private fun shown(tree: String, slot: LensSlot = LensSlot.RIGHT) = assertIs<LensTree.Shown>(lensTree("""{"tree":$tree}""", slot = slot)).node

  private fun refused(tree: String, slot: LensSlot = LensSlot.RIGHT) = assertIs<LensTree.Invalid>(lensTree("""{"tree":$tree}""", slot = slot)).message

  @Test
  fun aScrollIsVerticalUnlessHorizontalIsGiven() {
    assertEquals(ScrollOrientation.VERTICAL, assertIs<LensNode.Scroll>(shown("""{"type":"scroll"}""")).orientation)
    assertEquals(ScrollOrientation.VERTICAL, assertIs<LensNode.Scroll>(shown("""{"type":"scroll","orientation":"diagonal"}""")).orientation)
    assertEquals(
      LensNode.Scroll(listOf(LensNode.Text("a")), gap = 4, reveal = "b", grow = 2, orientation = ScrollOrientation.HORIZONTAL),
      shown("""{"type":"scroll","orientation":"horizontal","gap":4,"reveal":"b","grow":2,"children":[{"type":"text","text":"a"}]}"""),
    )
  }

  @Test
  fun aHorizontalScrollCannotHoldAPartThatTakesTheSpaceLeft() {
    assertEquals(
      "a horizontal scroll cannot hold a terminal, a web view, a markdown view or a diff view",
      refused("""{"type":"scroll","orientation":"horizontal","children":[{"type":"row","children":[{"type":"terminal","id":"t"}]}]}"""),
    )
    assertIs<LensNode.Scroll>(shown("""{"type":"scroll","children":[{"type":"terminal","id":"t"}]}"""))
  }

  @Test
  fun aHorizontalScrollMayStandInTheFooter() {
    assertIs<LensNode.Scroll>(shown("""{"type":"scroll","orientation":"horizontal"}""", LensSlot.FOOTER))
  }

  @Test
  fun aColumnPlacesItsChildrenAcrossAndARowMayAlignToTheBottom() {
    assertEquals(ColumnAlign.START, assertIs<LensNode.Column>(shown("""{"type":"column"}""")).align)
    assertEquals(ColumnAlign.CENTER, assertIs<LensNode.Column>(shown("""{"type":"column","align":"center"}""")).align)
    assertEquals(ColumnAlign.END, assertIs<LensNode.Column>(shown("""{"type":"column","align":"end"}""")).align)
    assertEquals(ColumnAlign.START, assertIs<LensNode.Column>(shown("""{"type":"column","align":"middle"}""")).align)
    assertEquals(RowAlign.BOTTOM, assertIs<LensNode.Row>(shown("""{"type":"row","align":"bottom"}""")).align)
    assertEquals(RowAlign.TOP, assertIs<LensNode.Row>(shown("""{"type":"row","align":"left"}""")).align)
  }

  @Test
  fun readsTabsWithTheirItemsOnOneLineEach() {
    assertEquals(
      LensNode.Tabs("filter", "unread", listOf(LensNode.Choice("all", "All"), LensNode.Choice("unread", "Un read"))),
      shown("""{"type":"tabs","id":"filter","selected":"unread","items":[{"id":"all","label":"All"},{"id":"unread","label":"Un\nread‮"},{"id":"","label":"x"},{"id":"y"}]}"""),
    )
    assertEquals("tabs need an id", refused("""{"type":"tabs","items":[]}"""))
  }

  @Test
  fun tabsKeepEightItemsWithShortLabels() {
    val items = (1..10).joinToString(",") { """{"id":"t$it","label":"${"x".repeat(40)}"}""" }
    val tabs = assertIs<LensNode.Tabs>(shown("""{"type":"tabs","id":"t","items":[$items]}"""))
    assertEquals(MAX_TABS, tabs.items.size)
    assertEquals(MAX_TAB_LABEL, tabs.items.first().label.length)
    assertNull(tabs.selected)
  }

  @Test
  fun tabsCardsAndSelectsDoNotFitTheFooter() {
    assertEquals("tabs do not fit the footer", refused("""{"type":"tabs","id":"t"}""", LensSlot.FOOTER))
    assertEquals("a card does not fit the footer", refused("""{"type":"card"}""", LensSlot.FOOTER))
    assertEquals("a select does not fit the footer", refused("""{"type":"select","id":"s"}""", LensSlot.FOOTER))
  }

  @Test
  fun aSelectIsRefusedInAPopup() {
    assertEquals("a select cannot show in a popup", refused("""{"type":"select","id":"s"}""", LensSlot.POPUP))
    assertIs<LensNode.Tabs>(shown("""{"type":"tabs","id":"t"}""", LensSlot.POPUP))
  }

  @Test
  fun readsASelectWithUpToThirtyTwoItems() {
    val items = (1..40).joinToString(",") { """{"id":"s$it","label":"Folder $it"}""" }
    val select = assertIs<LensNode.Select>(shown("""{"type":"select","id":"folder","selected":"s2","items":[$items]}""", LensSlot.SIDEBAR))
    assertEquals("folder", select.id)
    assertEquals("s2", select.selected)
    assertEquals(MAX_SELECT_ITEMS, select.items.size)
    assertEquals(LensNode.Choice("s1", "Folder 1"), select.items.first())
    assertEquals("a select needs an id", refused("""{"type":"select"}"""))
  }

  @Test
  fun readsACheckboxWithItsLabel() {
    assertEquals(LensNode.Checkbox("done:1", true, "Write tests"), shown("""{"type":"checkbox","id":"done:1","checked":true,"label":"Write​ tests"}"""))
    assertEquals(LensNode.Checkbox("c", false, ""), shown("""{"type":"checkbox","id":"c"}"""))
    assertEquals("a checkbox needs an id", refused("""{"type":"checkbox","checked":true}"""))
  }

  @Test
  fun aBadgeHoldsOneShortLine() {
    assertEquals(LensNode.Badge("3 running", "status.inProgress", filled = true), shown("""{"type":"badge","text":"3\nrunning","color":"status.inProgress","filled":true}"""))
    assertEquals(MAX_BADGE, assertIs<LensNode.Badge>(shown("""{"type":"badge","text":"${"b".repeat(40)}"}""")).text.length)
    assertEquals(LensNode.Badge(""), shown("""{"type":"badge"}"""))
  }

  @Test
  fun aCardHoldsItsChildrenWithBoundedSpace() {
    assertEquals(LensNode.Card(listOf(LensNode.Text("a")), padding = 12, gap = 0), shown("""{"type":"card","children":[{"type":"text","text":"a"}]}"""))
    assertEquals(LensNode.Card(emptyList(), padding = 32, gap = 64), shown("""{"type":"card","padding":100,"gap":100}"""))
    assertEquals("a card cannot hold a terminal, a web view, a markdown view or a diff view", refused("""{"type":"card","children":[{"type":"markdown","id":"m"}]}"""))
    assertEquals(
      "a card cannot hold a terminal, a web view, a markdown view or a diff view",
      refused("""{"type":"column","children":[{"type":"terminal","id":"t"},{"type":"card","children":[{"type":"terminal","id":"t"}]}]}"""),
    )
    assertEquals(setOf("t"), terminalIds(LensNode.Card(listOf(LensNode.Terminal("t")))))
    assertTrue(hasSpinner(LensNode.Card(listOf(LensNode.Spinner()))))
  }

  @Test
  fun aCircularProgressKeepsItsValueAndSizeInRange() {
    assertEquals(LensNode.CircularProgress(0.25, size = 20, color = "status.done", track = "dim", stroke = 0.2), shown("""{"type":"circularProgress","value":0.25,"size":20,"color":"status.done","track":"dim","stroke":0.2}"""))
    assertEquals(LensNode.CircularProgress(1.0, size = 48), shown("""{"type":"circularProgress","value":3,"size":100}"""))
    assertEquals(LensNode.CircularProgress(0.0, size = 8), shown("""{"type":"circularProgress","value":-1,"size":1}"""))
  }

  @Test
  fun aSliderSnapsItsValueToItsSteps() {
    assertEquals(LensNode.Slider("opacity", 40, min = 0, max = 100, step = 10), shown("""{"type":"slider","id":"opacity","value":43,"min":0,"max":100,"step":10}"""))
    assertEquals(LensNode.Slider("s", 100, min = 0, max = 100, step = 1), shown("""{"type":"slider","id":"s","value":500}"""))
    assertEquals("a slider needs an id", refused("""{"type":"slider","value":1}"""))
  }

  @Test
  fun aSliderKeepsItsRangeBoundedAndAtMostAThousandSteps() {
    val wide = assertIs<LensNode.Slider>(shown("""{"type":"slider","id":"s","value":0,"min":-50000,"max":50000,"step":1}"""))
    assertEquals(-MAX_SLIDER, wide.min)
    assertEquals(MAX_SLIDER, wide.max)
    assertTrue((wide.max - wide.min) / wide.step <= MAX_SLIDER_STEPS)
    val backwards = assertIs<LensNode.Slider>(shown("""{"type":"slider","id":"s","value":5,"min":10,"max":3}"""))
    assertEquals(10, backwards.min)
    assertEquals(11, backwards.max)
    assertEquals(10, backwards.value)
  }

  @Test
  fun aLinkOpensOnlyHttps() {
    assertEquals(LensNode.Link("Docs", "https://example.com/a"), shown("""{"type":"link","text":"Docs‮","url":"https://example.com/a"}"""))
    assertEquals(LensNode.Link("Home", null), shown("""{"type":"link","text":"Home","url":"file:///etc/passwd"}"""))
    assertEquals(LensNode.Link("x", null), shown("""{"type":"link","text":"x","url":"https://${"a".repeat(3000)}"}"""))
    assertEquals(LensNode.Link("https://a b", "https://a\nb"), shown("""{"type":"link","url":"https://a\nb"}"""))
    assertEquals(LensNode.Link("https://example.com", "https://example.com"), shown("""{"type":"link","url":"https://example.com"}"""))
  }

  @Test
  fun aColumnReadsItsIdAndTheGroupItIsReorderedIn() {
    val column = assertIs<LensNode.Column>(shown("""{"type":"column","id":"workspace:1","reorder":"workspaces","children":[]}"""))
    assertEquals("workspace:1", column.id)
    assertEquals("workspaces", column.reorder)
    assertEquals(LensNode.Column(emptyList()), shown("""{"type":"column","children":[]}"""))
  }

  @Test
  fun aColumnReorderedWithoutAnIdIsInvalid() {
    assertEquals("a column with reorder needs an id", assertIs<LensTree.Invalid>(lensTree("""{"tree":{"type":"column","reorder":"w","children":[]}}""")).message)
  }

  @Test
  fun aColumnsReorderGroupIsOneShortLine() {
    val column = assertIs<LensNode.Column>(shown("""{"type":"column","id":"c","reorder":"${"g".repeat(100)}\n","children":[]}"""))
    assertEquals(MAX_REORDER_GROUP, column.reorder?.length)
    assertEquals(null, assertIs<LensNode.Column>(shown("""{"type":"column","id":"c","reorder":"  ","children":[]}""")).reorder)
  }

  @Test
  fun aHeaderLensPlacesHeaderButtonsBesideItsOwnParts() {
    val svgs = mapOf("icons/box.svg" to "<svg/>")
    val reply = """{"tree":{"type":"row","children":[
      {"type":"headerButton","id":"scheduler"},
      {"type":"divider","orientation":"vertical"},
      {"type":"headerButton","id":"containers","icon":"icons/box.svg","label":"Containers‮","tooltip":"Docker"},
      {"type":"spacer","size":8},
      {"type":"button","id":"settings","children":[{"type":"icon","name":"plus"},{"type":"text","text":"Settings"}]},
      {"type":"spinner"}
    ]}}"""
    assertEquals(
      LensNode.Row(
        listOf(
          LensNode.HeaderButton("scheduler"),
          LensNode.Divider(vertical = true),
          LensNode.HeaderButton("containers", icon = "icons/box.svg", svg = "<svg/>", label = "Containers", tooltip = "Docker"),
          LensNode.Spacer(8),
          LensNode.Button("settings", listOf(LensNode.Icon("plus"), LensNode.Text("Settings", grow = false))),
          LensNode.Spinner(),
        ),
        align = RowAlign.CENTER,
      ),
      assertIs<LensTree.Shown>(lensTree(reply, LensSlot.HEADER, svgs::get)).node,
    )
  }

  @Test
  fun aHeaderButtonsLabelIsOneShortLineAndItsIconMustRead() {
    assertEquals(LensNode.HeaderButton("a", label = "Twelve chars"), shown("""{"type":"headerButton","id":"a","label":"Twelve chars and more\n"}""", LensSlot.HEADER))
    assertEquals(LensNode.HeaderButton("a", icon = "play"), shown("""{"type":"headerButton","id":"a","icon":"play"}""", LensSlot.HEADER))
    assertEquals("cannot read the icon \"missing.svg\" in the lens's folder", refused("""{"type":"headerButton","id":"a","icon":"missing.svg"}""", LensSlot.HEADER))
    assertEquals("unknown icon \"rocket\"", refused("""{"type":"headerButton","id":"a","icon":"rocket"}""", LensSlot.HEADER))
    assertEquals("a header button needs an id", refused("""{"type":"headerButton"}""", LensSlot.HEADER))
  }

  @Test
  fun aHeaderButtonShowsOnlyInTheHeader() {
    for (slot in LensSlot.entries - LensSlot.HEADER) {
      assertEquals("a header button shows only in the header", refused("""{"type":"headerButton","id":"a"}""", slot), slot.id)
    }
  }

  @Test
  fun theHeaderTakesOnlyPartsThatFitItsOneLine() {
    for (type in listOf("column", "scroll", "item", "progress", "card", "tabs", "select", "slider", "checkbox", "switch", "textField", "terminal", "webview", "markdown", "panel", "disclosure")) {
      assertEquals("$type does not fit the header", refused("""{"type":"row","children":[{"type":"$type","id":"x"}]}""", LensSlot.HEADER), type)
    }
  }

  @Test
  fun aFillOrAGrowingTextInTheHeaderTakesNoWidth() {
    assertEquals(
      LensNode.Row(listOf(LensNode.Spacer(0), LensNode.Text("x", grow = false)), align = RowAlign.CENTER),
      shown("""{"type":"row","children":[{"type":"fill"},{"type":"text","text":"x"}]}""", LensSlot.HEADER),
    )
  }

  @Test
  fun aDividerIsHorizontalUnlessVerticalIsGiven() {
    assertEquals(LensNode.Divider(), shown("""{"type":"divider"}"""))
    assertEquals(LensNode.Divider(), shown("""{"type":"divider","orientation":"sideways"}"""))
    assertEquals(LensNode.Divider(vertical = true), shown("""{"type":"divider","orientation":"vertical"}"""))
  }
}
