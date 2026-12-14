package com.payflow.payment_service.api;

import com.payflow.payment_service.common.LedgerException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(LedgerException.class)
    ResponseEntity<Map<String, Object>> ledger(LedgerException e) {
        int status = switch (e.code()) {
            case "ACCOUNT_NOT_FOUND", "TRANSACTION_NOT_FOUND" -> 404;
            case "VALIDATION_ERROR" -> 400;
            case "INVALID_CREDENTIALS" -> 401;
            case "REQUEST_IN_PROGRESS", "EMAIL_TAKEN" -> 409;
            default -> 422;   // INSUFFICIENT_FUNDS, CURRENCY_MISMATCH, IDEMPOTENCY_KEY_REUSED
        };
        return ResponseEntity.status(status)
            .body(Map.of("error", Map.of("code", e.code(), "message", e.getMessage())));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<Map<String, Object>> invalid(MethodArgumentNotValidException e) {
        return ResponseEntity.badRequest()
            .body(Map.of("error", Map.of("code", "VALIDATION_ERROR", "message", "Invalid request")));
    }

    @ExceptionHandler(org.springframework.web.bind.MissingRequestHeaderException.class)
    ResponseEntity<Map<String, Object>> missingHeader(org.springframework.web.bind.MissingRequestHeaderException e) {
        return ResponseEntity.badRequest().body(Map.of("error",
            Map.of("code", "VALIDATION_ERROR", "message", "Missing header: " + e.getHeaderName())));
    }
}
