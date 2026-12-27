package pl.miloszgilga.iha.relay.server.service

import io.github.oshai.kotlinlogging.KotlinLogging
import pl.miloszgilga.iha.relay.server.db.core.TransactionRunner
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
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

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

  fun updateUserPrivileges(actorUserId: Long, targetUserId: Long, privileges: List<String>)

  fun updateAccountState(actorUserId: Long, targetUserId: Long, isActive: Boolean)

  fun deleteUser(actorUserId: Long, targetUserId: Long)

  fun revokePassword(actorUserId: Long, targetUserId: Long): RevokedPasswordResult
}

internal class UserServiceImpl(
  private val userRepository: UserRepository,
  private val activationTokenRepository: ActivationTokenRepository,
  private val permissionManager: PermissionManager<Permission>,
  private val transactionRunner: TransactionRunner,
  private val activationTtl: Duration = 3600.seconds,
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
    val now = Instant.now()
    val expiresAt = now.plusSeconds(activationTtl.inWholeSeconds)
    val rawToken = generateActivationToken()
    val tokenHash = hashActivationToken(rawToken)

    val details = transactionRunner.inTransaction {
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
      val user = userRepository.getUserDetails(username) ?: run {
        log.error { "Created user lookup failed inside transaction for username=$username" }
        throw ServiceOperationException(reason = "created_user_lookup_failed")
      }

      issueActivationTokenTx(user.id, ActivationTokenPurpose.CREATE_ACCOUNT, now, expiresAt, tokenHash)
      user
    }
    return CreatedUserResult(
      user = details,
      activationToken = rawToken,
      activationExpiresAt = expiresAt,
    )
  }

  override fun getUserPrivileges(userId: Long): UserPrivilegesResult {
    val user = requireUserDetails(userId)
    val options = parsePermissions { permission ->
      permissionManager.hasPermission(user.permissionsMask, permission.name, false)
    }
    return UserPrivilegesResult(user = user, permissions = options)
  }

  override fun updateUserPrivileges(actorUserId: Long, targetUserId: Long, privileges: List<String>) {
    val normalizedPrivileges = normalizePrivileges(privileges)
    val user = requireMutableUser(
      actorUserId = actorUserId,
      targetUserId = targetUserId,
      action = "change permissions",
    )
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
    val now = Instant.now()
    val expiresAt = now.plusSeconds(activationTtl.inWholeSeconds)
    val rawToken = generateActivationToken()
    val tokenHash = hashActivationToken(rawToken)
    transactionRunner.inTransaction {
      setPendingActivationPassword(userId = user.id, failureReason = "password_revoke_failed")
      issueActivationTokenTx(
        userId = user.id,
        purpose = ActivationTokenPurpose.REVOKE_PASSWORD,
        now = now,
        expiresAt = expiresAt,
        tokenHash = tokenHash,
      )
    }
    return RevokedPasswordResult(
      userId = user.id,
      username = user.username,
      activationToken = rawToken,
      activationExpiresAt = expiresAt,
    )
  }

  private fun issueActivationTokenTx(
    userId: Long,
    purpose: ActivationTokenPurpose,
    now: Instant,
    expiresAt: Instant,
    tokenHash: String,
  ) {
    activationTokenRepository.invalidateActiveTokensForUser(userId, now.toEpochMilli())
    val created = activationTokenRepository.createToken(
      userId = userId,
      tokenHash = tokenHash,
      purpose = purpose,
      expiresAtUtc = expiresAt.toEpochMilli(),
      createdAtUtc = now.toEpochMilli(),
    )
    if (!created) {
      log.error { "Activation token creation failed for userId=$userId, purpose=$purpose" }
      throw ServiceOperationException(reason = "activation_token_create_failed")
    }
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
