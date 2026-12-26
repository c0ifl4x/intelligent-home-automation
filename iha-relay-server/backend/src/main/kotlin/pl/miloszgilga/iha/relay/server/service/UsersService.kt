package pl.miloszgilga.iha.relay.server.service

import io.github.oshai.kotlinlogging.KotlinLogging
import pl.miloszgilga.iha.relay.server.db.core.repository.ActivationTokenPurpose
import pl.miloszgilga.iha.relay.server.db.core.repository.ActivationTokenRepository
import pl.miloszgilga.iha.relay.server.db.core.repository.UserDetails
import pl.miloszgilga.iha.relay.server.db.core.repository.UserRepository
import pl.miloszgilga.iha.relay.server.security.Permission
import pl.miloszgilga.iha.relay.server.security.PermissionAccess
import pl.miloszgilga.iha.relay.server.security.PermissionManager
import pl.miloszgilga.iha.relay.server.security.generateActivationToken
import pl.miloszgilga.iha.relay.server.security.hashActivationToken
import java.time.Instant
import java.util.UUID

private val log = KotlinLogging.logger {}

private val permissionSummaryByBit = compareBy<PermissionSummary> { it.bit }.thenBy { it.name }
private val permissionOptionByBit = compareBy<PermissionOption> { it.bit }.thenBy { it.name }

internal data class PermissionOption(
  val name: String,
  val bitmask: String,
  val bit: Long,
  val isAdmin: Boolean,
  val enabled: Boolean,
)

internal data class PermissionSummary(
  val name: String,
  val bitmask: String,
  val bit: Long,
  val isAdmin: Boolean,
  val usersCount: Int,
)

internal data class UsersOverviewResult(
  val users: List<UserDetails>,
  val permissions: List<PermissionSummary>,
)

internal data class ActivationIssueResult(
  val token: String,
  val expiresAt: Instant,
)

internal data class CreatedUserResult(
  val user: UserDetails,
  val activationToken: String,
  val activationExpiresAt: Instant,
)

internal data class UserPrivilegesResult(
  val user: UserDetails,
  val permissions: List<PermissionOption>,
)

internal data class RevokedPasswordResult(
  val userId: Long,
  val username: String,
  val activationToken: String,
  val activationExpiresAt: Instant,
)

internal interface UserService {
  fun getUsersOverview(): UsersOverviewResult

  fun getPermissionOptions(): List<PermissionOption>

  fun createUser(username: String, isActive: Boolean, privileges: List<String>): CreatedUserResult

  fun getUserPrivileges(userId: Long): UserPrivilegesResult

  fun updateUserPrivileges(userId: Long, privileges: List<String>)

  fun updateAccountState(actorUserId: Long, targetUserId: Long, isActive: Boolean)

  fun deleteUser(actorUserId: Long, targetUserId: Long)

  fun revokePassword(actorUserId: Long, targetUserId: Long): RevokedPasswordResult
}

internal class UserServiceImpl(
  private val userRepository: UserRepository,
  private val activationTokenRepository: ActivationTokenRepository,
  private val permissionManager: PermissionManager<Permission>,
  private val activationTtlSeconds: Long = 3600L,
) : UserService {

  override fun getUsersOverview(): UsersOverviewResult {
    val users = userRepository.getUsers()
    val permissions = permissionManager.permissions
      .map { permission ->
        PermissionSummary(
          name = permission.name,
          bitmask = permissionManager.formatBitmaskString(permission),
          bit = permission.bit,
          isAdmin = permission.admin,
          usersCount = permissionManager.countEntitiesWithPermission(users, permission),
        )
      }
      .sortedWith(permissionSummaryByBit)
    return UsersOverviewResult(users = users, permissions = permissions)
  }

  override fun getPermissionOptions(): List<PermissionOption> = parsePermissions { false }

  override fun createUser(
    username: String,
    isActive: Boolean,
    privileges: List<String>,
  ): CreatedUserResult {
    val normalizedPrivileges = normalizePrivileges(privileges)
    if (userRepository.userExists(username)) {
      log.warn { "Create user rejected: $username already exists" }
      throw UserAlreadyExistsException(username)
    }
    val permissionMask = permissionManager.generateMask(normalizedPrivileges)

    val created = userRepository.createUser(
      username = username,
      hashedDefaultPassword = pendingActivationPlaceholder(),
      isActive = isActive,
      permissionsMask = permissionMask,
      isSystemAccount = false,
    )
    if (!created) {
      throw ServiceOperationException(reason = "user_create_failed")
    }
    val details = userRepository.getUserDetails(username)
      ?: throw ServiceOperationException(reason = "created_user_lookup_failed")

    val activation = issueActivationToken(details.id, ActivationTokenPurpose.CREATE_ACCOUNT)
    return CreatedUserResult(
      user = details,
      activationToken = activation.token,
      activationExpiresAt = activation.expiresAt,
    )
  }

  override fun getUserPrivileges(userId: Long): UserPrivilegesResult {
    val user = requireUserDetails(userId)
    val options = parsePermissions { permission ->
      permissionManager.hasPermission(user.permissionsMask, permission.name, false)
    }
    return UserPrivilegesResult(user = user, permissions = options)
  }

  override fun updateUserPrivileges(userId: Long, privileges: List<String>) {
    val normalizedPrivileges = normalizePrivileges(privileges)
    val user = requireMutableUser(targetUserId = userId, action = "change permissions")
    val mask = permissionManager.generateMask(normalizedPrivileges)
    if (!userRepository.setPermissions(user.id, mask)) {
      throw ServiceOperationException(reason = "permissions_update_failed")
    }
  }

  override fun updateAccountState(actorUserId: Long, targetUserId: Long, isActive: Boolean) {
    val user =
      requireMutableUser(actorUserId = actorUserId, targetUserId = targetUserId, action = "change account state")
    if (!userRepository.setAccountState(user.id, isActive)) {
      throw ServiceOperationException(reason = "account_state_update_failed")
    }
  }

  override fun deleteUser(actorUserId: Long, targetUserId: Long) {
    val user = requireMutableUser(actorUserId = actorUserId, targetUserId = targetUserId, action = "delete")
    if (!userRepository.deleteUser(user.id)) {
      throw ServiceOperationException(reason = "user_delete_failed")
    }
  }

  override fun revokePassword(actorUserId: Long, targetUserId: Long): RevokedPasswordResult {
    val user = requireMutableUser(actorUserId = actorUserId, targetUserId = targetUserId, action = "revoke password")
    setPendingActivationPassword(userId = user.id, failureReason = "password_revoke_failed")
    val activation = issueActivationToken(user.id, ActivationTokenPurpose.REVOKE_PASSWORD)
    return RevokedPasswordResult(
      userId = user.id,
      username = user.username,
      activationToken = activation.token,
      activationExpiresAt = activation.expiresAt,
    )
  }

  private fun requireUserDetails(userId: Long): UserDetails =
    userRepository.getUserDetails(userId) ?: throw UserNotFoundException(userId)

  private fun requireMutableUser(
    actorUserId: Long? = null,
    targetUserId: Long,
    action: String,
  ): UserDetails {
    if (actorUserId != null && actorUserId == targetUserId) {
      log.warn { "Rejected self-action '$action' for user id=$actorUserId" }
      throw ForbiddenUserActionException(action = action, reason = "cannot_modify_self")
    }
    val user = requireUserDetails(targetUserId)
    if (user.isSystemAccount) {
      log.warn { "Rejected action '$action' on system account '${user.username}' (id=${user.id})" }
      throw ForbiddenUserActionException(action = action, reason = "cannot_modify_system_account")
    }
    return user
  }

  private fun setPendingActivationPassword(userId: Long, failureReason: String) {
    val updated = userRepository.updateUserPasswordById(
      userId = userId,
      newHashedPassword = pendingActivationPlaceholder(),
      defaultPassword = true,
    )
    if (!updated) {
      throw ServiceOperationException(reason = failureReason)
    }
  }

  private fun parsePermissions(isEnabled: (Permission) -> Boolean): List<PermissionOption> = Permission.entries
    .map { permission ->
      PermissionOption(
        name = permission.name,
        bitmask = permissionManager.formatBitmaskString(permission),
        bit = permission.bit,
        isAdmin = permission.admin,
        enabled = isEnabled(permission),
      )
    }
    .sortedWith(permissionOptionByBit)

  private fun issueActivationToken(userId: Long, purpose: ActivationTokenPurpose): ActivationIssueResult {
    val now = Instant.now()
    val expiresAt = now.plusSeconds(activationTtlSeconds)
    val rawToken = generateActivationToken()
    val tokenHash = hashActivationToken(rawToken)

    activationTokenRepository.invalidateActiveTokensForUser(userId, now.toEpochMilli())
    val created = activationTokenRepository.createToken(
      userId = userId,
      tokenHash = tokenHash,
      purpose = purpose,
      expiresAtUtc = expiresAt.toEpochMilli(),
      createdAtUtc = now.toEpochMilli(),
    )
    if (!created) {
      throw ServiceOperationException(reason = "activation_token_create_failed")
    }
    return ActivationIssueResult(token = rawToken, expiresAt = expiresAt)
  }
}

private fun pendingActivationPlaceholder(): String = "!pending-activation:${UUID.randomUUID()}"

private fun normalizePrivileges(rawPrivileges: Collection<String>): List<String> {
  val permissionsByName = Permission.entries.associateBy { it.name }
  val resolved = rawPrivileges
    .asSequence()
    .map { it.trim().uppercase() }
    .filter { it.isNotEmpty() }
    .mapNotNull { permissionsByName[it] }
    .toMutableSet()
  val impliedReads = resolved
    .filter { it.access == PermissionAccess.WRITE }
    .mapNotNull { writePerm ->
      Permission.entries.firstOrNull {
        it.resource == writePerm.resource && it.access == PermissionAccess.READ
      }
    }
  resolved.addAll(impliedReads)
  return Permission.entries
    .filter { it in resolved }
    .map { it.name }
}
