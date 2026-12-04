package com.fincaria.crophistory.application.port.out

import com.fincaria.crophistory.domain.ProductionLog

/**
 * Outbound port for persisting production logs.
 */
interface ProductionLogRepository {
    /**
     * Stores the log only if none exists yet for its farm, and reports whether
     * a row was actually created. The no-op-on-conflict behaviour is what makes
     * the consumer idempotent: redelivering the same FarmRegistered event finds
     * the log already there and changes nothing.
     */
    fun initializeIfAbsent(productionLog: ProductionLog): Boolean
}
