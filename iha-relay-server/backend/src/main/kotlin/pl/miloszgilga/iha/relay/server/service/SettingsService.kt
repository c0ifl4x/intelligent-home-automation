package pl.miloszgilga.iha.relay.server.service

import pl.miloszgilga.iha.relay.server.db.core.repository.UserRepository

internal data class AccountSettings(
  val omitDefaultPasswordCheck: Boolean,
)

// TODO: add some system settings
internal class SystemSettings

internal interface SettingsService {
  fun getAccountSettings(userId: Long, username: String): AccountSettings

  fun updateAccountSettings(userId: Long, omitDefaultPasswordCheck: Boolean): Boolean

  fun getSystemSettings(): SystemSettings

  fun updateSystemSettings(userId: Long)
}

internal class SettingsServiceImpl(private val userRepository: UserRepository) : SettingsService {
  override fun getAccountSettings(userId: Long, username: String): AccountSettings {
    val omitDefaultPasswordCheck = userRepository.getDoNotCheckPassword(userId)
    return AccountSettings(omitDefaultPasswordCheck = omitDefaultPasswordCheck)
  }

  override fun updateAccountSettings(userId: Long, omitDefaultPasswordCheck: Boolean): Boolean {
    return userRepository.setDoNotCheckPassword(
      userId = userId,
      doNotCheckPassword = omitDefaultPasswordCheck,
    )
  }

  override fun getSystemSettings(): SystemSettings {
    // TODO: add some system settings
    return SystemSettings()
  }

  override fun updateSystemSettings(userId: Long) {
    // TODO: add some system settings
  }
}
