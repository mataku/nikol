package io.github.mataku.nikol.app.view

import kotlin.test.Test
import kotlin.test.assertEquals

class CompositionTest {
  private val committed = ArrayList<String>()
  private val composition = Composition { committed += it }

  @Test
  fun committingReplacesTheComposingText() {
    composition.compose("にほん")
    composition.commit("日本")
    assertEquals("", composition.text)
    assertEquals(listOf("日本"), committed)
  }

  @Test
  fun anEmptyCommitOnlyClears() {
    composition.compose("あ")
    composition.commit("")
    composition.compose("い")
    assertEquals("い", composition.text)
    assertEquals(emptyList(), committed)
  }

  @Test
  fun finishingCommitsExactlyOnce() {
    composition.compose("あ")
    composition.finish()
    composition.finish()
    assertEquals(listOf("あ"), committed)
    assertEquals("", composition.text)
  }

  @Test
  fun finishingAfterThePlatformCommittedSendsNothingMore() {
    composition.compose("あ")
    composition.commit("あ")
    composition.finish()
    assertEquals(listOf("あ"), committed)
  }
}
