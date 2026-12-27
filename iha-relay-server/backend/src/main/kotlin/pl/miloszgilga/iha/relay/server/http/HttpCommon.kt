package pl.miloszgilga.iha.relay.server.http

import io.javalin.http.Context
import io.javalin.http.Header
import pl.miloszgilga.iha.relay.server.http.exception.ApiErrorCode
import pl.miloszgilga.iha.relay.server.http.exception.BadRequestApiException

internal const val SID_COOKIE_NAME = "JSESSIONID"
internal const val SID_HEADER_NAME = "x-jsessionid"
internal const val CLIENT_KIND_HEADER_NAME = "x-client"

internal enum class AuthClientKind {
  RELAY_PANEL,
  CLIENT_APP,
  ;
}

internal fun Context.isHttpsRequest(): Boolean = when {
  scheme().lowercase() == "https" -> true
  matchesHeader("X-Forwarded-Proto", "https") -> true
  matchesHeader("X-Forwarded-Ssl", "on") -> true
  else -> false
}

internal fun String.flattenPayload(): String = replace(Regex("\\s+"), " ").trim()

internal fun Context.clientKindOrNull(): AuthClientKind? {
  val raw = header(CLIENT_KIND_HEADER_NAME)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
  return runCatching { AuthClientKind.valueOf(raw.uppercase()) }.getOrElse {
    throw BadRequestApiException(
      code = ApiErrorCode.INVALID_BODY,
      details = mapOf("header" to CLIENT_KIND_HEADER_NAME),
    )
  }
}

internal fun Context.applyNoStoreHeaders() {
  header(Header.CACHE_CONTROL, "no-store")
  header("Pragma", "no-cache")
}

private fun Context.matchesHeader(name: String, expected: String): Boolean =
  when (val value = header(name)?.substringBefore(",")?.trim()?.lowercase()) {
    is String -> value == expected
    else -> false
  }
