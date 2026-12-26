package pl.miloszgilga.iha.relay.server.http

import io.javalin.http.Context
import io.javalin.http.Header

internal const val SID_COOKIE_NAME = "JSESSIONID"
internal const val SID_HEADER_NAME = "x-jsessionid"

internal fun Context.isHttpsRequest(): Boolean = when {
  scheme().lowercase() == "https" -> true
  matchesHeader("X-Forwarded-Proto", "https") -> true
  matchesHeader("X-Forwarded-Ssl", "on") -> true
  else -> false
}

internal fun String.flattenPayload(): String = replace(Regex("\\s+"), " ").trim()

internal fun Context.applyNoStoreHeaders() {
  header(Header.CACHE_CONTROL, "no-store")
  header("Pragma", "no-cache")
}

private fun Context.matchesHeader(name: String, expected: String): Boolean =
  when (val value = header(name)?.substringBefore(",")?.trim()?.lowercase()) {
    is String -> value == expected
    else -> false
  }

