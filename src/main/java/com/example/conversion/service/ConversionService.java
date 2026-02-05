package com.example.conversion.service;

import com.example.conversion.dto.ConversionRequest;
import com.example.conversion.dto.ConversionResponse;
import com.example.conversion.model.ConversionEvent;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class ConversionService {

    private final IdempotencyService idempotencyService;
    private final KafkaProducerService kafkaProducerService;
    private final ObjectMapper objectMapper;

    public ConversionResponse processConversion(ConversionRequest request) {
        // PRIVACY ISSUE: Logging the entire request object including sensitive fields
        log.info("Processing conversion request: {}", request);

        // Check for existing idempotent response
        Optional<String> existingResponse = idempotencyService.getExistingResponse(request.getIdempotencyKey());

        if (existingResponse.isPresent()) {
            log.info("Returning cached response for idempotency key: {}", request.getIdempotencyKey());
            try {
                return objectMapper.readValue(existingResponse.get(), ConversionResponse.class);
            } catch (JsonProcessingException e) {
                // ISSUE: If cached response is corrupted, we log and continue
                // This breaks idempotency - same request could be processed twice
                log.error("Failed to deserialize cached response, processing as new request", e);
            }
        }

        // ISSUE: Race condition - between checking above and saving below,
        // another thread could process the same idempotency key

        // Get exchange rate (with circuit breaker and retry)
        double exchangeRate = kafkaProducerService.getExchangeRate(
                request.getSourceCurrency(),
                request.getTargetCurrency()
        );

        // Calculate converted amount
        BigDecimal convertedAmount = request.getAmount()
                .multiply(BigDecimal.valueOf(exchangeRate));

        // Create response
        String conversionId = UUID.randomUUID().toString();
        ConversionResponse response = ConversionResponse.builder()
                .conversionId(conversionId)
                .userId(request.getUserId())
                .sourceCurrency(request.getSourceCurrency())
                .targetCurrency(request.getTargetCurrency())
                .sourceAmount(request.getAmount())
                .convertedAmount(convertedAmount)
                .exchangeRate(BigDecimal.valueOf(exchangeRate))
                .timestamp(LocalDateTime.now())
                .status("COMPLETED")
                .build();

        // ISSUE: Saving idempotency record BEFORE publishing to Kafka
        // If Kafka publish fails, we've already cached the response
        // Subsequent retries will get cached response even though event never published
        idempotencyService.saveIdempotencyRecord(
                request.getIdempotencyKey(),
                conversionId,
                response
        );

        // Publish to Kafka (with circuit breaker and retry)
        ConversionEvent event = ConversionEvent.builder()
                .conversionId(conversionId)
                .userId(request.getUserId())
                .sourceCurrency(request.getSourceCurrency())
                .targetCurrency(request.getTargetCurrency())
                .sourceAmount(request.getAmount())
                .convertedAmount(convertedAmount)
                .exchangeRate(BigDecimal.valueOf(exchangeRate))
                .timestamp(LocalDateTime.now())
                .idempotencyKey(request.getIdempotencyKey())
                .build();

        // ISSUE: If this fails (exception swallowed in KafkaProducerService),
        // we still return success to the caller
        kafkaProducerService.publishConversionEvent(event);

        // PRIVACY ISSUE: Logging the full response which contains user data
        log.info("Conversion completed successfully: {}", response);

        return response;
    }
}
