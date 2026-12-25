package pl.miloszgilga.iha.relay.server.http

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import pl.miloszgilga.iha.relay.server.db.core.repository.UserDetails
import pl.miloszgilga.iha.relay.server.security.Permission
import pl.miloszgilga.iha.relay.server.security.PermissionManager

internal class RouteAccessTest {
  private val permissionManager = PermissionManager(Permission.entries)

  @Test
  fun `returns empty contract when user is null`() {
    // given
    val user: UserDetails? = null
    // when
    val result = resolveAccessContract(user = user, permissionManager = permissionManager)
    // then
    result.permissions.shouldBeEmpty()
    result.allowedPatterns.shouldBeEmpty()
  }

  @Test
  fun `returns wildcard pattern and all permissions for admin user`() {
    // given
    val adminMask = permissionManager.generateMask(listOf(Permission.ADMIN.name))
    val user = createUser(permissionsMask = adminMask)
    // when
    val result = resolveAccessContract(user = user, permissionManager = permissionManager)
    // then
    result.permissions shouldBe listOf(Permission.ADMIN.name)
    result.allowedPatterns shouldBe listOf("/**")
  }

  @Test
  fun `returns only routes without required permissions when user has empty mask`() {
    // given
    val user = createUser(permissionsMask = 0L)
    // when
    val result = resolveAccessContract(user = user, permissionManager = permissionManager)
    // then
    result.permissions.shouldBeEmpty()
    result.allowedPatterns shouldBe listOf("/", "/settings/**")
  }

  @Test
  fun `returns matching route patterns for user with specific permissions`() {
    // given
    val mask = permissionManager.generateMask(
      listOf(
        Permission.ENV_STATUS_READ.name,
        Permission.MANAGE_USERS_READ.name,
        Permission.MANAGE_USERS_WRITE.name,
      ),
    )
    val user = createUser(permissionsMask = mask)
    // when
    val result = resolveAccessContract(user = user, permissionManager = permissionManager)
    // then
    result.permissions shouldBe listOf(
      Permission.ENV_STATUS_READ.name,
      Permission.MANAGE_USERS_READ.name,
      Permission.MANAGE_USERS_WRITE.name,
    )
    result.allowedPatterns shouldBe listOf(
      "/",
      "/event-logs/**",
      "/users/**",
      "/settings/**",
    )
  }
}

private fun createUser(
  id: Long = 1L,
  username: String = "tester",
  isActive: Boolean = true,
  permissionsMask: Long = 0L,
  isSystemAccount: Boolean = false,
): UserDetails = UserDetails(
  id = id,
  username = username,
  isActive = isActive,
  permissionsMask = permissionsMask,
  isSystemAccount = isSystemAccount,
)
