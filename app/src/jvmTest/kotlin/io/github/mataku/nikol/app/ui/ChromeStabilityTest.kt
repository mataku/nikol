package io.github.mataku.nikol.app.ui

import io.github.mataku.nikol.app.chrome.FindBarModel
import io.github.mataku.nikol.app.chrome.PaneAreaModel
import io.github.mataku.nikol.app.chrome.PaneHeaderModel
import io.github.mataku.nikol.app.chrome.ShownWorkerModel
import io.github.mataku.nikol.app.chrome.SplitModel
import io.github.mataku.nikol.app.chrome.TabBarModel
import io.github.mataku.nikol.settings.core.input.KeyAction
import io.github.mataku.nikol.settings.core.input.KeyChord
import io.github.mataku.nikol.settings.core.input.KeyRow
import io.github.mataku.nikol.settings.core.input.PopupLens
import io.github.mataku.nikol.lens.core.LensButton
import io.github.mataku.nikol.settings.core.delegation.AgentDefinition
import io.github.mataku.nikol.settings.core.InterfaceType
import io.github.mataku.nikol.settings.core.KeyBinding
import io.github.mataku.nikol.settings.core.Settings
import io.github.mataku.nikol.settings.core.sound.SoundChoices
import io.github.mataku.nikol.settings.core.sound.SoundRef
import io.github.mataku.nikol.settings.core.terminal.ResolvedTheme
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.terminal.runtime.GridSize
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import io.github.mataku.nikol.terminal.runtime.engine.Found
import io.github.mataku.nikol.terminal.runtime.engine.GridPoint
import io.github.mataku.nikol.terminal.runtime.engine.KeyInput
import io.github.mataku.nikol.terminal.runtime.engine.LinkTarget
import io.github.mataku.nikol.terminal.runtime.engine.Scrollbar
import io.github.mataku.nikol.terminal.runtime.process.Foreground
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

  // Classes from lens:core, settings-core and terminal:runtime carry no stability of their own, so one compiled here that holds them shows what compose-stability.conf makes of them.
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
    val size: GridSize,
    val status: ProgramStatus,
    val found: Found,
    val point: GridPoint,
    val key: KeyInput,
    val link: LinkTarget,
    val scrollbar: Scrollbar,
    val foreground: Foreground,
  )

  @Test
  fun valuesFromTheSharedModulesAreStable() {
    assertEquals(0, stability(FromOtherModules::class))
  }
}
