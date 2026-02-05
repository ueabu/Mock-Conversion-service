package com.example.conversion.config;

import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.retry.RetryConfig;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@Configuration
public class ResilienceConfig {

    @Bean
    public CircuitBreakerConfig kafkaCircuitBreakerConfig() {
        return CircuitBreakerConfig.custom()
                .failureRateThreshold(50)
                .waitDurationInOpenState(Duration.ofSeconds(30))
                .slidingWindowSize(10)
                .minimumNumberOfCalls(5)
                // ISSUE: Ignoring some exceptions that should trip the circuit breaker
                // .ignoreExceptions(...)
                .build();
    }

    @Bean
    public RetryConfig kafkaRetryConfig() {
        return RetryConfig.custom()
                .maxAttempts(3)
                // ISSUE: No exponential backoff - constant wait time
                // Can overwhelm downstream service
                .waitDuration(Duration.ofSeconds(1))
                .retryExceptions(Exception.class)
                // ISSUE: Retrying on all exceptions, even non-retryable ones
                // like validation errors or serialization errors
                .build();
    }

    @Bean
    public CircuitBreakerConfig exchangeRateCircuitBreakerConfig() {
        return CircuitBreakerConfig.custom()
                .failureRateThreshold(60)
                .waitDurationInOpenState(Duration.ofSeconds(60))
                .slidingWindowSize(20)
                .minimumNumberOfCalls(10)
                .build();
    }

    @Bean
    public RetryConfig exchangeRateRetryConfig() {
        return RetryConfig.custom()
                .maxAttempts(5)
                // ISSUE: Fixed delay, no exponential backoff
                .waitDuration(Duration.ofMillis(500))
                .build();
    }
}
