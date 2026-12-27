package io.github.mataku.nikol.lens.protocol

import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.elementDescriptors
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Holds what the app and the lens server say to each other to the version they compare: `make install` replaces the bundle under a running app,
 * which then starts the new server, and two sides of one version that read a message differently would only fail in odd ways.
 */
class ProtocolShapeTest {
  @Test
  fun aFrameOrAMessageThatChangedShapeRaisesTheVersion() {
    val messages = listOf(OpenLens.serializer().descriptor, Failure.serializer().descriptor, HostCall.serializer().descriptor, Answer.serializer().descriptor)
    val shape = buildList {
      FrameKind.entries.mapTo(this) { "${it.name} ${it.code} from the ${if (it.fromApp) "app" else "server"}" }
      messages.mapTo(this, ::shapeOf)
      add("frame ${hex(encodeFrame(FrameKind.OK, 258, "a".encodeToByteArray()))}")
      add("dispatch ${hex(dispatchBody(258, "a"))}")
      add("module $MODULE_CALL")
      add("answered ${ANSWERED_HOST_FUNCTIONS.sorted().joinToString()}")
    }.joinToString("\n")
    assertEquals(
      SHAPES[LENS_SERVER_PROTOCOL_VERSION],
      shape,
      "What the app and the lens server say changed shape: raise LENS_SERVER_PROTOCOL_VERSION and add the new shape to SHAPES under it, leaving the ones there as they are.",
    )
  }

  // An app reads the hello of a server of any version, so the version stays where it is and a field that is added may be missing.
  @Test
  fun helloKeepsItsShapeInEveryVersion() {
    val hello = Hello.serializer().descriptor
    val required = (0 until hello.elementsCount).filterNot(hello::isElementOptional).map(hello::getElementName)
    assertEquals(listOf("version"), required, "Give a new field of Hello a default, so that the hello of an older server is still read.")
    assertEquals("""{"version":7}""", encodeMessage(Hello(7)).decodeToString())
    assertEquals("""{"version":7,"sandboxFailure":"x"}""", encodeMessage(Hello(7, "x")).decodeToString())
  }

  private fun shapeOf(message: SerialDescriptor): String {
    val fields = message.elementDescriptors.mapIndexed { i, field ->
      "${message.getElementName(i)}: ${typeOf(field)}${if (message.isElementOptional(i)) " (optional)" else ""}"
    }
    return "${message.serialName.substringAfterLast('.')}(${fields.joinToString()})"
  }

  private fun typeOf(field: SerialDescriptor): String {
    val inside = if (field.serialName.startsWith("kotlin.collections")) field.elementDescriptors.joinToString(prefix = "<", postfix = ">", transform = ::typeOf) else ""
    return field.serialName.substringAfterLast('.') + inside
  }

  private fun hex(bytes: ByteArray) = bytes.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

  private companion object {
    val SHAPES = mapOf(
      2 to """
        HELLO 1 from the server
        OPEN 2 from the app
        LOAD 3 from the app
        DISPATCH 4 from the app
        ANSWER 5 from the app
        CLOSE 6 from the app
        MEMORY 7 from the app
        OK 10 from the server
        FAIL 11 from the server
        CALL 12 from the server
        POST 13 from the server
        MEMORY_USED 14 from the server
        OpenLens(loadMillis: Long, memoryBytes: Long, replyChars: Int, outputChars: Int, home: String? (optional), place: String? (optional))
        Failure(message: String, stopped: Boolean)
        HostCall(name: String, args: ArrayList<String?>)
        Answer(value: JsonElement)
        frame 000000010a0000010261
        dispatch 000000000000010261
        module module
        answered listFolder, readData, readTextFile, writeData
      """.trimIndent(),
    )
  }
}
