package io.github.mataku.nikol.settings

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertEquals

class SettingsCodecTest {
  @Test
  fun aMissingFileGivesTheDefaults() {
    assertEquals(LoadedSettings(Settings(), SettingsLoad.OK), SettingsCodec.load(null))
  }

  @Test
  fun readsEverySetting() {
    val text = """{"fontFamily": "Cica", "fontSize": 16, "copyOnSelect": true, "restoreWorkspaces": false}"""
    assertEquals(LoadedSettings(Settings("Cica", 16, true, restoreWorkspaces = false), SettingsLoad.OK), SettingsCodec.load(text))
  }

  @Test
  fun keysSurviveASaveAndLoad() {
    val keys = listOf(
      KeyBinding("cmd+shift+c", "mod.popup.toggle", JsonObject(mapOf("id" to JsonPrimitive("containers")))),
      KeyBinding(null, "tab.close"),
    )
    val text = SettingsCodec.encode(Settings(keys = keys))
    assertEquals(LoadedSettings(Settings(keys = keys), SettingsLoad.OK), SettingsCodec.load(text))
    assertFalse("\"args\": null" in text, text)
  }

  @Test
  fun workspacesAreRestoredUnlessTurnedOff() {
    assertEquals(true, SettingsCodec.load("""{"fontSize": 12}""").settings.restoreWorkspaces)
  }

  @Test
  fun missingKeysTakeTheirDefaults() {
    assertEquals(LoadedSettings(Settings(fontSize = 12), SettingsLoad.OK), SettingsCodec.load("""{"fontSize": 12}"""))
  }

  @Test
  fun unknownKeysAreIgnored() {
    assertEquals(LoadedSettings(Settings(fontSize = 12), SettingsLoad.OK), SettingsCodec.load("""{"fontSize": 12, "theme": "dark"}"""))
  }

  @Test
  fun aValueOfTheWrongTypeFallsBackAloneAndMarksTheLoadPartial() {
    val text = """{"fontFamily": "Cica", "fontSize": "big", "copyOnSelect": true}"""
    assertEquals(LoadedSettings(Settings("Cica", copyOnSelect = true), SettingsLoad.PARTIAL), SettingsCodec.load(text))
  }

  @Test
  fun textThatIsNotAJsonObjectIsUnreadable() {
    assertEquals(LoadedSettings(Settings(), SettingsLoad.UNREADABLE), SettingsCodec.load("fontSize = 12"))
    assertEquals(LoadedSettings(Settings(), SettingsLoad.UNREADABLE), SettingsCodec.load("[1, 2]"))
  }

  @Test
  fun valuesOutOfRangeAreBroughtIn() {
    assertEquals(8, SettingsCodec.load("""{"fontSize": 4}""").settings.fontSize)
    assertEquals(32, SettingsCodec.load("""{"fontSize": 40}""").settings.fontSize)
  }

  @Test
  fun aBlankFamilyMeansTheDefaultFont() {
    assertEquals(null, SettingsCodec.load("""{"fontFamily": "  "}""").settings.fontFamily)
  }

  @Test
  fun encodedSettingsReadBackTheSame() {
    val settings = Settings("HackGen Console NF", 18, true)
    assertEquals(LoadedSettings(settings, SettingsLoad.OK), SettingsCodec.load(SettingsCodec.encode(settings)))
  }

  @Test
  fun theDefaultFontIsSavedAsNull() {
    assertEquals(true, SettingsCodec.encode(Settings()).contains("\"fontFamily\": null"))
  }
}
