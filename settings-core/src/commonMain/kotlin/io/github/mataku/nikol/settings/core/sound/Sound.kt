package io.github.mataku.nikol.settings.core.sound

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

@Serializable(with = SoundRefSerializer::class)
sealed interface SoundRef {
  val name: String

  data class Builtin(override val name: String) : SoundRef

  data class System(override val name: String) : SoundRef

  data class User(override val name: String) : SoundRef
}

interface Sounds {
  fun choices(): SoundChoices

  fun play(sound: SoundRef)

  companion object {
    val NONE: Sounds = object : Sounds {
      override fun choices() = SoundChoices(emptyList(), emptyList())

      override fun play(sound: SoundRef) {}
    }
  }
}

val BUILTIN_SOUNDS = listOf("done", "error", "blocked")

val SoundRef.label: String
  get() = when (this) {
    is SoundRef.Builtin -> when (name) {
      "done" -> "Nikol Done"
      "error" -> "Nikol Error"
      "blocked" -> "Nikol Waiting"
      else -> "Nikol $name"
    }
    is SoundRef.System, is SoundRef.User -> name
  }

data class SoundChoices(val system: List<String>, val user: List<String>, val extensions: List<String> = emptyList()) {
  fun has(sound: SoundRef): Boolean = when (sound) {
    is SoundRef.Builtin -> sound.name in BUILTIN_SOUNDS
    is SoundRef.System -> sound.name in system
    is SoundRef.User -> sound.name in user
  }
}

fun soundChoices(systemFiles: List<String>, userFiles: List<String>, extensions: Set<String>): SoundChoices {
  fun playable(file: String) = isPlainFileName(file) && file.substringAfterLast('.', "").lowercase() in extensions
  val order = compareBy<String>({ it.lowercase() }, { it })
  return SoundChoices(
    system = systemFiles.filter(::playable).map { it.substringBeforeLast('.') }.distinct().sortedWith(order),
    user = userFiles.filter(::playable).distinct().sortedWith(order),
    extensions = extensions.toList(),
  )
}

// A user sound is read from settings.json, which may be hand-edited, so its name must not reach outside the sound folder.
fun isPlainFileName(name: String): Boolean = name.isNotEmpty() && '/' !in name && name != "." && name != ".." && !name.startsWith(".")

@OptIn(ExperimentalSerializationApi::class)
internal object SoundRefSerializer : KSerializer<SoundRef> {
  override val descriptor: SerialDescriptor = SerialDescriptor("io.github.mataku.nikol.settings.core.sound.SoundRef", JsonObject.serializer().descriptor)

  override fun serialize(encoder: Encoder, value: SoundRef) {
    val key = when (value) {
      is SoundRef.Builtin -> "builtin"
      is SoundRef.System -> "system"
      is SoundRef.User -> "user"
    }
    (encoder as JsonEncoder).encodeJsonElement(JsonObject(mapOf(key to JsonPrimitive(value.name))))
  }

  override fun deserialize(decoder: Decoder): SoundRef {
    val element = (decoder as JsonDecoder).decodeJsonElement() as? JsonObject ?: throw SerializationException("a sound must be an object")
    if (element.size != 1) throw SerializationException("a sound must have one key")
    val (key, value) = element.entries.single()
    val name = (value as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull ?: throw SerializationException("a sound name must be a string")
    return when (key) {
      "builtin" -> SoundRef.Builtin(name)
      "system" -> SoundRef.System(name)
      "user" -> SoundRef.User(name)
      else -> throw SerializationException("unknown sound kind $key")
    }
  }
}
