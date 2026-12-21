package pl.miloszgilga.iha.relay.server.security

import io.github.oshai.kotlinlogging.KotlinLogging
import pl.miloszgilga.iha.relay.server.bootstrap.ComponentLifecycle
import pl.miloszgilga.iha.relay.server.db.core.repository.UserRepository

private val log = KotlinLogging.logger {}

internal class PasswordManager(
  private val userRepository: UserRepository,
  private val username: String = "admin",
  private val passwordLength: Int = 16,
  private val onPasswordGenerated: ((username: String, rawPassword: String) -> Unit)? = null,
) : ComponentLifecycle {

  override fun init() {
    when {
      !userRepository.userExists(username) -> createDefaultAdmin()
      else -> regenerateDefaultPasswordIfNeeded()
    }
  }

  fun verify(username: String, incomingPassword: String): Boolean {
    val passwordHash = userRepository.getUserPasswordHash(username) ?: run {
      log.debug { "Verification failed: password hash not found in DB for user '$username'" }
      return false
    }
    return incomingPassword.verifyPasswordHash(passwordHash).also { verified ->
      log.debug { "Verification result for user '$username': $verified" }
    }
  }

  private fun createDefaultAdmin() {
    log.debug { "Admin user '$username' does not exist, creating default setup" }
    userRepository.deleteUsers(Permission.ADMIN.bit)
    val password = generateSecurePassword(passwordLength)
    userRepository.createUser(
      username = username,
      hashedDefaultPassword = password.hashPassword(),
      isActive = true,
      permissionsMask = Permission.ADMIN.bit,
      isSystemAccount = true,
    )
    printLoginDetails(password)
  }

  private fun regenerateDefaultPasswordIfNeeded() {
    log.debug { "Admin user '$username' exists, checking if default password is in use" }
    when (userRepository.userHasDefaultPassword(username)) {
      null -> log.error { "Failed to check default password status (returned null)" }
      false -> log.debug { "Admin user is NOT using a default password, setup skipped" }
      true -> {
        log.debug { "Admin user is using default password, regenerating" }
        val password = generateSecurePassword(passwordLength)
        userRepository.updateUserPassword(
          username = username,
          newHashedPassword = password.hashPassword(),
          defaultPassword = true,
        )
        printLoginDetails(password)
      }
    }
  }

  private fun printLoginDetails(rawPassword: String) {
    onPasswordGenerated?.invoke(username, rawPassword)
    println("\n\tadmin username: $username")
    println("\tadmin password: $rawPassword\n")
  }

  override fun close() {
  }
}
