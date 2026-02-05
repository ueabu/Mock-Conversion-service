package com.example.conversion.controller;

import com.example.conversion.dto.ConversionRequest;
import com.example.conversion.dto.ConversionResponse;
import com.example.conversion.service.ConversionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/conversions")
@RequiredArgsConstructor
@Slf4j
public class ConversionController {

    private final ConversionService conversionService;

    @PostMapping
    public ResponseEntity<ConversionResponse> createConversion(
            @Valid @RequestBody ConversionRequest request) {

        // PRIVACY ISSUE: Logging the entire request with sensitive data
        log.info("Received conversion request: {}", request);

        try {
            ConversionResponse response = conversionService.processConversion(request);
            return ResponseEntity.status(HttpStatus.CREATED).body(response);

        } catch (Exception e) {
            // ISSUE: Catching all exceptions and returning generic 500
            // Different error types should have different HTTP status codes
            // Also, PRIVACY ISSUE: logging exception which might contain sensitive data
            log.error("Error processing conversion request: {}", request, e);

            // ISSUE: Returning 500 for all errors - could be 400, 409, 503, etc.
            // Poor error codes make it hard for clients to handle errors properly
            throw new RuntimeException("Failed to process conversion", e);
        }
    }

    /**
     * ISSUE: Validation error handling returns detailed error messages
     * But uses 400 for all validation errors without distinguishing types
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, String>> handleValidationExceptions(
            MethodArgumentNotValidException ex) {

        Map<String, String> errors = new HashMap<>();
        ex.getBindingResult().getAllErrors().forEach((error) -> {
            String fieldName = ((FieldError) error).getField();
            String errorMessage = error.getDefaultMessage();
            errors.put(fieldName, errorMessage);

            // PRIVACY ISSUE: Logging validation errors which might contain sensitive field values
            log.warn("Validation error on field {}: {}", fieldName, error);
        });

        // ISSUE: Always returns 400, even for fields that might warrant 422 or other codes
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errors);
    }

    /**
     * ISSUE: Generic exception handler that catches everything
     * Returns 500 for all errors without proper error codes
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, String>> handleGenericException(Exception ex) {

        // PRIVACY ISSUE: Could be logging sensitive information from exception
        log.error("Unexpected error occurred", ex);

        Map<String, String> error = new HashMap<>();
        error.put("error", "Internal server error");
        // ISSUE: Leaking internal error details to client
        error.put("message", ex.getMessage());

        // ISSUE: Always 500 - should differentiate between:
        // - 409 for idempotency key conflicts
        // - 503 for circuit breaker open
        // - 502 for downstream service errors
        // - 504 for timeouts
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(error);
    }
}
