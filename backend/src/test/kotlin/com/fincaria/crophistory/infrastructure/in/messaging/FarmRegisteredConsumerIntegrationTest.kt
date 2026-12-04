package com.fincaria.crophistory.infrastructure.`in`.messaging

import com.fincaria.PostgreSQLTestContainer
import org.apache.kafka.clients.producer.KafkaProducer
import org.apache.kafka.clients.producer.ProducerConfig
import org.apache.kafka.clients.producer.ProducerRecord
import org.apache.kafka.common.serialization.StringSerializer
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.jdbc.core.JdbcTemplate
import org.testcontainers.kafka.KafkaContainer
import org.testcontainers.utility.DockerImageName
import java.time.Duration
import java.util.Properties
import java.util.UUID

/**
 * Verifies the crop-history consumer against a real Kafka broker: a
 * FarmRegistered event published to the topic results in an empty production
 * log for that farm, and redelivering the same event never creates a second
 * one (the idempotent-consumer guarantee the at-least-once relay relies on).
 *
 * The consumer is enabled only for this test (inline property); the broker is a
 * Testcontainers Kafka wired via @ServiceConnection. The relay is enabled too —
 * not to exercise it, but because it owns the topic provisioning
 * (OutboxKafkaConfig), and the broker does not auto-create topics; its outbox
 * poll is a harmless no-op against the empty table. This keeps the consumer
 * test from silently depending on broker-side topic auto-creation.
 */
@SpringBootTest(
    properties = [
        "fincaria.crophistory.consumer.enabled=true",
        "fincaria.outbox.relay.enabled=true",
    ],
)
class FarmRegisteredConsumerIntegrationTest(
    @Autowired private val jdbcTemplate: JdbcTemplate,
) : PostgreSQLTestContainer() {
    @Test
    fun `a FarmRegistered event initializes an empty production log for the farm`() {
        val farmId = UUID.randomUUID().toString()
        val userId = UUID.randomUUID().toString()

        newProducer().use { producer ->
            producer.send(farmRegisteredRecord(key = farmId, farmId = farmId, userId = userId)).get()
        }

        await().atMost(Duration.ofSeconds(20)).untilAsserted {
            assertThat(productionLogUserId(farmId)).isEqualTo(userId)
        }

        jdbcTemplate.update("DELETE FROM production_logs WHERE farm_id = ?", UUID.fromString(farmId))
    }

    @Test
    fun `redelivering the same event does not create a duplicate production log`() {
        val farmId = UUID.randomUUID().toString()
        val userId = UUID.randomUUID().toString()
        // A sentinel event keyed the same as the duplicates lands on the same
        // partition and is processed strictly after them: once its log appears,
        // both duplicates have already been consumed, so the duplicate-count
        // assertion can't pass merely because the second copy is still in
        // flight. Its payload farm id differs from the Kafka key on purpose —
        // the key only controls partitioning/ordering, not the row written.
        val sentinelFarmId = UUID.randomUUID().toString()

        newProducer().use { producer ->
            producer.send(farmRegisteredRecord(key = farmId, farmId = farmId, userId = userId)).get()
            producer.send(farmRegisteredRecord(key = farmId, farmId = farmId, userId = userId)).get()
            producer.send(farmRegisteredRecord(key = farmId, farmId = sentinelFarmId, userId = userId)).get()
        }

        await().atMost(Duration.ofSeconds(20)).untilAsserted {
            assertThat(productionLogUserId(sentinelFarmId)).isEqualTo(userId)
        }

        assertThat(productionLogCount(farmId)).isEqualTo(1)

        jdbcTemplate.update(
            "DELETE FROM production_logs WHERE farm_id IN (?, ?)",
            UUID.fromString(farmId),
            UUID.fromString(sentinelFarmId),
        )
    }

    private fun productionLogUserId(farmId: String): String? =
        jdbcTemplate
            .query(
                "SELECT user_id FROM production_logs WHERE farm_id = ?",
                { rs, _ -> rs.getString("user_id") },
                UUID.fromString(farmId),
            ).firstOrNull()

    private fun productionLogCount(farmId: String): Int =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM production_logs WHERE farm_id = ?",
            Int::class.java,
            UUID.fromString(farmId),
        )!!

    private fun farmRegisteredRecord(
        key: String,
        farmId: String,
        userId: String,
    ): ProducerRecord<String, String> {
        // Carries the full published contract, including fields this consumer
        // ignores (cadastralReference, cropTypes), so the test also exercises
        // the unknown-property tolerance of FarmRegisteredMessage.
        val payload =
            """
            {"farmId":"$farmId","userId":"$userId","cadastralReference":"7837301VG8173B0001TT","cropTypes":["OLIVE"]}
            """.trimIndent()
        val record = ProducerRecord(TOPIC, key, payload)
        record.headers().add("event-type", "FarmRegistered".toByteArray())
        return record
    }

    private fun newProducer(): KafkaProducer<String, String> {
        val props = Properties()
        props[ProducerConfig.BOOTSTRAP_SERVERS_CONFIG] = kafka.bootstrapServers
        props[ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG] = StringSerializer::class.java
        props[ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG] = StringSerializer::class.java
        return KafkaProducer(props)
    }

    private companion object {
        const val TOPIC = "farm-events"

        @JvmStatic
        @ServiceConnection
        val kafka: KafkaContainer = KafkaContainer(DockerImageName.parse("apache/kafka:4.4.0"))

        init {
            kafka.start()
        }
    }
}
