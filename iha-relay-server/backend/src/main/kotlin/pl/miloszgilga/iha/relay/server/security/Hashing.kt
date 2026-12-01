package pl.miloszgilga.iha.relay.server.security

import de.mkammerer.argon2.Argon2Factory

private const val DEFAULT_ITERATIONS = 2
private const val DEFAULT_MEMORY_KIB = 19_456 // 19 MiB (by OWASP recommendation)
private const val DEFAULT_PARALLELISM = 1

private val argon2 = Argon2Factory.create(Argon2Factory.Argon2Types.ARGON2id)

internal fun String.hashPassword(
  iterations: Int = DEFAULT_ITERATIONS,
  memoryKiB: Int = DEFAULT_MEMORY_KIB,
  parallelism: Int = DEFAULT_PARALLELISM,
): String {
  val chars = toCharArray()
  return try {
    argon2.hash(iterations, memoryKiB, parallelism, chars)
  } finally {
    argon2.wipeArray(chars)
  }
}

internal fun String.verifyPasswordHash(hash: String): Boolean {
  val chars = toCharArray()
  return try {
    argon2.verify(hash, chars)
  } finally {
    argon2.wipeArray(chars)
  }
}
