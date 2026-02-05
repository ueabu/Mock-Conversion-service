package com.example.conversion.config;

import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;

import java.util.HashMap;
import java.util.Map;

@Configuration
public class KafkaProducerConfig {

    @Value("${spring.kafka.bootstrap-servers}")
    private String bootstrapServers;

    @Bean
    public ProducerFactory<String, String> producerFactory() {
        Map<String, Object> configProps = new HashMap<>();
        configProps.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        configProps.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        configProps.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);

        // CRITICAL RELIABILITY ISSUE: acks=1 means only leader acknowledgment
        // Should be "all" or "-1" for proper durability
        // With acks=1, data can be lost if leader fails before replication
        configProps.put(ProducerConfig.ACKS_CONFIG, "1");

        // ISSUE: No idempotence enabled
        // Without idempotence, network retries can cause duplicate messages
        configProps.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, false);

        // ISSUE: retries set but without idempotence can cause duplicates
        // Also, max.in.flight.requests.per.connection > 1 without idempotence
        // can cause message reordering
        configProps.put(ProducerConfig.RETRIES_CONFIG, 3);

        // ISSUE: Default is 5, which with retries and no idempotence
        // can cause message reordering on retry
        configProps.put(ProducerConfig.MAX_IN_FLIGHT_REQUESTS_PER_CONNECTION, 5);

        // ISSUE: Very short timeout - may cause unnecessary retries
        configProps.put(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, 5000);

        // ISSUE: Batching and linger settings not optimized
        // Using defaults which may not be suitable for low-latency requirements
        configProps.put(ProducerConfig.LINGER_MS_CONFIG, 0);
        configProps.put(ProducerConfig.BATCH_SIZE_CONFIG, 16384);

        // ISSUE: No compression enabled - waste of network bandwidth
        // Should enable compression for better throughput
        // configProps.put(ProducerConfig.COMPRESSION_TYPE_CONFIG, "snappy");

        // ISSUE: Buffer memory might be too small for high throughput
        configProps.put(ProducerConfig.BUFFER_MEMORY_CONFIG, 33554432L); // 32MB

        return new DefaultKafkaProducerFactory<>(configProps);
    }

    @Bean
    public KafkaTemplate<String, String> kafkaTemplate() {
        return new KafkaTemplate<>(producerFactory());
    }
}
