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
import pl.miloszgilga.iha.relay.server.security.Permission

internal fun protectedGet(
  path: String,
  auth: HttpSessionAuth,
  permission: Permission? = null,
  handler: Handler,
) {
  protectedMethod(HandlerType.GET, path, auth, permission)
  get(path, handler)
}

internal fun protectedPost(
  path: String,
  auth: HttpSessionAuth,
  permission: Permission? = null,
  handler: Handler,
) {
  protectedMethod(HandlerType.POST, path, auth, permission)
  post(path, handler)
}

internal fun protectedPut(
  path: String,
  auth: HttpSessionAuth,
  permission: Permission? = null,
  handler: Handler,
) {
  protectedMethod(HandlerType.PUT, path, auth, permission)
  put(path, handler)
}

internal fun protectedPatch(
  path: String,
  auth: HttpSessionAuth,
  permission: Permission? = null,
  handler: Handler,
) {
  protectedMethod(HandlerType.PATCH, path, auth, permission)
  patch(path, handler)
}

internal fun protectedDelete(
  path: String,
  auth: HttpSessionAuth,
  permission: Permission? = null,
  handler: Handler,
) {
  protectedMethod(HandlerType.DELETE, path, auth, permission)
  delete(path, handler)
}

private fun protectedMethod(
  method: HandlerType,
  path: String,
  auth: HttpSessionAuth,
  permission: Permission?,
) {
  before(path) { ctx ->
    if (ctx.method() == method) {
      guard(ctx, auth, permission)
    }
  }
}

private fun guard(ctx: Context, auth: HttpSessionAuth, permission: Permission?) = when (permission) {
  null -> auth.requireAuthenticated(ctx)
  else -> auth.requirePermission(ctx, permission)
}
