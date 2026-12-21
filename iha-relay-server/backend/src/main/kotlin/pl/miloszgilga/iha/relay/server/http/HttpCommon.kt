package pl.miloszgilga.iha.relay.server.http

import io.javalin.http.Context
import pl.miloszgilga.iha.relay.server.db.core.repository.UserDetails
import pl.miloszgilga.iha.relay.server.http.exception.ApiErrorCode
import pl.miloszgilga.iha.relay.server.http.exception.UnauthorizedApiException

internal const val SID_COOKIE_NAME = "JSESSIONID"
internal const val SID_HEADER_NAME = "x-jsessionid"

internal const val ATTR_SESSION_ID = "http.session.id"
internal const val ATTR_AUTH_USER = "http.authenticated.user"
internal const val ATTR_USER_PERMISSIONS = "http.authenticated.permissions"

internal fun Context.isHttpsRequest(): Boolean = when {
  scheme().lowercase() == "https" -> true
  matchesHeader("X-Forwarded-Proto", "https") -> true
  matchesHeader("X-Forwarded-Ssl", "on") -> true
  else -> false
}

internal inline fun <T : Any, E : Throwable> T?.orThrow(exception: () -> E): T = this ?: throw exception()

internal fun Context.requireAuthenticatedUser(): UserDetails =
  attribute<UserDetails>(ATTR_AUTH_USER).orThrow { UnauthorizedApiException(ApiErrorCode.SESSION_INVALID) }

internal fun String.flattenPayload(): String = replace(Regex("\\s+"), " ").trim()

private fun Context.matchesHeader(name: String, expected: String): Boolean =
  when (val value = header(name)?.substringBefore(",")?.trim()?.lowercase()) {
    is String -> value == expected
    else -> false
  }
