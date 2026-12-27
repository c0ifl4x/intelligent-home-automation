package pl.miloszgilga.iha.relay.server.http

import io.javalin.apibuilder.ApiBuilder.before
import io.javalin.apibuilder.ApiBuilder.delete
import io.javalin.apibuilder.ApiBuilder.get
import io.javalin.apibuilder.ApiBuilder.patch
import io.javalin.apibuilder.ApiBuilder.post
import io.javalin.apibuilder.ApiBuilder.put
import io.javalin.http.Context
import io.javalin.http.Handler
import io.javalin.http.HandlerType
import pl.miloszgilga.iha.relay.server.security.PermissionExpression

internal fun protectedGet(
  path: String = "",
  auth: HttpSessionAuth,
  expression: PermissionExpression? = null,
  handler: Handler,
) {
  protectedMethod(HandlerType.GET, path, auth, expression)
  get(path, handler)
}

internal fun protectedPost(
  path: String = "",
  auth: HttpSessionAuth,
  expression: PermissionExpression? = null,
  handler: Handler,
) {
  protectedMethod(HandlerType.POST, path, auth, expression)
  post(path, handler)
}

internal fun protectedPut(
  path: String = "",
  auth: HttpSessionAuth,
  expression: PermissionExpression? = null,
  handler: Handler,
) {
  protectedMethod(HandlerType.PUT, path, auth, expression)
  put(path, handler)
}

internal fun protectedPatch(
  path: String = "",
  auth: HttpSessionAuth,
  expression: PermissionExpression? = null,
  handler: Handler,
) {
  protectedMethod(HandlerType.PATCH, path, auth, expression)
  patch(path, handler)
}

internal fun protectedDelete(
  path: String = "",
  auth: HttpSessionAuth,
  expression: PermissionExpression? = null,
  handler: Handler,
) {
  protectedMethod(HandlerType.DELETE, path, auth, expression)
  delete(path, handler)
}

private fun protectedMethod(
  method: HandlerType,
  path: String,
  auth: HttpSessionAuth,
  expression: PermissionExpression?,
) {
  before(path) { ctx ->
    if (ctx.method() == method) {
      guard(ctx, auth, expression)
    }
  }
}

private fun guard(ctx: Context, auth: HttpSessionAuth, expression: PermissionExpression?) = when (expression) {
  null -> auth.requireAuthenticated(ctx)
  else -> auth.requireExpression(ctx, expression)
}
