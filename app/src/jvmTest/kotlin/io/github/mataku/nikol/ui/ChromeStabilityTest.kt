package io.github.mataku.nikol.ui

import io.github.mataku.nikol.chrome.FindBarModel
import io.github.mataku.nikol.chrome.PaneAreaModel
import io.github.mataku.nikol.chrome.PaneHeaderModel
import io.github.mataku.nikol.chrome.ShownWorkerModel
import io.github.mataku.nikol.chrome.SplitModel
import io.github.mataku.nikol.chrome.TabBarModel
import io.github.mataku.nikol.input.KeyAction
import io.github.mataku.nikol.input.KeyChord
import io.github.mataku.nikol.input.KeyRow
import io.github.mataku.nikol.input.PopupLens
import io.github.mataku.nikol.lens.LensButton
import io.github.mataku.nikol.delegation.AgentDefinition
import io.github.mataku.nikol.settings.InterfaceType
import io.github.mataku.nikol.settings.KeyBinding
import io.github.mataku.nikol.settings.Settings
import io.github.mataku.nikol.sound.SoundChoices
import io.github.mataku.nikol.sound.SoundRef
import io.github.mataku.nikol.terminal.ResolvedTheme
import io.github.mataku.nikol.terminal.Theme
import kotlin.reflect.KClass
import kotlin.test.Test
import kotlin.test.assertEquals

// The Compose compiler reports leave classes from commonMain unmarked even when it infers them stable, so the field it writes into each class is read instead.
class ChromeStabilityTest {
  private fun stability(type: KClass<*>): Int = type.java.getField("\$stable").getInt(null)

  @Test
  fun whatTheSidebarAndTheTabBarTakeIsStable() {
    listOf(TabBarModel::class, HeaderButton::class, HeaderBar::class, FindBarModel::class, SplitModel::class, PaneHeaderModel::class, PaneAreaModel::class, ShownWorkerModel::class).forEach { assertEquals(0, stability(it), "${it.simpleName} is not stable") }
  }

  // Classes from lens:core and settings-core carry no stability of their own, so one compiled here that holds them shows what compose-stability.conf makes of them.
  data class FromOtherModules(
    val theme: Theme,
    val resolved: ResolvedTheme,
    val settings: Settings,
    val binding: KeyBinding,
    val chord: KeyChord,
    val row: KeyRow,
    val action: KeyAction,
    val popup: PopupLens,
    val sound: SoundRef,
    val sounds: SoundChoices,
    val type: InterfaceType,
    val agent: AgentDefinition,
    val button: LensButton,
  )

  @Test
  fun valuesFromTheSharedModulesAreStable() {
    assertEquals(0, stability(FromOtherModules::class))
  }
}
