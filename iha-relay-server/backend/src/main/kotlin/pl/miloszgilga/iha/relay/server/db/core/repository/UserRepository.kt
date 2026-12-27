package pl.miloszgilga.iha.relay.server.db.core.repository

import io.github.oshai.kotlinlogging.Level
import org.jdbi.v3.sqlobject.statement.SqlQuery
import org.jdbi.v3.sqlobject.statement.SqlUpdate
import pl.miloszgilga.iha.relay.server.db.core.JdbiRepository
import pl.miloszgilga.iha.relay.server.db.core.SQLiteConnectionPool
import pl.miloszgilga.iha.relay.server.db.core.lazyReadDao
import pl.miloszgilga.iha.relay.server.db.core.lazyWriteDao
import pl.miloszgilga.iha.relay.server.security.MaskBearer

internal data class UserDetails(
  val id: Long,
  val username: String,
  val isActive: Boolean,
  override val permissionsMask: Long,
  val isSystemAccount: Boolean,
) : MaskBearer

internal interface UserRepository {
  fun getUsers(): List<UserDetails>

  fun getUserDetails(userId: Long): UserDetails?

  fun getUserDetails(username: String): UserDetails?

  fun getUserPasswordHash(username: String): String?

  fun getUserId(username: String): Long?

  fun getDoNotCheckPassword(userId: Long): Boolean

  fun userExists(username: String): Boolean

  fun createUser(
    username: String,
    hashedDefaultPassword: String,
    isActive: Boolean,
    permissionsMask: Long,
    isSystemAccount: Boolean,
  ): Boolean

  fun updateUserPassword(username: String, newHashedPassword: String, defaultPassword: Boolean): Boolean

  fun updateUserPasswordById(userId: Long, newHashedPassword: String, defaultPassword: Boolean): Boolean

  fun userHasDefaultPassword(username: String): Boolean?

  fun mustChangePassword(username: String): Boolean?

  fun setPermissions(userId: Long, permissionsMask: Long): Boolean

  fun setAccountState(userId: Long, isActive: Boolean): Boolean

  fun setDoNotCheckPassword(userId: Long, doNotCheckPassword: Boolean): Boolean

  fun deleteUser(userId: Long): Boolean

  fun deleteUsers(permissionsMask: Long)
}

internal interface UserSqlObject {
  @SqlQuery("SELECT id, username, is_active, permissions_mask, is_system_account FROM _users ORDER BY id ASC")
  fun getUsers(): List<UserDetails>

  @SqlQuery("SELECT id, username, is_active, permissions_mask, is_system_account FROM _users WHERE id = :userId")
  fun getUserDetails(userId: Long): UserDetails?

  @SqlQuery(
    """
    SELECT id, username, is_active, permissions_mask, is_system_account FROM _users WHERE username = :username
    """
  )
  fun getUserDetails(username: String): UserDetails?

  @SqlQuery("SELECT password FROM _users WHERE username = :username")
  fun getUserPasswordHash(username: String): String?

  @SqlQuery("SELECT id FROM _users WHERE username = :username")
  fun getUserId(username: String): Long?

  @SqlQuery("SELECT do_not_check_password FROM _users WHERE id = :userId")
  fun getDoNotCheckPassword(userId: Long): Boolean?

  @SqlQuery("SELECT EXISTS(SELECT 1 FROM _users WHERE username = :username)")
  fun userExists(username: String): Boolean

  @SqlUpdate(
    """
    INSERT INTO _users (username, password, is_active, permissions_mask, is_system_account)
    VALUES (:username, :password, :isActive, :permissionsMask, :isSystemAccount)
    """
  )
  fun createUser(
    username: String,
    password: String,
    isActive: Boolean,
    permissionsMask: Long,
    isSystemAccount: Boolean,
  ): Int

  @SqlUpdate(
    """
    UPDATE _users SET password = :newPassword, default_password = :defaultPassword
    WHERE username = :username
    """
  )
  fun updateUserPassword(username: String, newPassword: String, defaultPassword: Boolean): Int

  @SqlUpdate(
    """
    UPDATE _users SET password = :newPassword, default_password = :defaultPassword
    WHERE id = :userId
    """
  )
  fun updateUserPasswordById(userId: Long, newPassword: String, defaultPassword: Boolean): Int

  @SqlQuery("SELECT default_password FROM _users WHERE username = :username")
  fun userHasDefaultPassword(username: String): Boolean?

  @SqlQuery(
    """
    SELECT
      CASE
        WHEN COALESCE(default_password, 0) = 1
          AND COALESCE(do_not_check_password, 0) = 0
        THEN 1
        ELSE 0
      END
    FROM _users
    WHERE username = :username
    """
  )
  fun mustChangePassword(username: String): Boolean?

  @SqlUpdate("UPDATE _users SET permissions_mask = :permissionsMask WHERE id = :userId")
  fun setPermissions(userId: Long, permissionsMask: Long): Int

  @SqlUpdate("UPDATE _users SET is_active = :isActive WHERE id = :userId")
  fun setAccountState(userId: Long, isActive: Boolean): Int

  @SqlUpdate("UPDATE _users SET do_not_check_password = :doNotCheckPassword WHERE id = :userId")
  fun setDoNotCheckPassword(userId: Long, doNotCheckPassword: Boolean): Int

  @SqlUpdate("DELETE FROM _users WHERE id = :userId")
  fun deleteUser(userId: Long): Int

  @SqlUpdate("DELETE FROM _users WHERE permissions_mask = :permissionsMask")
  fun deleteUsers(permissionsMask: Long): Int
}

internal class JdbiUserRepository(
  pool: SQLiteConnectionPool,
) : JdbiRepository<UserSqlObject>(
  daoClass = UserSqlObject::class,
  readDelegate = pool.lazyReadDao(),
  writeDelegate = pool.lazyWriteDao(),
), UserRepository {

  override fun getUsers(): List<UserDetails> = queryOrDefault(
    default = emptyList(),
    errorMessage = { "Unable to get all users from table: _users" },
    onSuccessLog = { "Successfully fetched ${it.size} user(s)" },
  ) { getUsers() }

  override fun getUserDetails(userId: Long): UserDetails? = queryOrNull(
    errorMessage = { "Unable to get user details with id: $userId" },
    onFoundLog = { "Found user details with id: $userId" },
  ) { getUserDetails(userId) }

  override fun getUserDetails(username: String): UserDetails? = queryOrNull(
    errorMessage = { "Unable to get user details with username: $username" },
    onFoundLog = { "Found user details with username: $username" },
  ) { getUserDetails(username) }

  override fun getUserPasswordHash(username: String): String? = queryOrNull(
    errorMessage = { "Unable to get password hash from user with username: $username" },
    onFoundLog = { "Found password hash for user: $username" },
  ) { getUserPasswordHash(username) }

  override fun getUserId(username: String): Long? = queryOrNull(
    errorMessage = { "Unable to get user id from user with username: $username" },
    onFoundLog = { "Found id for user: $username" },
  ) { getUserId(username) }

  override fun getDoNotCheckPassword(userId: Long): Boolean = queryOrDefault(
    default = false,
    errorMessage = { "Unable to get do not check password flag for user with id: $userId" },
    onSuccessLog = { "User $userId do_not_check_password: $it" },
  ) { getDoNotCheckPassword(userId) ?: false }

  override fun userExists(username: String): Boolean = queryOrDefault(
    default = false,
    errorMessage = { "Error checking if user exists: $username" },
    onSuccessLog = { "User '$username' exists: $it" },
  ) { userExists(username) }

  override fun createUser(
    username: String,
    hashedDefaultPassword: String,
    isActive: Boolean,
    permissionsMask: Long,
    isSystemAccount: Boolean,
  ): Boolean = executeUpdate(
    successMessage = { "Created user with username: $username" },
    errorMessage = { "Unable to create user with username: $username" },
  ) { createUser(username, hashedDefaultPassword, isActive, permissionsMask, isSystemAccount) }

  override fun updateUserPassword(
    username: String,
    newHashedPassword: String,
    defaultPassword: Boolean,
  ): Boolean = executeUpdate(
    successMessage = { "Updated password for user: $username" },
    notFoundMessage = { "Password update failed - user not found: $username" },
    errorMessage = { "Unable to update password for user with username: $username" },
  ) { updateUserPassword(username, newHashedPassword, defaultPassword) }

  override fun updateUserPasswordById(
    userId: Long,
    newHashedPassword: String,
    defaultPassword: Boolean,
  ): Boolean = executeUpdate(
    successMessage = { "Updated password for user with id: $userId" },
    notFoundMessage = { "Password update failed - user with id not found: $userId" },
    errorMessage = { "Unable to update password for user with id: $userId" },
  ) { updateUserPasswordById(userId, newHashedPassword, defaultPassword) }

  override fun userHasDefaultPassword(username: String): Boolean? = queryOrNull(
    errorMessage = { "Unable to get default password info from user with username: $username" },
    onFoundLog = { "User '$username' default password status: $it" },
  ) { userHasDefaultPassword(username) }

  override fun mustChangePassword(username: String): Boolean? = queryOrNull(
    errorMessage = { "Unable to check password status for user: $username" },
    onFoundLog = { "Password status for user: $username - $it" },
  ) { mustChangePassword(username) }

  override fun setPermissions(userId: Long, permissionsMask: Long): Boolean = executeUpdate(
    successMessage = { "Successfully set permissions mask $permissionsMask for user with id $userId" },
    notFoundMessage = { "Permissions set failed - user with id $userId not found" },
    errorMessage = { "Unable to set permissions for user with id: $userId" },
  ) { setPermissions(userId, permissionsMask) }

  override fun setAccountState(userId: Long, isActive: Boolean): Boolean = executeUpdate(
    successMessage = { "Successfully set active state $isActive for user with id $userId" },
    notFoundMessage = { "Active state set failed - user with id $userId not found" },
    errorMessage = { "Unable to set active state for user with id: $userId" },
  ) { setAccountState(userId, isActive) }

  override fun setDoNotCheckPassword(userId: Long, doNotCheckPassword: Boolean): Boolean = executeUpdate(
    successMessage = { "Successfully set do not check password $doNotCheckPassword for user with id $userId" },
    notFoundMessage = { "Do not check password set failed - user with id $userId not found" },
    errorMessage = { "Unable to set do not check password for user with id: $userId" },
  ) { setDoNotCheckPassword(userId, doNotCheckPassword) }

  override fun deleteUser(userId: Long): Boolean = executeUpdate(
    logLevel = Level.WARN,
    successMessage = { "Deleted user with id $userId from table: _users" },
    errorMessage = { "Unable to delete user with id: $userId from table: _users" },
  ) { deleteUser(userId) }

  override fun deleteUsers(permissionsMask: Long) {
    executeBatchUpdate(
      successMessage = { affected -> "Deleted all users ($affected) from table: _users" },
      errorMessage = { "Unable to delete all users from table: _users" },
    ) { deleteUsers(permissionsMask) }
  }
}
