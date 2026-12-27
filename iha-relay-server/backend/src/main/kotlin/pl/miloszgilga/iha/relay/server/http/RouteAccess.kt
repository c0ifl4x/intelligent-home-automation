package pl.miloszgilga.iha.relay.server.http

import pl.miloszgilga.iha.relay.server.db.core.repository.UserDetails
import pl.miloszgilga.iha.relay.server.security.BitmaskPermission
import pl.miloszgilga.iha.relay.server.security.Permission
import pl.miloszgilga.iha.relay.server.security.PermissionManager
import pl.miloszgilga.iha.relay.server.security.ResourceAccessDto
import pl.miloszgilga.iha.relay.server.security.resolveAccessMap
import kotlin.enums.enumEntries

internal data class UserAccessContract(
  val isAdmin: Boolean,
  val permissions: List<String>,
  val access: Map<String, ResourceAccessDto>,
  val allowedPatterns: List<String>,
)

internal interface RouteAccessRule<T> where T : Enum<T>, T : BitmaskPermission {
  val pattern: String
  val permissions: Set<T>
}

internal enum class ProtectedRoutePattern(
  override val pattern: String,
  override val permissions: Set<Permission>,
) : RouteAccessRule<Permission> {
  DASHBOARD("/", emptySet()),
  EVENT_LOGS("/event-logs/**", setOf(Permission.ENV_STATUS_READ)),
  USERS("/users/**", setOf(Permission.MANAGE_USERS_READ, Permission.MANAGE_USERS_WRITE)),
  SETTINGS("/settings/**", emptySet()),
  ACCOUNT("/account/**", emptySet()),
}

internal fun <T> resolveAccessContract(
  user: UserDetails?,
  permissionManager: PermissionManager<T>,
  routeRules: Iterable<RouteAccessRule<T>>,
): UserAccessContract where T : Enum<T>, T : BitmaskPermission = when (user) {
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
      else -> routeRules
        .filter { route -> route.isAllowedFor(mask, permissionManager) }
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

internal inline fun <reified R, P> resolveAccessContractOf(
  user: UserDetails?,
  permissionManager: PermissionManager<P>,
): UserAccessContract where R : Enum<R>, R : RouteAccessRule<P>, P : Enum<P>, P : BitmaskPermission =
  resolveAccessContract(
    user = user,
    permissionManager = permissionManager,
    routeRules = enumEntries<R>(),
  )

private fun <T> RouteAccessRule<T>.isAllowedFor(
  mask: Long,
  permissionManager: PermissionManager<T>,
): Boolean where T : Enum<T>, T : BitmaskPermission {
  if (permissions.isEmpty()) return true
  val required = Array<BitmaskPermission>(permissions.size) { index ->
    permissions.elementAt(index)
  }
  return permissionManager.hasAnyPermission(mask, *required)
}
