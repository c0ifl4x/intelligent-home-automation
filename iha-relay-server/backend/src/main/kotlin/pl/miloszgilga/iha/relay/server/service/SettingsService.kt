package pl.miloszgilga.iha.relay.server.service

import pl.miloszgilga.iha.relay.server.db.core.repository.UserRepository
import pl.miloszgilga.iha.relay.server.http.route.AccountSettingsDto
import pl.miloszgilga.iha.relay.server.http.route.SystemSettingsDto
import pl.miloszgilga.iha.relay.server.http.route.UpdateAccountSettingsRequest
import pl.miloszgilga.iha.relay.server.http.route.UpdateSystemSettingsRequest

internal interface SettingsService {
  fun getAccountSettings(userId: Long, username: String): AccountSettingsDto

  fun updateAccountSettings(userId: Long, request: UpdateAccountSettingsRequest): Boolean

  fun getSystemSettings(): SystemSettingsDto

  fun updateSystemSettings(userId: Long, request: UpdateSystemSettingsRequest)
}

internal class SettingsServiceImpl(private val userRepository: UserRepository) : SettingsService {
  override fun getAccountSettings(userId: Long, username: String): AccountSettingsDto {
    val omitDefaultPasswordCheck = userRepository.getDoNotCheckPassword(userId)
    return AccountSettingsDto(omitDefaultPasswordCheck = omitDefaultPasswordCheck)
  }

  override fun updateAccountSettings(userId: Long, request: UpdateAccountSettingsRequest): Boolean {
    return userRepository.setDoNotCheckPassword(
      userId = userId,
      doNotCheckPassword = request.omitDefaultPasswordCheck,
    )
  }

  override fun getSystemSettings(): SystemSettingsDto {
    // TODO: add some system settings
    return SystemSettingsDto()
  }

  override fun updateSystemSettings(userId: Long, request: UpdateSystemSettingsRequest) {
    // TODO: add some system settings
  }
}
