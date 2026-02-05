package com.example.conversion.service;

import com.example.conversion.model.IdempotencyRecord;
import com.example.conversion.repository.IdempotencyRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class IdempotencyService {

    private final IdempotencyRepository idempotencyRepository;
    private final ObjectMapper objectMapper;

    /**
     * RACE CONDITION ISSUE: This method has a check-then-act pattern
     * without proper locking. Two concurrent requests with the same
     * idempotency key could both pass the check and create duplicate records.
     */
    public Optional<String> getExistingResponse(String idempotencyKey) {
        log.debug("Checking idempotency for key: {}", idempotencyKey);

        // ISSUE: No transaction isolation level set, default READ_COMMITTED
        // allows phantom reads in some databases
        Optional<IdempotencyRecord> record = idempotencyRepository.findByIdempotencyKey(idempotencyKey);

        if (record.isPresent()) {
            IdempotencyRecord existingRecord = record.get();

            // ISSUE: Not checking if the record has expired
            // Expired records should be treated as non-existent
            if (existingRecord.getExpiresAt().isBefore(LocalDateTime.now())) {
                log.warn("Found expired idempotency record for key: {}", idempotencyKey);
                // Should delete or ignore, but still returning it!
            }

            return Optional.ofNullable(existingRecord.getResponsePayload());
        }

        return Optional.empty();
    }

    /**
     * RACE CONDITION ISSUE: Between checking for existence and saving,
     * another thread could save the same key, causing a constraint violation.
     * Should use database-level constraints or pessimistic locking.
     */
    public void saveIdempotencyRecord(String idempotencyKey, String conversionId, Object response) {
        try {
            // ISSUE: No check if record already exists before saving
            // Could get duplicate key exception in concurrent scenarios

            String responsePayload = objectMapper.writeValueAsString(response);

            IdempotencyRecord record = IdempotencyRecord.builder()
                    .idempotencyKey(idempotencyKey)
                    .conversionId(conversionId)
                    .createdAt(LocalDateTime.now())
                    .expiresAt(LocalDateTime.now().plusHours(24))
                    .responsePayload(responsePayload)
                    .build();

            // ISSUE: No @Transactional annotation, each repository call
            // is its own transaction. Race condition window is wide open.
            idempotencyRepository.save(record);

            log.info("Saved idempotency record for key: {}", idempotencyKey);

        } catch (JsonProcessingException e) {
            log.error("Failed to serialize response for idempotency key: {}", idempotencyKey, e);
            // ISSUE: Swallowing exception - caller doesn't know save failed
            // This could lead to duplicate processing on retry
        } catch (Exception e) {
            // ISSUE: Catching duplicate key exceptions but not handling them properly
            log.error("Failed to save idempotency record: {}", e.getMessage());
            // Should differentiate between duplicate key (acceptable) and other errors
        }
    }
}
