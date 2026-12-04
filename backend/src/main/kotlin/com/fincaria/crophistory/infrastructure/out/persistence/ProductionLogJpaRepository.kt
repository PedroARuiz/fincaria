package com.fincaria.crophistory.infrastructure.out.persistence

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.Instant
import java.util.UUID

interface ProductionLogJpaRepository : JpaRepository<ProductionLogJpaEntity, UUID> {
    /**
     * Idempotent insert: creates the log for a farm, or does nothing if one is
     * already there. Done as a single `ON CONFLICT DO NOTHING` statement rather
     * than a read-then-save so two concurrent consumers can't both pass an
     * existence check and then collide on insert — the database resolves the
     * race atomically. Returns the number of rows inserted (1 or 0).
     */
    @Modifying
    @Query(
        value =
            "INSERT INTO production_logs (farm_id, user_id, initialized_at) " +
                "VALUES (:farmId, :userId, :initializedAt) ON CONFLICT (farm_id) DO NOTHING",
        nativeQuery = true,
    )
    fun insertIfAbsent(
        @Param("farmId") farmId: UUID,
        @Param("userId") userId: UUID,
        @Param("initializedAt") initializedAt: Instant,
    ): Int
}
