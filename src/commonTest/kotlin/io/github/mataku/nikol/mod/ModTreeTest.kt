package io.github.mataku.nikol.mod

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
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
  fun readsAnItem() {
    val reply = """{"tree":{"type":"item","title":"Build","note":"half way","dot":"status.inProgress","size":7,"filled":true,"rails":[true],"branch":true,"up":true,"down":false,"titleColor":"dim"}}"""
    assertEquals(
      ModNode.Item("Build", "half way", ModNode.Dot("status.inProgress", size = 7, filled = true), listOf(true), branch = true, up = true, down = false, titleColor = "dim"),
      assertIs<ModTree.Shown>(modTree(reply)).node,
    )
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
  fun sharesAndSizesAreKeptInRange() {
    val tree = assertIs<ModTree.Shown>(modTree("""{"tree":{"type":"column","children":[{"type":"progress","segments":[{"color":"fg","share":-3}]},{"type":"dot","color":"fg","size":900}]}}""")).node
    assertEquals(
      ModNode.Column(listOf(ModNode.Progress(listOf(ModNode.Segment("fg", 0.0))), ModNode.Dot("fg", size = 24, filled = true))),
      tree,
    )
  }
}
