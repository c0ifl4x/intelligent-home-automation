package pl.miloszgilga.iha.relay.server.http

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import pl.miloszgilga.iha.relay.server.db.core.repository.UserDetails
import pl.miloszgilga.iha.relay.server.security.PermissionExpression
import pl.miloszgilga.iha.relay.server.security.TestPermission
import pl.miloszgilga.iha.relay.server.security.anyPermissionsExpr
import pl.miloszgilga.iha.relay.server.security.permissionExpr
import pl.miloszgilga.iha.relay.server.security.permissionManagerOf

private enum class TestRouteRule(
  override val pattern: String,
  override val expression: PermissionExpression,
) : RouteAccessRule<TestPermission> {
  HOME("/", permissionExpr(TestPermission.RING_BELL)),
  DOORBELL(
    "/doorbell/**",
    anyPermissionsExpr(TestPermission.RING_BELL, TestPermission.OPEN_GATE),
  ),
  GATE("/gate/**", permissionExpr(TestPermission.OPEN_GATE)),
  SETTINGS("/settings/**", permissionExpr(TestPermission.RING_BELL)),
}

internal class RouteAccessTest {
  private val permissionManager = permissionManagerOf<TestPermission>()

  @Test
  fun `all protected route patterns have non-blank patterns`() {
    ProtectedRoutePattern.entries.forEach { it.pattern.isNotBlank() shouldBe true }
    TestRouteRule.entries.forEach { it.pattern.isNotBlank() shouldBe true }
  }

  @Test
  fun `returns empty contract when user is null`() {
    // given
    val user: UserDetails? = null
    // when
    val result = resolveAccessContractOf<TestRouteRule, TestPermission>(user, permissionManager)
    // then
    result.permissions.shouldBeEmpty()
    result.allowedPatterns.shouldBeEmpty()
  }

  @Test
  fun `returns wildcard pattern and all permissions for admin user`() {
    // given
    val adminMask = permissionManager.generateMask(listOf(TestPermission.ADMIN.name))
    val user = createUser(permissionsMask = adminMask)
    // when
    val result = resolveAccessContractOf<TestRouteRule, TestPermission>(user, permissionManager)
    // then
    result.permissions shouldBe listOf(TestPermission.ADMIN.name)
    result.allowedPatterns shouldBe listOf("/**")
  }

  @Test
  fun `returns only routes without required permissions when user has empty mask`() {
    // given
    val user = createUser(permissionsMask = 0L)
    // when
    val result = resolveAccessContractOf<TestRouteRule, TestPermission>(user, permissionManager)
    // then
    result.permissions.shouldBeEmpty()
    result.allowedPatterns.shouldBeEmpty()
  }

  @Test
  fun `returns matching route patterns for user with specific permissions`() {
    // given
    val mask = permissionManager.generateMask(
      listOf(
        TestPermission.RING_BELL.name,
        TestPermission.OPEN_GATE.name,
      ),
    )
    val user = createUser(permissionsMask = mask)
    // when
    val result = resolveAccessContractOf<TestRouteRule, TestPermission>(user, permissionManager)
    // then
    result.permissions shouldBe listOf(
      TestPermission.RING_BELL.name,
      TestPermission.OPEN_GATE.name,
    )
    result.allowedPatterns shouldBe listOf(
      "/",
      "/doorbell/**",
      "/gate/**",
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
