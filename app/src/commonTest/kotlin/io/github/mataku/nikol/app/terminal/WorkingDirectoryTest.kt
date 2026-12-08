package io.github.mataku.nikol.app.terminal

import kotlin.test.Test
import kotlin.test.assertEquals

class WorkingDirectoryTest {
  @Test
  fun aFileUriLosesItsSchemeAndHost() {
    assertEquals("/Users/me/src/nikol", workingDirectory("file://mamac.local/Users/me/src/nikol"))
    assertEquals("/tmp", workingDirectory("file:///tmp"))
  }

  @Test
  fun percentEscapesAreDecodedAsUtf8() {
    assertEquals("/Users/me/my dir/日本", workingDirectory("file://h/Users/me/my%20dir/%E6%97%A5%E6%9C%AC"))
  }

  @Test
  fun aBrokenEscapeStaysAsItIs() {
    assertEquals("/a%zz/b%2", workingDirectory("file://h/a%zz/b%2"))
  }

  @Test
  fun aBarePathIsKept() {
    assertEquals("/Users/me", workingDirectory("/Users/me"))
  }

  @Test
  fun theHostIsWhatTheFileUriNames() {
    assertEquals("mamac.local", directoryHost("file://mamac.local/Users/me"))
    assertEquals("", directoryHost("file:///tmp"))
    assertEquals("", directoryHost("/Users/me"))
    assertEquals("h", directoryHost("file://h"))
  }

  @Test
  fun theNameIsTheLastPartOnly() {
    assertEquals("nikol", directoryName("/Users/me/src/nikol"))
    assertEquals("nikol", directoryName("/Users/me/src/nikol/"))
    assertEquals("/", directoryName("/"))
    assertEquals("", directoryName(""))
  }
}
