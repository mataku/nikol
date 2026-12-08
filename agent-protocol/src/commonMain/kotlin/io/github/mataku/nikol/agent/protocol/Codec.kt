package io.github.mataku.nikol.agent.protocol

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.serializer

object Codec {
  val json: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
  }

  fun <T> request(method: String, serializer: KSerializer<T>, params: T): String =
    json.encodeToString(serializer<Request>(), Request(PROTOCOL_VERSION, method, json.encodeToJsonElement(serializer, params) as JsonObject))

  fun request(method: String): String = json.encodeToString(serializer<Request>(), Request(PROTOCOL_VERSION, method))

  fun decodeRequest(line: String): Request = json.decodeFromString(serializer<Request>(), line)

  fun <T> params(request: Request, serializer: KSerializer<T>): T = json.decodeFromJsonElement(serializer, request.params)

  fun <T> success(serializer: KSerializer<T>, result: T): String =
    json.encodeToString(serializer<Response>(), Response(ok = true, result = json.encodeToJsonElement(serializer, result)))

  fun success(): String = json.encodeToString(serializer<Response>(), Response(ok = true, result = JsonObject(emptyMap())))

  fun failure(code: String, message: String): String = json.encodeToString(serializer<Response>(), Response(ok = false, error = ErrorBody(code, message)))

  fun decodeResponse(line: String): Response = json.decodeFromString(serializer<Response>(), line)

  fun <T> result(response: Response, serializer: KSerializer<T>): T = json.decodeFromJsonElement(serializer, requireNotNull(response.result) { "response has no result" })
}
