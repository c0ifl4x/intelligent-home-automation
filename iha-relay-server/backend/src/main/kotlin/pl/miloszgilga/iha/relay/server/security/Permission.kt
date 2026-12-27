package pl.miloszgilga.iha.relay.server.security

internal sealed interface PermissionExpression {
  data class Single(val permission: BitmaskPermission) : PermissionExpression
  data class AllOf(val permissions: Set<BitmaskPermission>) : PermissionExpression
  data class AnyOf(val permissions: Set<BitmaskPermission>) : PermissionExpression
  data class And(val expressions: List<PermissionExpression>) : PermissionExpression
  data class Or(val expressions: List<PermissionExpression>) : PermissionExpression
}

internal fun permissionExpr(permission: BitmaskPermission): PermissionExpression =
  PermissionExpression.Single(permission)

internal fun allPermissionsExpr(vararg permissions: BitmaskPermission): PermissionExpression =
  PermissionExpression.AllOf(permissions.toSet())

internal fun anyPermissionsExpr(vararg permissions: BitmaskPermission): PermissionExpression =
  PermissionExpression.AnyOf(permissions.toSet())

internal infix fun PermissionExpression.and(other: PermissionExpression): PermissionExpression =
  PermissionExpression.And(listOf(this, other))

internal infix fun PermissionExpression.or(other: PermissionExpression): PermissionExpression =
  PermissionExpression.Or(listOf(this, other))

internal enum class PermissionResource {
  ADMIN,
  RELAY_PANEL,
  ENV_STATUS,
  DOORBELL,
  USERS,
  SYSTEM_SETTINGS,
  ;
}

internal enum class PermissionAccess {
  READ,
  WRITE,
  FULL,
  ;
}

internal interface BitmaskPermission {
  val shift: Int

  val bit: Long

  val resource: PermissionResource

  val access: PermissionAccess

  val admin: Boolean
    get() = false
}

internal enum class Permission(
  override val shift: Int,
  override val resource: PermissionResource,
  override val access: PermissionAccess,
  override val admin: Boolean = false
) : BitmaskPermission {
  ADMIN(0, PermissionResource.ADMIN, PermissionAccess.FULL, admin = true),
  RELAY_PANEL_ACCESS(1, PermissionResource.RELAY_PANEL, PermissionAccess.READ),
  ENV_STATUS_READ(2, PermissionResource.ENV_STATUS, PermissionAccess.READ),
  DOORBELL_WRITE(3, PermissionResource.DOORBELL, PermissionAccess.WRITE),
  MANAGE_USERS_READ(4, PermissionResource.USERS, PermissionAccess.READ),
  MANAGE_USERS_WRITE(5, PermissionResource.USERS, PermissionAccess.WRITE),
  SYSTEM_SETTINGS_READ(6, PermissionResource.SYSTEM_SETTINGS, PermissionAccess.READ),
  SYSTEM_SETTINGS_WRITE(7, PermissionResource.SYSTEM_SETTINGS, PermissionAccess.WRITE),
  ;

  override val bit: Long = 1L shl shift
}
