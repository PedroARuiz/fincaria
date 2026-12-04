package com.fincaria.crophistory.application.port.`in`

/**
 * Command to initialize the empty production log for a freshly registered farm.
 * Built from the FarmRegistered event by the inbound messaging adapter, so the
 * use case stays unaware of Kafka or the wire format.
 */
data class InitializeProductionLogCommand(
    val farmId: String,
    val userId: String,
)

interface InitializeProductionLogUseCase {
    operator fun invoke(command: InitializeProductionLogCommand)
}
