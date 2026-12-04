package com.fincaria.crophistory.application.service

import com.fincaria.crophistory.application.port.`in`.InitializeProductionLogCommand
import com.fincaria.crophistory.application.port.`in`.InitializeProductionLogUseCase
import com.fincaria.crophistory.application.port.out.ProductionLogRepository
import com.fincaria.crophistory.domain.ProductionLog
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.Instant

@Service
class InitializeProductionLogService(
    private val productionLogRepository: ProductionLogRepository,
) : InitializeProductionLogUseCase {
    private val log = LoggerFactory.getLogger(javaClass)

    override fun invoke(command: InitializeProductionLogCommand) {
        val created =
            productionLogRepository.initializeIfAbsent(
                ProductionLog(
                    farmId = command.farmId,
                    userId = command.userId,
                    // Stamped at consume time: initializedAt is when this log came
                    // into being, not a field carried by the event contract.
                    initializedAt = Instant.now(),
                ),
            )
        if (created) {
            log.info("Initialized production log for farm {}", command.farmId)
        } else {
            // Expected under at-least-once delivery, not an error: the event was
            // redelivered (or raced with another consumer) after the log already
            // existed.
            log.debug("Production log for farm {} already existed; skipped", command.farmId)
        }
    }
}
