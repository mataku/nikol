package io.github.mataku.nikol.protocol

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

object Codec {
  val json: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
  }

  fun <T> request(method: String, serializer: KSerializer<T>, params: T): String =
    json.encodeToString(Request.serializer(), Request(PROTOCOL_VERSION, method, json.encodeToJsonElement(serializer, params) as JsonObject))

  fun request(method: String): String = json.encodeToString(Request.serializer(), Request(PROTOCOL_VERSION, method))

  fun decodeRequest(line: String): Request = json.decodeFromString(Request.serializer(), line)

  fun <T> params(request: Request, serializer: KSerializer<T>): T = json.decodeFromJsonElement(serializer, request.params)

  fun <T> success(serializer: KSerializer<T>, result: T): String =
    json.encodeToString(Response.serializer(), Response(ok = true, result = json.encodeToJsonElement(serializer, result)))

  fun success(): String = json.encodeToString(Response.serializer(), Response(ok = true, result = JsonObject(emptyMap())))

  fun failure(code: String, message: String): String = json.encodeToString(Response.serializer(), Response(ok = false, error = ErrorBody(code, message)))

  fun decodeResponse(line: String): Response = json.decodeFromString(Response.serializer(), line)

  fun <T> result(response: Response, serializer: KSerializer<T>): T = json.decodeFromJsonElement(serializer, requireNotNull(response.result) { "response has no result" })
}
