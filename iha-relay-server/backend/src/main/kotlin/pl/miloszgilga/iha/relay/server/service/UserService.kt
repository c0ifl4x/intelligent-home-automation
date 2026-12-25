package pl.miloszgilga.iha.relay.server.service

import io.github.oshai.kotlinlogging.KotlinLogging
import pl.miloszgilga.iha.relay.server.db.core.repository.UserDetails
import pl.miloszgilga.iha.relay.server.db.core.repository.UserRepository
import pl.miloszgilga.iha.relay.server.http.exception.ApiErrorCode
import pl.miloszgilga.iha.relay.server.http.exception.ConflictApiException
import pl.miloszgilga.iha.relay.server.http.exception.ForbiddenApiException
import pl.miloszgilga.iha.relay.server.http.exception.InternalServerErrorApiException
import pl.miloszgilga.iha.relay.server.http.exception.NotFoundApiException
import pl.miloszgilga.iha.relay.server.http.orThrow
import pl.miloszgilga.iha.relay.server.http.route.PermissionOptionDto
import pl.miloszgilga.iha.relay.server.security.Permission
import pl.miloszgilga.iha.relay.server.security.PermissionAccess
import pl.miloszgilga.iha.relay.server.security.PermissionManager
import pl.miloszgilga.iha.relay.server.security.generateSecurePassword
import pl.miloszgilga.iha.relay.server.security.hashPassword

private val log = KotlinLogging.logger {}

private val permissionSummaryByBit = compareBy<PermissionSummary> { it.bit }.thenBy { it.name }
private val permissionOptionByBit = compareBy<PermissionOptionDto> { it.bit }.thenBy { it.name }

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
  val generatedPassword: String?,
)

internal data class UserPrivilegesResult(
  val user: UserDetails,
  val permissions: List<PermissionOptionDto>,
)

internal data class RevokedPasswordResult(
  val userId: Long,
  val username: String,
  val generatedPassword: String,
)

internal interface UserService {
  fun getUsersOverview(): UsersOverviewResult

  fun getPermissionOptions(): List<PermissionOptionDto>

  fun createUser(username: String, password: String?, isActive: Boolean, privileges: List<String>): CreatedUserResult

  fun getUserPrivileges(userId: Long): UserPrivilegesResult

  fun updateUserPrivileges(userId: Long, privileges: List<String>)

  fun updateAccountState(userId: Long, isActive: Boolean)

  fun deleteUser(userId: Long)

  fun revokePassword(userId: Long): RevokedPasswordResult
}

internal class UserServiceImpl(
  private val userRepository: UserRepository,
  private val permissionManager: PermissionManager<Permission>,
  private val passwordLength: Int = 16,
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

  override fun getPermissionOptions(): List<PermissionOptionDto> = parsePermissions { false }

  override fun createUser(
    username: String,
    password: String?,
    isActive: Boolean,
    privileges: List<String>
  ): CreatedUserResult {
    val normalizedPrivileges = normalizePrivileges(privileges)
    if (userRepository.userExists(username)) {
      log.warn { "Create user rejected: '$username' already exists" }
      throw ConflictApiException(ApiErrorCode.USER_ALREADY_EXISTS)
    }
    val (rawPassword, generatedPassword) = password
      ?.takeIf { it.isNotBlank() }
      ?.let { it to null }
      ?: generateSecurePassword(passwordLength).let { it to it }

    val permissionMask = permissionManager.generateMask(normalizedPrivileges)
    val hashedPassword = rawPassword.hashPassword()

    val created = userRepository.createUser(
      username = username,
      hashedDefaultPassword = hashedPassword,
      isActive = isActive,
      permissionsMask = permissionMask,
      isSystemAccount = false,
    )
    if (!created) {
      throw InternalServerErrorApiException(ApiErrorCode.INVALID_BODY)
    }
    val details = userRepository.getUserDetails(username)
      ?: throw InternalServerErrorApiException(ApiErrorCode.INVALID_BODY)

    return CreatedUserResult(user = details, generatedPassword = generatedPassword)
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
    val user = requireUserDetails(userId)
    rejectSystemAccount(user, "change permissions")
    val mask = permissionManager.generateMask(normalizedPrivileges)
    userRepository.setPermissions(userId, mask)
      .takeIf { it }
      .orThrow { InternalServerErrorApiException(ApiErrorCode.INVALID_BODY) }
  }

  override fun updateAccountState(userId: Long, isActive: Boolean) {
    val user = requireUserDetails(userId)
    rejectSystemAccount(user, "change account state")
    userRepository.setAccountState(userId, isActive)
      .takeIf { it }
      .orThrow { InternalServerErrorApiException(ApiErrorCode.INVALID_BODY) }
  }

  override fun deleteUser(userId: Long) {
    val user = requireUserDetails(userId)
    rejectSystemAccount(user, "delete")
    userRepository.deleteUser(userId)
      .takeIf { it }
      .orThrow { InternalServerErrorApiException(ApiErrorCode.INVALID_BODY) }
  }

  override fun revokePassword(userId: Long): RevokedPasswordResult {
    val user = requireUserDetails(userId)
    rejectSystemAccount(user, "revoke password")
    val rawPassword = generateSecurePassword(passwordLength)
    val hashedPassword = rawPassword.hashPassword()
    userRepository.updateUserPassword(
      username = user.username,
      newHashedPassword = hashedPassword,
      defaultPassword = true,
    ).takeIf { it }
      .orThrow { InternalServerErrorApiException(ApiErrorCode.PASSWORD_CHANGE_FAILED) }

    return RevokedPasswordResult(
      userId = user.id,
      username = user.username,
      generatedPassword = rawPassword,
    )
  }

  private fun requireUserDetails(userId: Long): UserDetails =
    userRepository.getUserDetails(userId).orThrow { NotFoundApiException(ApiErrorCode.INVALID_BODY) }

  private fun rejectSystemAccount(user: UserDetails, action: String) {
    if (user.isSystemAccount) {
      log.warn { "Rejected action '$action' on system account '${user.username}' (id=${user.id})" }
      throw ForbiddenApiException(ApiErrorCode.INVALID_BODY)
    }
  }

  private fun parsePermissions(isEnabled: (Permission) -> Boolean): List<PermissionOptionDto> = Permission.entries
    .map { permission ->
      PermissionOptionDto(
        name = permission.name,
        bitmask = permissionManager.formatBitmaskString(permission),
        bit = permission.bit,
        isAdmin = permission.admin,
        enabled = isEnabled(permission),
      )
    }
    .sortedWith(permissionOptionByBit)
}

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
