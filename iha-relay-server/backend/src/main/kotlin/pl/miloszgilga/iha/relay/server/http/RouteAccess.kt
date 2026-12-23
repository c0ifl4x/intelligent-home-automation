package pl.miloszgilga.iha.relay.server.http

import pl.miloszgilga.iha.relay.server.db.core.repository.UserDetails
import pl.miloszgilga.iha.relay.server.security.Permission
import pl.miloszgilga.iha.relay.server.security.PermissionManager

internal data class UserAccessContract(
  val permissions: List<String>,
  val allowedPatterns: List<String>,
)

internal enum class ProtectedRoutePattern(
  val pattern: String,
  val permissions: Set<Permission>,
) {
  DASHBOARD("/", emptySet()),
  EVENT_LOGS("/event-logs/**", setOf(Permission.ENV_STATUS_VIEWER)),
  USERS("/users/**", setOf(Permission.MANAGE_USERS)),
  SETTINGS("/settings/**", emptySet()),
}

internal fun resolveAccessContract(
  user: UserDetails?,
  permissionManager: PermissionManager<Permission>,
): UserAccessContract = when (user) {
  null -> UserAccessContract(
    permissions = emptyList(),
    allowedPatterns = emptyList(),
  )

  else -> {
    val mask = user.permissionsMask
    val activePermissions = permissionManager.permissions
      .filter { permission -> permissionManager.hasPermission(mask, permission.name, false) }
      .map { it.name }

    val allowedPatterns = when {
      permissionManager.isUserAdmin(mask) -> listOf("/**")
      else -> ProtectedRoutePattern.entries
        .filter { route ->
          route.permissions.isEmpty() ||
            permissionManager.hasAnyPermission(mask, *route.permissions.toTypedArray())
        }
        .map { it.pattern }
        .distinct()
    }

    UserAccessContract(
      permissions = activePermissions,
      allowedPatterns = allowedPatterns,
    )
  }
}
