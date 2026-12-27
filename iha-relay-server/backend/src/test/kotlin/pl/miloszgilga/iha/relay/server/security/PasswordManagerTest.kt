package pl.miloszgilga.iha.relay.server.security

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import pl.miloszgilga.iha.relay.server.db.core.repository.InMemoryUserRepository
import pl.miloszgilga.iha.relay.server.db.core.repository.UserDetails
import pl.miloszgilga.iha.relay.server.db.core.repository.seedUser
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermission

class PasswordManagerTest {
  @TempDir
  lateinit var tempDir: Path

  @Test
  fun `init creates credentials file with 600 permissions when persistCredentials is true`() {
    // given
    val repo = InMemoryUserRepository()
    val file = tempDir.resolve("secrets/initial-admin-password.txt")
    var generated: Pair<String, String>? = null
    val manager = PasswordManager(
      userRepository = repo,
      persistCredentials = true,
      credentialsFile = file,
      onPasswordGenerated = { user, pass -> generated = user to pass },
    )
    // when
    manager.init()

    // then
    Files.exists(file) shouldBe true
    val content = Files.readString(file)
    content shouldContain "username=admin"
    content shouldContain "password=${generated?.second}"
    manager.verify("admin", generated!!.second) shouldBe true

    runCatching {
      Files.getPosixFilePermissions(file) shouldBe setOf(
        PosixFilePermission.OWNER_READ,
        PosixFilePermission.OWNER_WRITE,
      )
    }
  }

  @Test
  fun `init does not create credentials file when persistCredentials is false`() {
    // given
    val repo = InMemoryUserRepository()
    val file = tempDir.resolve("initial-admin-password.txt")
    var generated = false
    val manager = PasswordManager(
      userRepository = repo,
      persistCredentials = false,
      credentialsFile = file,
      onPasswordGenerated = { _, _ -> generated = true },
    )
    // when
    manager.init()

    // then
    generated shouldBe true
    Files.exists(file) shouldBe false
  }

  @Test
  fun `onPasswordChanged deletes file only for admin user`() {
    // given
    val repo = InMemoryUserRepository()
    repo.seedUser(
      details = UserDetails(
        id = 2L,
        username = "operator",
        isActive = true,
        permissionsMask = 0L,
        isSystemAccount = false,
      ),
      rawPassword = "OperatorPassword123",
      hasDefaultPassword = false,
    )
    val file = tempDir.resolve("initial-admin-password.txt")
    val manager = PasswordManager(
      userRepository = repo,
      persistCredentials = true,
      credentialsFile = file,
    )
    manager.init()
    Files.exists(file) shouldBe true

    // when - non-admin changes password
    manager.onPasswordChanged("operator")

    // then - file remains
    Files.exists(file) shouldBe true

    // when - admin changes password
    manager.onPasswordChanged("admin")

    // then - file is removed
    Files.exists(file) shouldBe false
  }

  @Test
  fun `init removes stale credentials file when admin no longer uses default password`() {
    // given
    val repo = InMemoryUserRepository()
    repo.seedUser(
      details = UserDetails(
        id = 1L,
        username = "admin",
        isActive = true,
        permissionsMask = Permission.ADMIN.bit,
        isSystemAccount = true,
      ),
      rawPassword = "CustomAdminPassword123",
      hasDefaultPassword = false,
    )
    val file = tempDir.resolve("initial-admin-password.txt")
    Files.writeString(file, "username=admin\npassword=stale\n")

    val manager = PasswordManager(
      userRepository = repo,
      persistCredentials = true,
      credentialsFile = file,
    )
    // when
    manager.init()

    // then
    Files.exists(file) shouldBe false
  }
}
