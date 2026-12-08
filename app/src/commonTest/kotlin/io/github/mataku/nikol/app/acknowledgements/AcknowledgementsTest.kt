package io.github.mataku.nikol.app.acknowledgements

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AcknowledgementsTest {
  private fun artifact(artifactId: String, version: String, name: String? = null, id: String = "Apache-2.0", license: String = "Apache License 2.0") =
    """{"groupId":"org.example","artifactId":"$artifactId","version":"$version",${name?.let { "\"name\":\"$it\"," } ?: ""}
       "spdxLicenses":[{"identifier":"$id","name":"$license","url":"https://example.com"}],"scm":{"url":"https://example.com/$artifactId"}}"""

  @Test
  fun anArtifactShowsItsNameVersionLicenseAndText() {
    val list = Acknowledgements.fromArtifacts("[${artifact("runtime", "1.0", "Compose Runtime")}]")
    assertEquals(
      listOf(Acknowledgement("Compose Runtime", "1.0", "https://example.com/runtime", listOf("Apache License 2.0"), listOf("texts/Apache-2.0.txt"))),
      list,
    )
  }

  @Test
  fun artifactsWithTheSameNameAreOneRow() {
    val list = Acknowledgements.fromArtifacts(
      "[${artifact("runtime", "1.0", "Compose Runtime")},${artifact("runtime-desktop", "1.0", "Compose Runtime")},${artifact("lifecycle", "2.11.0", "Lifecycle")},${artifact("lifecycle-desktop", "2.9.6", "Lifecycle")}]",
    )
    assertEquals(listOf("Compose Runtime" to "1.0", "Lifecycle" to "2.9.6, 2.11.0"), list.map { it.name to it.version })
  }

  @Test
  fun anArtifactWithoutANameIsNamedByItsId() {
    assertEquals("jbr-api", Acknowledgements.fromArtifacts("[${artifact("jbr-api", "1.9.0")}]").single().name)
  }

  @Test
  fun nativeEntriesKeepTheirOwnTexts() {
    val text = """[{"name":"Skia","url":"https://skia.org","licenses":["BSD"],"texts":["native/skia.txt"]}]"""
    assertEquals(listOf(Acknowledgement("Skia", null, "https://skia.org", listOf("BSD"), listOf("native/skia.txt"))), Acknowledgements.fromNative(text))
  }

  @Test
  fun theListIsSortedByNameIgnoringCase() {
    val merged = Acknowledgements.merged(
      Acknowledgements.fromArtifacts("[${artifact("a", "1", "kotlinx-coroutines-core")},${artifact("b", "1", "Compose UI")}]"),
      Acknowledgements.fromNative("""[{"name":"libghostty-vt","licenses":["MIT License"],"texts":["native/libghostty-vt.txt"]}]"""),
    )
    assertEquals(listOf("Compose UI", "kotlinx-coroutines-core", "libghostty-vt"), merged.map { it.name })
  }

  @Test
  fun textsThatLeaveTheFolderAreDropped() {
    val text = """[{"name":"x","licenses":["MIT License"],"texts":["../../etc/passwd","/etc/hosts","native/x.txt"]}]"""
    assertEquals(listOf("native/x.txt"), Acknowledgements.fromNative(text).single().texts)
  }

  @Test
  fun unreadableJsonGivesNothing() {
    assertTrue(Acknowledgements.fromArtifacts("{").isEmpty())
    assertTrue(Acknowledgements.fromNative("not json").isEmpty())
  }
}
