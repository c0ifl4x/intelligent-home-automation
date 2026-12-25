package pl.miloszgilga.iha.relay.server.security

internal enum class TestPermission(
  override val shift: Int,
  override val resource: PermissionResource,
  override val access: PermissionAccess,
  override val admin: Boolean = false,
) : BitmaskPermission {
  ADMIN(0, PermissionResource.ADMIN, PermissionAccess.FULL, admin = true),
  RING_BELL(1, PermissionResource.DOORBELL, PermissionAccess.WRITE),
  OPEN_GATE(2, PermissionResource.DOORBELL, PermissionAccess.WRITE),
  ;

  override val bit: Long = 1L shl shift
}
