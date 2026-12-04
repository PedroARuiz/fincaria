package com.fincaria.crophistory.infrastructure.`in`.messaging

import com.fasterxml.jackson.annotation.JsonIgnoreProperties

/**
 * Inbound representation of the FarmRegistered event payload (ADR-0008),
 * deliberately separate from the farms context's domain and from the producer's
 * own payload class: this adapter owns the contract it reads, so the two
 * contexts stay decoupled and this one can later live in its own service.
 *
 * Only the fields this consumer actually needs are declared. Unknown
 * properties are ignored so an additive change to the contract (a new optional
 * field) never breaks this consumer — the forward-compatibility half of the
 * versioning rule in ADR-0008.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
data class FarmRegisteredMessage(
    val farmId: String,
    val userId: String,
)
