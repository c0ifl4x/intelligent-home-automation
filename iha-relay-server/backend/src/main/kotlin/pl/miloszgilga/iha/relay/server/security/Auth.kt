package pl.miloszgilga.iha.relay.server.security

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import kotlin.random.asKotlinRandom

private val LOWERCASE_CHARS = ('a'..'z').toList()
private val UPPERCASE_CHARS = ('A'..'Z').toList()
private val DIGIT_CHARS = ('0'..'9').toList()
private val ALL_CHARS = buildList {
  addAll(LOWERCASE_CHARS)
  addAll(UPPERCASE_CHARS)
  addAll(DIGIT_CHARS)
}

private val USERNAME_REGEX = Regex("^[a-z0-9]{3,20}$")
private val PASSWORD_REGEX = Regex("^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d).{8,40}$")

internal object UserValidationRules {
  const val USERNAME_MIN = 3
  const val USERNAME_MAX = 20
  const val PASSWORD_MIN = 8
  const val PASSWORD_MAX = 40
}

private val secureRandom = SecureRandom().asKotlinRandom()

internal fun generateSecurePassword(length: Int = 16): String {
  require(length >= 3) { "Password length must be at least 3 characters" }
  return buildList(length) {
    add(LOWERCASE_CHARS.random(secureRandom))
    add(UPPERCASE_CHARS.random(secureRandom))
    add(DIGIT_CHARS.random(secureRandom))
    repeat(length - 3) {
      add(ALL_CHARS.random(secureRandom))
    }
  }.shuffled(secureRandom).joinToString("")
}

internal fun String.isValidUsername(): Boolean = USERNAME_REGEX.matches(this)

internal fun String.isValidPassword(): Boolean = PASSWORD_REGEX.matches(this)

internal fun generateActivationToken(): String {
  val bytes = ByteArray(32)
  secureRandom.nextBytes(bytes)
  return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}

internal fun hashActivationToken(rawToken: String): String {
  val digest = MessageDigest.getInstance("SHA-256")
  val hash = digest.digest(rawToken.trim().toByteArray(StandardCharsets.UTF_8))
  return hash.joinToString("") { "%02x".format(it) }
}
