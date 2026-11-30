package pl.miloszgilga.iha.relay.server.security

import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

private val ADMIN_BIT = TestPermission.ADMIN.bit
private val RING_BELL_BIT = TestPermission.RING_BELL.bit
private val OPEN_GATE_BIT = TestPermission.OPEN_GATE.bit

internal class PermissionManagerTest {
  private val permissionManager = permissionManagerOf<TestPermission>()

  @Test
  fun `return true when user mask contains the exact required permission`() {
    // given
    val userMask = RING_BELL_BIT
    // when
    val result = permissionManager.hasPermission(userMask, TestPermission.RING_BELL)
    // then
    result shouldBe true
  }

  @Test
  fun `return false when user mask lacks the required permission`() {
    // given
    val userMask = RING_BELL_BIT
    // when
    val result = permissionManager.hasPermission(userMask, TestPermission.OPEN_GATE)
    // then
    result shouldBe false
  }

  @Test
  fun `grant access automatically when user mask contains the admin bit`() {
    // given
    val userMask = ADMIN_BIT
    // when
    val result = permissionManager.hasPermission(userMask, TestPermission.OPEN_GATE)
    // then
    result shouldBe true
  }

  @Test
  fun `return true when passing valid string permission and user has access`() {
    // given
    val userMask = OPEN_GATE_BIT
    // when
    val upperCaseResult = permissionManager.hasPermission(userMask, "OPEN_GATE")
    val lowerCaseResult = permissionManager.hasPermission(userMask, "open_gate")
    // then
    upperCaseResult shouldBe true
    lowerCaseResult shouldBe true
  }

  @Test
  fun `return false and handle exception when passing invalid string permission`() {
    // given
    val userMask = ADMIN_BIT
    // when
    val result = permissionManager.hasPermission(userMask, "NON_EXISTING_ROLE")
    // then
    result shouldBe false
  }

  @Test
  fun `return true when user has at least one of the required permissions`() {
    // given
    val userMask = RING_BELL_BIT
    // when
    val result = permissionManager.hasAnyPermission(userMask, TestPermission.RING_BELL, TestPermission.OPEN_GATE)
    // then
    result shouldBe true
  }

  @Test
  fun `return false when user has none of the required permissions`() {
    // given
    val userMask = 0L
    // when
    val result = permissionManager.hasAnyPermission(userMask, TestPermission.RING_BELL, TestPermission.OPEN_GATE)
    // then
    result shouldBe false
  }

  @Test
  fun `return true when user has all of the required permissions`() {
    // given
    val userMask = RING_BELL_BIT or OPEN_GATE_BIT
    // when
    val result = permissionManager.hasAllPermissions(userMask, TestPermission.RING_BELL, TestPermission.OPEN_GATE)
    // then
    result shouldBe true
  }

  @Test
  fun `return false when user is missing at least one of the required permissions`() {
    // given
    val userMask = RING_BELL_BIT
    // when
    val result = permissionManager.hasAllPermissions(userMask, TestPermission.RING_BELL, TestPermission.OPEN_GATE)
    // then
    result shouldBe false
  }

  @Test
  fun `grant new permission by adding its bit to the current mask`() {
    // given
    val initialMask = RING_BELL_BIT
    val expectedMask = RING_BELL_BIT or OPEN_GATE_BIT
    // when
    val resultMask = permissionManager.grant(initialMask, TestPermission.OPEN_GATE)
    // then
    resultMask shouldBe expectedMask
  }

  @Test
  fun `revoke permission by removing its bit from the current mask`() {
    // given
    val initialMask = RING_BELL_BIT or OPEN_GATE_BIT
    val expectedMask = RING_BELL_BIT
    // when
    val resultMask = permissionManager.revoke(initialMask, TestPermission.OPEN_GATE)
    // then
    resultMask shouldBe expectedMask
  }

  @Test
  fun `convert bitmask into a list of active permission string names`() {
    // given
    val userMask = ADMIN_BIT or OPEN_GATE_BIT
    // when
    val activePermissions = permissionManager.getActivePermissionsAsStrings(userMask)
    // then
    activePermissions shouldContainExactlyInAnyOrder listOf("ADMIN", "OPEN_GATE")
  }

  @Test
  fun `calculate mask correctly using the bitmask permission interface directly`() {
    // given
    val adminRole: BitmaskPermission = TestPermission.ADMIN
    val bellPerm: BitmaskPermission = TestPermission.RING_BELL
    // when
    val newMask = adminRole.bit or bellPerm.bit
    // then
    newMask shouldBe 3L
  }
}
