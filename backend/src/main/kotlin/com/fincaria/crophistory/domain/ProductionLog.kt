package com.fincaria.crophistory.domain

import java.time.Instant

/**
 * A farm's production log in the crop-history context. It is created empty when
 * the farm is registered and will later accumulate crop/production entries.
 *
 * Identified by [farmId]: there is exactly one log per farm, which is also what
 * makes initialization idempotent against the at-least-once event delivery.
 * [userId] is carried from the event so the log knows its owner without having
 * to call back into the farms context.
 */
data class ProductionLog(
    val farmId: String,
    val userId: String,
    val initializedAt: Instant,
)
