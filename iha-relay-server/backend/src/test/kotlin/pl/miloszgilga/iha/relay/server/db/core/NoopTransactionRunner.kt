package pl.miloszgilga.iha.relay.server.db.core

internal class NoopTransactionRunner(
  private val shouldFail: () -> Throwable? = { null },
) : TransactionRunner {
  var invocations: Int = 0
    private set

  override fun <T> inTransaction(block: () -> T): T {
    invocations++
    shouldFail()?.let { throw it }
    return block()
  }
}
