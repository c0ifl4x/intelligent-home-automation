package pl.miloszgilga.iha.relay.server.security

internal enum class TestPermission(override val shift: Int, override val admin: Boolean = false) : BitmaskPermission {
  ADMIN(0, true), // 1
  RING_BELL(1), // 2
  OPEN_GATE(2), // 4
  ;

  override val bit: Long = 1L shl shift
}
