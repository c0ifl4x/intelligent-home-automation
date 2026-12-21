package pl.miloszgilga.iha.relay.server.http.route

import io.javalin.apibuilder.ApiBuilder.path
import io.javalin.apibuilder.ApiBuilder.post
import io.javalin.apibuilder.EndpointGroup
import io.javalin.http.Context
import io.javalin.http.HttpStatus
import io.javalin.http.bodyAsClass
import pl.miloszgilga.iha.relay.server.db.core.repository.SessionRepository
import pl.miloszgilga.iha.relay.server.db.core.repository.UserRepository
import pl.miloszgilga.iha.relay.server.http.ATTR_SESSION_ID
import pl.miloszgilga.iha.relay.server.http.HttpSessionAuth
import pl.miloszgilga.iha.relay.server.http.RouteRegistrar
import pl.miloszgilga.iha.relay.server.http.SID_HEADER_NAME
import pl.miloszgilga.iha.relay.server.http.clearSessionCookie
import pl.miloszgilga.iha.relay.server.http.exception.ApiErrorCode
import pl.miloszgilga.iha.relay.server.http.exception.InternalServerErrorApiException
import pl.miloszgilga.iha.relay.server.http.exception.NotFoundApiException
import pl.miloszgilga.iha.relay.server.http.exception.UnauthorizedApiException
import pl.miloszgilga.iha.relay.server.http.orThrow
import pl.miloszgilga.iha.relay.server.http.protectedDelete
import pl.miloszgilga.iha.relay.server.http.setSessionCookie
import pl.miloszgilga.iha.relay.server.security.PasswordManager
import java.time.Instant
import java.util.UUID

internal data class LoginRequest(
  val username: String?,
  val password: String?,
)

internal data class LoginResponse(
  val headerName: String,
  val sessionId: String,
)

internal class AuthRoutes(
  private val passwordManager: PasswordManager,
  private val userRepository: UserRepository,
  private val sessionRepository: SessionRepository,
  private val sessionAuth: HttpSessionAuth,
) : RouteRegistrar {

  override fun register(): EndpointGroup = EndpointGroup {
    path("/api/v1/auth") {
      post("/login", ::login)
      protectedDelete("/logout", sessionAuth, handler = ::logout)
    }
  }

  private fun login(ctx: Context) {
    val request = ctx.bodyAsClass<LoginRequest>()
    val (username, password) = when {
      request.username.isNullOrBlank() || request.password.isNullOrBlank() ->
        throw UnauthorizedApiException(ApiErrorCode.INVALID_CREDENTIALS)

      else -> request.username to request.password
    }
    passwordManager.verify(username, password)
      .takeIf { it }
      .orThrow { UnauthorizedApiException(ApiErrorCode.INVALID_CREDENTIALS) }

    val userId = userRepository
      .getUserId(username)
      .orThrow { UnauthorizedApiException(ApiErrorCode.INVALID_CREDENTIALS) }

    val sessionToken = UUID.randomUUID().toString()
    val expiresAt = Instant.now().plusSeconds(sessionAuth.sessionTtl)

    sessionRepository.createSession(sessionToken, userId, expiresAt)
      .takeIf { it }
      .orThrow { InternalServerErrorApiException(ApiErrorCode.SESSION_CREATE_FAILED) }

    ctx.setSessionCookie(sessionToken, sessionAuth.sessionTtlSec)
    ctx.status(HttpStatus.OK)
    ctx.json(LoginResponse(headerName = SID_HEADER_NAME, sessionId = sessionToken))
  }

  private fun logout(ctx: Context) {
    val sessionId = ctx
      .attribute<String>(ATTR_SESSION_ID)
      .orThrow { NotFoundApiException(ApiErrorCode.SESSION_NOT_FOUND) }

    sessionRepository.destroySession(sessionId)
      .takeIf { it }
      .orThrow { InternalServerErrorApiException(ApiErrorCode.SESSION_DESTROY_FAILED) }

    ctx.clearSessionCookie()
    ctx.status(HttpStatus.NO_CONTENT)
  }
}
