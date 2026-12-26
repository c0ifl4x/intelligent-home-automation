package pl.miloszgilga.iha.relay.server

internal inline fun <T : Any, E : Throwable> T?.orThrow(exception: () -> E): T = this ?: throw exception()
