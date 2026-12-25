package pl.miloszgilga.iha.relay.server.security

internal enum class PermissionResource {
  ADMIN,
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
  ENV_STATUS_READ(1, PermissionResource.ENV_STATUS, PermissionAccess.READ),
  DOORBELL_WRITE(2, PermissionResource.DOORBELL, PermissionAccess.WRITE),
  MANAGE_USERS_READ(3, PermissionResource.USERS, PermissionAccess.READ),
  MANAGE_USERS_WRITE(4, PermissionResource.USERS, PermissionAccess.WRITE),
  SYSTEM_SETTINGS_READ(5, PermissionResource.SYSTEM_SETTINGS, PermissionAccess.READ),
  SYSTEM_SETTINGS_WRITE(6, PermissionResource.SYSTEM_SETTINGS, PermissionAccess.WRITE),
  ;

  override val bit: Long = 1L shl shift
}
