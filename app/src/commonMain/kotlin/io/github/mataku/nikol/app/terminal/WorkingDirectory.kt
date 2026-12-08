package io.github.mataku.nikol.app.terminal

fun workingDirectory(reported: String): String {
  if (!reported.startsWith("file://")) return reported
  val path = reported.removePrefix("file://").let { rest -> rest.indexOf('/').let { if (it < 0) "" else rest.substring(it) } }
  return percentDecoded(path)
}

fun directoryHost(reported: String): String {
  if (!reported.startsWith("file://")) return ""
  return reported.removePrefix("file://").substringBefore('/')
}

fun isThisMachine(host: String, hostName: String): Boolean {
  if (host.isEmpty() || host.equals("localhost", ignoreCase = true)) return true
  return host.equals(hostName, ignoreCase = true) || host.equals(hostName.substringBefore('.'), ignoreCase = true)
}

fun directoryName(path: String): String {
  val trimmed = path.trimEnd('/')
  if (trimmed.isEmpty()) return if (path.startsWith("/")) "/" else ""
  return trimmed.substringAfterLast('/')
}

private fun percentDecoded(text: String): String {
  if ('%' !in text) return text
  val bytes = ArrayList<Byte>(text.length)
  var i = 0
  while (i < text.length) {
    val digits = if (text[i] == '%' && i + 2 < text.length) text.substring(i + 1, i + 3) else ""
    val hex = if (digits.length == 2 && digits.all { it in HEX_DIGITS }) digits.toInt(16) else null
    if (hex != null) {
      bytes += hex.toByte()
      i += 3
    } else {
      text[i].toString().encodeToByteArray().forEach { bytes += it }
      i++
    }
  }
  return bytes.toByteArray().decodeToString()
}

private const val HEX_DIGITS = "0123456789abcdefABCDEF"
