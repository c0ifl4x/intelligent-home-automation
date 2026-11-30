package pl.miloszgilga.iha.relay.server.mqtt

import io.github.oshai.kotlinlogging.KotlinLogging
import io.moquette.broker.security.IAuthenticator
import java.security.MessageDigest

private val log = KotlinLogging.logger {}

internal abstract class MqttAuthenticator : IAuthenticator {
  final override fun checkValid(clientId: String?, username: String?, password: ByteArray?): Boolean {
    val user = username ?: run {
      log.warn { "Rejected connection for client '$clientId': missing username" }
      return false
    }
    val pass = password ?: run {
      log.warn { "Rejected connection for client '$clientId': missing password" }
      return false
    }
    val success = authenticate(user, pass)
    pass.fill(0)
    if (success) {
      log.debug { "Authentication successful for client '$clientId'" }
    }
    return success
  }

  abstract fun authenticate(username: String, password: ByteArray): Boolean
}

internal class MqttUserPassAuthenticator(
  private val username: String,
  private val password: ByteArray,
) : MqttAuthenticator() {
  constructor(username: String, password: CharArray) : this(
    username,
    password.concatToString().toByteArray(Charsets.UTF_8)
  )

  override fun authenticate(username: String, password: ByteArray): Boolean =
    this.username == username && MessageDigest.isEqual(this.password, password)
}

internal class MqttDeviceAuthenticator : MqttAuthenticator() {
  override fun authenticate(username: String, password: ByteArray): Boolean {
    // TODO: inject HVAC custom authenticator
    return true
  }
}
