package pl.miloszgilga.iha.relay.server.db.core.repository

import pl.miloszgilga.iha.relay.server.security.hashPassword

internal class InMemoryUserRepository : UserRepository {
  private val byId = mutableMapOf<Long, UserDetails>()
  private val hashes = mutableMapOf<String, String>()
  private val defaultFlags = mutableMapOf<String, Boolean>()
  private val doNotCheckFlags = mutableMapOf<Long, Boolean>()
  private var nextId = 1L

  internal fun seedUserInternal(details: UserDetails, passwordHash: String, hasDefaultPassword: Boolean) {
    byId[details.id] = details
    hashes[details.username] = passwordHash
    defaultFlags[details.username] = hasDefaultPassword
    if (details.id >= nextId) {
      nextId = details.id + 1L
    }
  }

  override fun getUsers(): List<UserDetails> = byId.values.toList()

  override fun getUserDetails(userId: Long): UserDetails? = byId[userId]

  override fun getUserDetails(username: String): UserDetails? = byId.values.firstOrNull { it.username == username }

  override fun getUserPasswordHash(username: String): String? = hashes[username]

  override fun getUserId(username: String): Long? = byId.values.firstOrNull { it.username == username }?.id

  override fun getDoNotCheckPassword(userId: Long): Boolean = doNotCheckFlags[userId] ?: false

  override fun userExists(username: String): Boolean = byId.values.any { it.username == username }

  override fun createUser(
    username: String,
    hashedDefaultPassword: String,
    isActive: Boolean,
    permissionsMask: Long,
    isSystemAccount: Boolean,
  ): Boolean {
    if (userExists(username)) {
      return false
    }
    val id = nextId++
    byId[id] = UserDetails(
      id = id,
      username = username,
      isActive = isActive,
      permissionsMask = permissionsMask,
      isSystemAccount = isSystemAccount,
    )
    hashes[username] = hashedDefaultPassword
    defaultFlags[username] = true
    return true
  }

  override fun updateUserPassword(username: String, newHashedPassword: String, defaultPassword: Boolean): Boolean {
    if (!userExists(username)) {
      return false
    }
    hashes[username] = newHashedPassword
    defaultFlags[username] = defaultPassword
    return true
  }

  override fun updateUserPasswordById(userId: Long, newHashedPassword: String, defaultPassword: Boolean): Boolean {
    val user = byId[userId] ?: return false
    hashes[user.username] = newHashedPassword
    defaultFlags[user.username] = defaultPassword
    return true
  }

  override fun userHasDefaultPassword(username: String): Boolean? = defaultFlags[username]

  override fun mustChangePassword(username: String): Boolean? {
    val user = getUserDetails(username) ?: return null
    val hasDefault = defaultFlags[username] ?: false
    val omitCheck = doNotCheckFlags[user.id] ?: false
    return hasDefault && !omitCheck
  }

  override fun setPermissions(userId: Long, permissionsMask: Long): Boolean {
    val current = byId[userId] ?: return false
    byId[userId] = current.copy(permissionsMask = permissionsMask)
    return true
  }

  override fun setAccountState(userId: Long, isActive: Boolean): Boolean {
    val current = byId[userId] ?: return false
    byId[userId] = current.copy(isActive = isActive)
    return true
  }

  override fun setDoNotCheckPassword(userId: Long, doNotCheckPassword: Boolean): Boolean {
    if (!byId.containsKey(userId)) {
      return false
    }
    doNotCheckFlags[userId] = doNotCheckPassword
    return true
  }

  override fun deleteUser(userId: Long): Boolean {
    val removed = byId.remove(userId) ?: return false
    hashes.remove(removed.username)
    defaultFlags.remove(removed.username)
    doNotCheckFlags.remove(userId)
    return true
  }

  override fun deleteUsers(permissionsMask: Long) {
    val toRemove = byId.values.filter { it.permissionsMask == permissionsMask }.map { it.id }
    toRemove.forEach { deleteUser(it) }
  }
}

internal fun UserRepository.seedUser(
  details: UserDetails,
  rawPassword: String = "",
  hasDefaultPassword: Boolean = false,
) {
  val repo = this as? InMemoryUserRepository
    ?: error("seedUser requires InMemoryUserRepository, got ${this::class.qualifiedName}")
  repo.seedUserInternal(
    details = details,
    passwordHash = rawPassword.hashPassword(),
    hasDefaultPassword = hasDefaultPassword,
  )
}
