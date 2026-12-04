package com.fincaria.crophistory.infrastructure.out.persistence

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant
import java.util.UUID

@Entity
@Table(name = "production_logs")
class ProductionLogJpaEntity(
    @Id
    @Column(name = "farm_id")
    var farmId: UUID,
    @Column(name = "user_id", nullable = false)
    var userId: UUID,
    @Column(name = "initialized_at", nullable = false)
    var initializedAt: Instant,
)
