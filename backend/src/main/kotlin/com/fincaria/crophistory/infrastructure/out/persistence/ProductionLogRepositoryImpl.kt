package com.fincaria.crophistory.infrastructure.out.persistence

import com.fincaria.crophistory.application.port.out.ProductionLogRepository
import com.fincaria.crophistory.domain.ProductionLog
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Repository
class ProductionLogRepositoryImpl(
    private val productionLogJpaRepository: ProductionLogJpaRepository,
) : ProductionLogRepository {
    // @Modifying queries must run inside a transaction; the consumer's call
    // path has none of its own, so the adapter opens one here.
    @Transactional
    override fun initializeIfAbsent(productionLog: ProductionLog): Boolean =
        productionLogJpaRepository.insertIfAbsent(
            farmId = UUID.fromString(productionLog.farmId),
            userId = UUID.fromString(productionLog.userId),
            initializedAt = productionLog.initializedAt,
        ) == 1
}
