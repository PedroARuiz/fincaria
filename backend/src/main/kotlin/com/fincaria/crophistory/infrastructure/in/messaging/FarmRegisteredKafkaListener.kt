package com.fincaria.crophistory.infrastructure.`in`.messaging

import com.fincaria.crophistory.application.port.`in`.InitializeProductionLogCommand
import com.fincaria.crophistory.application.port.`in`.InitializeProductionLogUseCase
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.kafka.annotation.KafkaListener
import org.springframework.kafka.support.KafkaHeaders
import org.springframework.messaging.handler.annotation.Header
import org.springframework.messaging.handler.annotation.Payload
import org.springframework.stereotype.Component
import tools.jackson.databind.ObjectMapper

/**
 * Inbound adapter: consumes farm events off the broker and drives the
 * crop-history use case. It is the crophistory counterpart to the farms
 * outbox relay — the two contexts never call each other directly, they only
 * meet on the `farm-events` topic.
 *
 * Gated by the same style of flag as the relay so plain context tests (the
 * `test` profile) neither start a consumer nor need a broker; the consumer's
 * own integration test re-enables it and provides a Kafka container.
 */
@Component
@ConditionalOnProperty(
    name = ["fincaria.crophistory.consumer.enabled"],
    havingValue = "true",
    matchIfMissing = true,
)
class FarmRegisteredKafkaListener(
    private val initializeProductionLog: InitializeProductionLogUseCase,
    private val objectMapper: ObjectMapper,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @KafkaListener(
        topics = ["\${fincaria.outbox.relay.topic}"],
        groupId = "\${fincaria.crophistory.consumer.group-id}",
    )
    fun onFarmEvent(
        @Payload payload: String,
        @Header(EVENT_TYPE_HEADER) eventType: String,
        @Header(KafkaHeaders.RECEIVED_KEY) key: String,
    ) {
        // The topic is shaped to carry any farm event; react only to the ones
        // this context understands and let the rest pass. New event types are
        // then additive, never a deserialization failure here.
        if (eventType != FARM_REGISTERED) {
            log.debug("Ignoring farm event of type {} (key {})", eventType, key)
            return
        }

        val message = objectMapper.readValue(payload, FarmRegisteredMessage::class.java)
        initializeProductionLog(
            InitializeProductionLogCommand(
                farmId = message.farmId,
                userId = message.userId,
            ),
        )
    }

    private companion object {
        const val EVENT_TYPE_HEADER = "event-type"
        const val FARM_REGISTERED = "FarmRegistered"
    }
}
