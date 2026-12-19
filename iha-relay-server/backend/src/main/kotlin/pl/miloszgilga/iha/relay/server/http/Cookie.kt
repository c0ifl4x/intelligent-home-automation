package pl.miloszgilga.iha.relay.server.http

import io.javalin.http.Context
import io.javalin.http.Cookie
import io.javalin.http.SameSite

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

internal fun Context.setSessionCookie(sessionToken: String, maxAgeSec: Int) {
  cookie(buildSessionCookie(value = sessionToken, maxAgeSec = maxAgeSec))
}

internal fun Context.clearSessionCookie() {
  cookie(buildSessionCookie(value = "", maxAgeSec = 0))
}
