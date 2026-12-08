package io.github.mataku.nikol.settings.core.sound

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SoundChoicesTest {
  private val extensions = setOf("mp3", "aiff", "wav")

  @Test
  fun systemSoundsAreNamedWithoutTheirExtensionAndSorted() {
    val choices = soundChoices(listOf("Tink.aiff", "Basso.aiff", "glass.aiff"), emptyList(), extensions)
    assertEquals(listOf("Basso", "glass", "Tink"), choices.system)
  }

  @Test
  fun theSameSystemNameInTwoFoldersIsListedOnce() {
    assertEquals(listOf("Glass"), soundChoices(listOf("Glass.aiff", "Glass.aiff"), emptyList(), extensions).system)
  }

  @Test
  fun userSoundsKeepTheirExtension() {
    assertEquals(listOf("bell.WAV", "chime.mp3"), soundChoices(emptyList(), listOf("chime.mp3", "bell.WAV"), extensions).user)
  }

  @Test
  fun filesWithOtherExtensionsAreLeftOut() {
    val choices = soundChoices(listOf("Readme.txt", "Glass.aiff"), listOf("notes.md", ".DS_Store", "chime.ogg", "noext"), extensions)
    assertEquals(listOf("Glass"), choices.system)
    assertEquals(emptyList(), choices.user)
  }

  @Test
  fun aChoiceIsAvailableOnlyWhenItIsListed() {
    val choices = soundChoices(listOf("Glass.aiff"), listOf("chime.mp3"), extensions)
    assertTrue(choices.has(SoundRef.System("Glass")))
    assertTrue(choices.has(SoundRef.User("chime.mp3")))
    assertFalse(choices.has(SoundRef.System("Breeze")))
    assertFalse(choices.has(SoundRef.User("Glass")))
  }

  @Test
  fun theBuiltinSoundsAreAlwaysAvailable() {
    val none = SoundChoices(emptyList(), emptyList())
    BUILTIN_SOUNDS.forEach { assertTrue(none.has(SoundRef.Builtin(it)), it) }
    assertFalse(none.has(SoundRef.Builtin("chime")))
  }

  @Test
  fun eachSoundHasALabel() {
    assertEquals(listOf("Nikol Done", "Nikol Error", "Nikol Waiting"), BUILTIN_SOUNDS.map { SoundRef.Builtin(it).label })
    assertEquals("Glass", SoundRef.System("Glass").label)
    assertEquals("chime.mp3", SoundRef.User("chime.mp3").label)
  }

  @Test
  fun aUserSoundNameThatLeavesTheFolderIsRefused() {
    assertFalse(isPlainFileName("../secret.mp3"))
    assertFalse(isPlainFileName("sub/chime.mp3"))
    assertFalse(isPlainFileName(".."))
    assertFalse(isPlainFileName(""))
    assertTrue(isPlainFileName("chime.mp3"))
  }
}
