package pl.miloszgilga.iha.relay.server.security

import io.github.oshai.kotlinlogging.KotlinLogging
import pl.miloszgilga.iha.relay.server.bootstrap.ComponentLifecycle
import pl.miloszgilga.iha.relay.server.db.core.repository.UserRepository
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions

private val log = KotlinLogging.logger {}

internal class PasswordManager(
  private val userRepository: UserRepository,
  private val username: String = "admin",
  private val passwordLength: Int = 16,
  private val persistCredentials: Boolean = true,
  private val credentialsFile: Path = Path.of("secrets", "initial-admin-password.txt"),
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

  fun onPasswordChanged(username: String) {
    if (persistCredentials && username == this.username) {
      deleteCredentialsFile()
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
    handleGeneratedPassword(password)
  }

  private fun regenerateDefaultPasswordIfNeeded() {
    log.debug { "Admin user '$username' exists, checking if default password is in use" }
    when (userRepository.userHasDefaultPassword(username)) {
      null -> log.error { "Failed to check default password status (returned null)" }
      false -> {
        log.debug { "Admin user is NOT using a default password, setup skipped" }
        deleteCredentialsFile()
      }

      true -> {
        log.debug { "Admin user is using default password, regenerating" }
        val password = generateSecurePassword(passwordLength)
        userRepository.updateUserPassword(
          username = username,
          newHashedPassword = password.hashPassword(),
          defaultPassword = true,
        )
        handleGeneratedPassword(password)
      }
    }
  }

  private fun handleGeneratedPassword(rawPassword: String) {
    onPasswordGenerated?.invoke(username, rawPassword)
    if (!persistCredentials) {
      return
    }
    writeCredentialsFile(rawPassword)
    log.info { "Initial admin credentials written to ${credentialsFile.toAbsolutePath()}" }
  }

  private fun writeCredentialsFile(rawPassword: String) {
    val targetFile = credentialsFile.toAbsolutePath()
    val parent = targetFile.parent
    if (parent != null) {
      Files.createDirectories(parent)
    }
    val tempFile = Files.createTempFile(parent, ".initial-admin-password-", ".tmp")
    try {
      applyOwnerOnlyPermissions(tempFile)
      Files.writeString(tempFile, "username=$username\npassword=$rawPassword\n", Charsets.UTF_8)
      Files.move(
        tempFile,
        targetFile,
        StandardCopyOption.REPLACE_EXISTING,
        StandardCopyOption.ATOMIC_MOVE,
      )
      applyOwnerOnlyPermissions(targetFile)
    } catch (_: Exception) {
      runCatching {
        Files.move(tempFile, targetFile, StandardCopyOption.REPLACE_EXISTING)
        applyOwnerOnlyPermissions(targetFile)
      }.onFailure {
        runCatching { Files.deleteIfExists(tempFile) }
        throw it
      }
    }
  }

  private fun applyOwnerOnlyPermissions(path: Path) {
    runCatching {
      Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-------"))
    }
  }

  private fun deleteCredentialsFile() {
    val targetFile = credentialsFile.toAbsolutePath()
    runCatching {
      if (Files.deleteIfExists(targetFile)) {
        log.info { "Removed initial admin password file $targetFile" }
      }
    }.onFailure { ex ->
      log.warn(ex) { "Failed to delete initial admin password file $targetFile" }
    }
  }

  override fun close() {
  }
}
