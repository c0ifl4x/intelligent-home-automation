package pl.miloszgilga.iha.relay.server.http

import io.javalin.http.Context
import io.javalin.http.Cookie
import io.javalin.http.SameSite

private const val ATTR_SESSION_COOKIE_SENT = "session.cookie.sent"
private const val ATTR_SESSION_COOKIE_VALUE = "session.cookie.value"

private fun Context.buildSessionCookie(value: String, maxAgeSec: Int = 0): Cookie =
  Cookie(
    name = SID_COOKIE_NAME,
    value = value,
    path = "/",
    maxAge = maxAgeSec,
    sameSite = SameSite.LAX,
  ).apply {
    isHttpOnly = true
    secure = isHttpsRequest()
  }

private fun Context.shouldSkipDuplicateSessionCookie(token: String): Boolean =
  attribute<Boolean>(ATTR_SESSION_COOKIE_SENT) == true && attribute<String>(ATTR_SESSION_COOKIE_VALUE) == token

private fun Context.markSessionCookieSent(token: String) {
  attribute(ATTR_SESSION_COOKIE_SENT, true)
  attribute(ATTR_SESSION_COOKIE_VALUE, token)
}

internal fun Context.setSessionCookie(sessionToken: String, maxAgeSec: Int) {
  if (shouldSkipDuplicateSessionCookie(sessionToken)) {
    return
  }
  cookie(buildSessionCookie(value = sessionToken, maxAgeSec = maxAgeSec))
  markSessionCookieSent(sessionToken)
}

internal fun Context.clearSessionCookie() {
  cookie(buildSessionCookie(value = "", maxAgeSec = 0))
  attribute(ATTR_SESSION_COOKIE_SENT, true)
  attribute(ATTR_SESSION_COOKIE_VALUE, "")
}
