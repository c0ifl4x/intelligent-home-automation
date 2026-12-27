package pl.miloszgilga.iha.relay.server.db.core

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import pl.miloszgilga.iha.relay.server.db.core.repository.ActivationTokenPurpose
import pl.miloszgilga.iha.relay.server.db.core.repository.ActivationTokenRepository
import pl.miloszgilga.iha.relay.server.db.core.repository.JdbiActivationTokenRepository
import pl.miloszgilga.iha.relay.server.db.core.repository.JdbiSessionRepository
import pl.miloszgilga.iha.relay.server.db.core.repository.JdbiUserRepository
import pl.miloszgilga.iha.relay.server.db.core.repository.SessionRepository
import pl.miloszgilga.iha.relay.server.db.core.repository.UserRepository
import pl.miloszgilga.iha.relay.server.security.PasswordManager
import pl.miloszgilga.iha.relay.server.security.Permission
import pl.miloszgilga.iha.relay.server.security.PermissionManager
import pl.miloszgilga.iha.relay.server.security.SessionAuthenticator
import pl.miloszgilga.iha.relay.server.security.TestPermission
import pl.miloszgilga.iha.relay.server.security.generateActivationToken
import pl.miloszgilga.iha.relay.server.security.hashActivationToken
import pl.miloszgilga.iha.relay.server.security.hashPassword
import pl.miloszgilga.iha.relay.server.security.permissionManagerOf
import pl.miloszgilga.iha.relay.server.service.AuthServiceImpl
import pl.miloszgilga.iha.relay.server.service.UserServiceImpl
import java.nio.file.Path
import java.time.Instant

internal class TransactionRollbackIntegrationTest {
  private val permissionManager = permissionManagerOf<TestPermission>()

  @TempDir
  lateinit var tempDir: Path

  private lateinit var pool: SQLiteConnectionPool
  private lateinit var userRepository: UserRepository
  private lateinit var sessionRepository: SessionRepository
  private lateinit var activationTokenRepository: ActivationTokenRepository
  private lateinit var passwordManager: PasswordManager

  @BeforeEach
  fun setUp() {
    val dbFile = tempDir.resolve("tx-test.db").toString()
    pool = SQLiteConnectionPool(
      dbPath = dbFile,
      migrationLocation = "classpath:db/migration/core",
      readPoolSize = 2,
    ).apply { init() }

    userRepository = JdbiUserRepository(pool)
    sessionRepository = JdbiSessionRepository(pool)
    activationTokenRepository = JdbiActivationTokenRepository(pool)
    passwordManager = PasswordManager(
      userRepository = userRepository,
      persistCredentials = false,
      credentialsFile = tempDir.resolve("initial-admin-password.txt"),
    )
  }

  @AfterEach
  fun tearDown() {
    pool.close()
  }

  @Test
  fun `inTransaction rolls back all repositories when runtime exception is thrown`() {
    // given
    val now = Instant.now()
    // when
    shouldThrow<IllegalStateException> {
      pool.inTransaction {
        userRepository.createUser(
          username = "txuser",
          hashedDefaultPassword = "InitialPass123".hashPassword(),
          isActive = true,
          permissionsMask = Permission.ENV_STATUS_READ.bit,
          isSystemAccount = false,
        ) shouldBe true

        val createdId = userRepository.getUserId("txuser").shouldNotBeNull()
        activationTokenRepository.createToken(
          userId = createdId,
          tokenHash = hashActivationToken("raw-tx-token"),
          purpose = ActivationTokenPurpose.CREATE_ACCOUNT,
          expiresAtUtc = now.plusSeconds(3600).toEpochMilli(),
          createdAtUtc = now.toEpochMilli(),
        ) shouldBe true

        throw IllegalStateException("Simulated failure mid-transaction")
      }
    }
    // then - both user and token were rolled back
    userRepository.getUserDetails("txuser") shouldBe null
    activationTokenRepository.findValidToken(
      tokenHash = hashActivationToken("raw-tx-token"),
      nowEpochMilli = now.toEpochMilli(),
    ) shouldBe null
    TransactionContext.current() shouldBe null
  }

  @Test
  fun `inTransaction rolls back on SQLite constraint violation inside JdbiRepository`() {
    // given - seed first user
    userRepository.createUser(
      username = "existing",
      hashedDefaultPassword = "InitialPass123".hashPassword(),
      isActive = true,
      permissionsMask = Permission.ENV_STATUS_READ.bit,
      isSystemAccount = false,
    ) shouldBe true

    // when - first insert succeeds, second violates UNIQUE(username)
    shouldThrow<Exception> {
      pool.inTransaction {
        userRepository.createUser(
          username = "second_user",
          hashedDefaultPassword = "InitialPass123".hashPassword(),
          isActive = true,
          permissionsMask = Permission.ENV_STATUS_READ.bit,
          isSystemAccount = false,
        ) shouldBe true

        // duplicate username triggers SQLite UNIQUE constraint -> rethrown inside tx -> rollback
        userRepository.createUser(
          username = "existing",
          hashedDefaultPassword = "InitialPass123".hashPassword(),
          isActive = true,
          permissionsMask = Permission.ENV_STATUS_READ.bit,
          isSystemAccount = false,
        )
      }
    }
    // then - second_user was also rolled back
    userRepository.getUserDetails("second_user") shouldBe null
  }

  @Test
  fun `activateAccount rolls back token consumption and password change if session creation fails`() {
    // given
    val now = Instant.now()
    val rawToken = generateActivationToken()
    val tokenHash = hashActivationToken(rawToken)

    userRepository.createUser(
      username = "invitee",
      hashedDefaultPassword = "!pending-activation:test",
      isActive = true,
      permissionsMask = Permission.ENV_STATUS_READ.bit,
      isSystemAccount = false,
    ) shouldBe true
    val userId = userRepository.getUserId("invitee").shouldNotBeNull()

    activationTokenRepository.createToken(
      userId = userId,
      tokenHash = tokenHash,
      purpose = ActivationTokenPurpose.CREATE_ACCOUNT,
      expiresAtUtc = now.plusSeconds(3600).toEpochMilli(),
      createdAtUtc = now.toEpochMilli(),
    ) shouldBe true

    val failingSessionRepo = object : SessionRepository by sessionRepository {
      override fun createSession(
        sessionId: String,
        userId: Long,
        createdAt: Instant,
        expiresAt: Instant,
        userAgent: String?,
      ): Boolean = false
    }
    val authService = AuthServiceImpl(
      passwordManager = passwordManager,
      permissionMatcher = permissionManager,
      userRepository = userRepository,
      sessionRepository = failingSessionRepo,
      activationTokenRepository = activationTokenRepository,
      authenticator = SessionAuthenticator(sessionRepository, permissionManager),
      transactionRunner = pool,
    )
    // when
    shouldThrow<RuntimeException> {
      authService.activateAccount(
        token = rawToken,
        newPassword = "NewStrongPassword123",
        repeatNewPassword = "NewStrongPassword123",
        sessionTtlSeconds = 3600L,
      )
    }
    // then - token is still unconsumed and user still has default password
    activationTokenRepository.findValidToken(tokenHash, Instant.now().toEpochMilli()).shouldNotBeNull()
    userRepository.userHasDefaultPassword("invitee") shouldBe true
    sessionRepository.getActiveSessionsByUserId(userId).shouldBeEmpty()
  }

  @Test
  fun `createUser rolls back user creation when activation token persistence fails`() {
    // given
    val failingTokenRepo = object : ActivationTokenRepository by activationTokenRepository {
      override fun createToken(
        userId: Long,
        tokenHash: String,
        purpose: ActivationTokenPurpose,
        expiresAtUtc: Long,
        createdAtUtc: Long,
      ): Boolean = false
    }
    val userService = UserServiceImpl(
      userRepository = userRepository,
      activationTokenRepository = failingTokenRepo,
      permissionManager = PermissionManager(Permission.entries),
      transactionRunner = pool,
    )
    // when
    shouldThrow<RuntimeException> {
      userService.createUser(
        username = "orphan_candidate",
        isActive = true,
        privileges = listOf(Permission.ENV_STATUS_READ.name),
      )
    }
    // then - user row was rolled back
    userRepository.getUserDetails("orphan_candidate") shouldBe null
  }
}
