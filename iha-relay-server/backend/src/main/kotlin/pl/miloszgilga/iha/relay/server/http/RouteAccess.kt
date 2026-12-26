package pl.miloszgilga.iha.relay.server.http

import pl.miloszgilga.iha.relay.server.db.core.repository.UserDetails
import pl.miloszgilga.iha.relay.server.security.Permission
import pl.miloszgilga.iha.relay.server.security.PermissionManager
import pl.miloszgilga.iha.relay.server.security.ResourceAccessDto
import pl.miloszgilga.iha.relay.server.security.resolveAccessMap

internal data class UserAccessContract(
  val isAdmin: Boolean,
  val permissions: List<String>,
  val access: Map<String, ResourceAccessDto>,
  val allowedPatterns: List<String>,
)

internal enum class ProtectedRoutePattern(
  val pattern: String,
  val permissions: Set<Permission>,
) {
  DASHBOARD("/", emptySet()),
  EVENT_LOGS("/event-logs/**", setOf(Permission.ENV_STATUS_READ)),
  USERS("/users/**", setOf(Permission.MANAGE_USERS_READ, Permission.MANAGE_USERS_WRITE)),
  SETTINGS("/settings/**", emptySet()),
  ACCOUNT("/account/**", emptySet()),
}

internal fun resolveAccessContract(
  user: UserDetails?,
  permissionManager: PermissionManager<Permission>,
): UserAccessContract = when (user) {
  null -> UserAccessContract(
    isAdmin = false,
    permissions = emptyList(),
    access = emptyMap(),
    allowedPatterns = emptyList(),
  )

  else -> {
    val mask = user.permissionsMask
    val isAdmin = permissionManager.isUserAdmin(mask)

    val activePermissions = permissionManager.permissions
      .filter { permission -> permissionManager.hasPermission(mask, permission, overrideForAdmin = false) }
      .map { it.name }

    val accessMap = permissionManager
      .resolveAccessMap(mask, writeImpliesRead = true)
      .mapKeys { (resource, _) -> resource.name.lowercase() }

    val allowedPatterns = when {
      isAdmin -> listOf("/**")
      else -> ProtectedRoutePattern.entries
        .filter { route ->
          route.permissions.isEmpty() ||
            permissionManager.hasAnyPermission(mask, *route.permissions.toTypedArray())
        }
        .map { it.pattern }
        .distinct()
    }
    UserAccessContract(
      isAdmin = isAdmin,
      permissions = activePermissions,
      access = accessMap,
      allowedPatterns = allowedPatterns,
    )
  }
}
