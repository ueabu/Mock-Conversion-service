# Conversion Service - Intentional Issues for Technical Interview

This Spring Boot service exposes a POST `/conversions` endpoint that validates JSON payloads, deduplicates using idempotency keys, and publishes to Kafka with retries and circuit breaker patterns.

**IMPORTANT**: This service intentionally contains subtle reliability and privacy issues for interview/training purposes.

## Features

- REST API with validation
- Idempotency handling with deduplication
- Kafka event publishing
- Circuit breaker pattern (Resilience4j)
- Retry mechanism
- Mock external service (exchange rate)

## Running the Service

### Prerequisites
- Java 17+
- Maven
- Kafka (local or Docker)

### Start Kafka (Docker)
```bash
docker run -d --name kafka -p 9092:9092 apache/kafka:latest
```

### Build and Run
```bash
mvn clean install
mvn spring-boot:run
```

## API Usage

### Create Conversion
```bash
curl -X POST http://localhost:8080/conversions \
  -H "Content-Type: application/json" \
  -d '{
    "idempotencyKey": "unique-key-123",
    "userId": "user-456",
    "sourceCurrency": "USD",
    "targetCurrency": "EUR",
    "amount": 100.00,
    "accountNumber": "1234567890",
    "customerSSN": "123-45-6789",
    "creditCardNumber": "4111111111111111"
  }'
```

## Intentional Issues to Find

### 1. **Kafka Producer Configuration Issues**
- Location: [KafkaProducerConfig.java](src/main/java/com/example/conversion/config/KafkaProducerConfig.java)
- Wrong `acks` setting (should be "all" for durability)
- Idempotence disabled (can cause duplicates on retry)
- Message reordering risk with retries
- No compression configured

### 2. **Idempotency Race Conditions**
- Location: [IdempotencyService.java](src/main/java/com/example/conversion/service/IdempotencyService.java)
- Check-then-act pattern without proper locking
- No `@Transactional` annotation
- Expired records not properly handled
- Swallowed exceptions in save operation
- Location: [ConversionService.java](src/main/java/com/example/conversion/service/ConversionService.java:54)
- Idempotency record saved BEFORE Kafka publish (wrong order)

### 3. **Privacy/Security Issues (Unsafe Logging)**
- Location: [ConversionRequest.java](src/main/java/com/example/conversion/dto/ConversionRequest.java:30-32)
- Sensitive fields (SSN, credit card, account number) in DTO
- Location: [ConversionController.java](src/main/java/com/example/conversion/controller/ConversionController.java:27)
- Logging entire request object with sensitive data
- Location: [ConversionService.java](src/main/java/com/example/conversion/service/ConversionService.java:29)
- Logging full request with PII
- Location: [KafkaProducerService.java](src/main/java/com/example/conversion/service/KafkaProducerService.java:38)
- Logging event payload which may contain sensitive data
- Location: [application.yml](src/main/resources/application.yml:60-61)
- Debug logging enabled in production config
- SQL parameter logging exposes sensitive data

### 4. **Poor Error Codes/Handling**
- Location: [ConversionController.java](src/main/java/com/example/conversion/controller/ConversionController.java:38-44)
- Generic 500 for all errors (should differentiate: 409 for conflicts, 503 for circuit breaker, 502 for downstream failures)
- Location: [ConversionController.java](src/main/java/com/example/conversion/controller/ConversionController.java:72-82)
- Leaking internal error details to clients
- No proper error code differentiation

### 5. **Reliability Issues**
- Location: [KafkaProducerService.java](src/main/java/com/example/conversion/service/KafkaProducerService.java:35-50)
- Fire-and-forget Kafka pattern (not waiting for acknowledgment)
- Exceptions swallowed in async callback
- Circuit breaker won't trigger because exceptions not propagated
- Location: [KafkaProducerService.java](src/main/java/com/example/conversion/service/KafkaProducerService.java:56-61)
- Fallback doesn't preserve messages (no DLQ)
- Location: [ResilienceConfig.java](src/main/java/com/example/conversion/config/ResilienceConfig.java:24-28)
- No exponential backoff on retries
- Retrying all exceptions including non-retryable ones

## Expected Fixes

1. **Kafka Config**: Set `acks=all`, enable idempotence, configure proper timeouts
2. **Idempotency**: Add `@Transactional`, use pessimistic locking or unique constraints, handle expired records
3. **Privacy**: Remove sensitive fields from logs, use log masking, redact PII
4. **Error Codes**: Return proper HTTP status codes (409, 503, 502, 504) based on error type
5. **Reliability**: Wait for Kafka acknowledgment, implement DLQ, add exponential backoff, proper exception handling

## Interview Discussion Points

- How would you ensure exactly-once delivery?
- What's the proper order for idempotency vs. message publishing?
- How should sensitive data be handled in logs?
- What Kafka producer settings ensure durability?
- How to differentiate between retryable and non-retryable errors?
