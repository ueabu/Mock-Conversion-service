package com.example.conversion.service;

import com.example.conversion.model.ConversionEvent;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Service;

import java.util.concurrent.CompletableFuture;

@Service
@RequiredArgsConstructor
@Slf4j
public class KafkaProducerService {

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;

    private static final String TOPIC = "conversion-events";

    /**
     * RELIABILITY ISSUES in this method:
     * 1. Using fire-and-forget pattern without waiting for acknowledgment
     * 2. Circuit breaker might trip but Kafka producer settings don't align
     * 3. Improper error handling could lead to data loss
     */
    @CircuitBreaker(name = "kafka", fallbackMethod = "publishFallback")
    @Retry(name = "kafka")
    public void publishConversionEvent(ConversionEvent event) {
        try {
            String eventJson = objectMapper.writeValueAsString(event);

            // PRIVACY ISSUE: Logging the entire event which may contain sensitive data
            log.info("Publishing conversion event to Kafka: {}", eventJson);

            // RELIABILITY ISSUE: Fire-and-forget pattern
            // Not waiting for the future to complete, so we don't know if send succeeded
            CompletableFuture<SendResult<String, String>> future =
                    kafkaTemplate.send(TOPIC, event.getConversionId(), eventJson);

            // ISSUE: Adding callback but not blocking on result
            // If this method returns quickly, caller thinks it succeeded even if it fails later
            future.whenComplete((result, ex) -> {
                if (ex != null) {
                    // ISSUE: Just logging the error, not propagating it
                    // Retry and circuit breaker won't trigger because exception is swallowed
                    log.error("Failed to send message to Kafka: {}", ex.getMessage());
                } else {
                    log.debug("Message sent successfully: offset={}",
                            result.getRecordMetadata().offset());
                }
            });

            // ISSUE: Method returns immediately, doesn't wait for Kafka acknowledgment
            // Caller proceeds thinking message was sent successfully

        } catch (JsonProcessingException e) {
            // ISSUE: JSON serialization error won't trigger retry/circuit breaker
            log.error("Failed to serialize conversion event", e);
            // Should throw exception to trigger retry mechanism
        }
    }

    /**
     * ISSUE: Fallback doesn't preserve the message anywhere (no DLQ, no persistent store)
     * Data loss when circuit is open
     */
    private void publishFallback(ConversionEvent event, Exception e) {
        // PRIVACY ISSUE: Logging potentially sensitive event data in error scenario
        log.error("Circuit breaker open or max retries exceeded. Failed to publish event: {} - Error: {}",
                event, e.getMessage());

        // ISSUE: No compensation logic - message is lost
        // Should write to DLQ, database, or file for later reprocessing
    }

    /**
     * Mock method to simulate external service call (e.g., exchange rate service)
     * Intentionally unreliable for testing circuit breaker
     */
    @CircuitBreaker(name = "exchangeRate", fallbackMethod = "getExchangeRateFallback")
    @Retry(name = "exchangeRate")
    public double getExchangeRate(String sourceCurrency, String targetCurrency) {
        log.info("Fetching exchange rate for {} to {}", sourceCurrency, targetCurrency);

        // Mock: Simulate random failures to trigger circuit breaker
        if (Math.random() < 0.3) {
            throw new RuntimeException("Exchange rate service unavailable");
        }

        // Mock exchange rates
        if ("USD".equals(sourceCurrency) && "EUR".equals(targetCurrency)) {
            return 0.85;
        } else if ("EUR".equals(sourceCurrency) && "USD".equals(targetCurrency)) {
            return 1.18;
        } else if ("USD".equals(sourceCurrency) && "GBP".equals(targetCurrency)) {
            return 0.73;
        } else {
            return 1.0; // Default rate
        }
    }

    /**
     * ISSUE: Fallback returns potentially stale/incorrect exchange rate
     * Should fail fast or use cached rate with warning
     */
    private double getExchangeRateFallback(String sourceCurrency, String targetCurrency, Exception e) {
        log.warn("Using fallback exchange rate due to: {}", e.getMessage());
        // ISSUE: Returning hardcoded rate could lead to incorrect conversions
        return 1.0;
    }
}
