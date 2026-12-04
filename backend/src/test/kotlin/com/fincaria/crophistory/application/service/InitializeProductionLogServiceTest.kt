package com.fincaria.crophistory.application.service

import com.fincaria.crophistory.application.port.`in`.InitializeProductionLogCommand
import com.fincaria.crophistory.application.port.out.ProductionLogRepository
import com.fincaria.crophistory.domain.ProductionLog
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.util.UUID

class InitializeProductionLogServiceTest {
    private val productionLogRepository: ProductionLogRepository = mockk()
    private val service = InitializeProductionLogService(productionLogRepository)

    private val command =
        InitializeProductionLogCommand(
            farmId = UUID.randomUUID().toString(),
            userId = UUID.randomUUID().toString(),
        )

    @Test
    fun `initializing a production log forwards the farm and user to the repository`() {
        val saved = slot<ProductionLog>()
        every { productionLogRepository.initializeIfAbsent(capture(saved)) } returns true

        service(command)

        assertEquals(command.farmId, saved.captured.farmId)
        assertEquals(command.userId, saved.captured.userId)
    }

    @Test
    fun `a redelivered event that finds the log already present is a no-op, not an error`() {
        every { productionLogRepository.initializeIfAbsent(any()) } returns false

        // Must not throw: an already-existing log is the expected outcome under
        // at-least-once delivery, so the event can be acknowledged normally.
        service(command)

        verify(exactly = 1) { productionLogRepository.initializeIfAbsent(any()) }
    }
}
