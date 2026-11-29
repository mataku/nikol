package io.github.mataku.nikol.ui

import io.github.mataku.nikol.chrome.SidebarModel
import io.github.mataku.nikol.chrome.TabBarModel
import io.github.mataku.nikol.terminal.Theme
import kotlin.reflect.KClass
import kotlin.test.Test
import kotlin.test.assertEquals

// The Compose compiler reports leave classes from commonMain unmarked even when it infers them stable, so the field it writes into each class is read instead.
class ChromeStabilityTest {
  private fun stability(type: KClass<*>): Int = type.java.getField("\$stable").getInt(null)

  @Test
  fun whatTheSidebarAndTheTabBarTakeIsStable() {
    listOf(SidebarModel::class, TabBarModel::class, HeaderButton::class, Theme::class).forEach { assertEquals(0, stability(it), "${it.simpleName} is not stable") }
  }
}
