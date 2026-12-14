package com.payflow.payment_service.idempotency;

import com.payflow.payment_service.common.LedgerException;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.util.function.Supplier;

@Service
public class IdempotencyService {
    private final IdempotencyRepository repo;
    private final ObjectMapper mapper = JsonMapper.builder().build();

    public IdempotencyService(IdempotencyRepository repo) {
        this.repo = repo;
    }

    @Transactional
    public ResponseEntity<String> execute(String client, String key, String hash, Supplier<Object> action) {
        if (!repo.tryInsert(client, key, hash)) {
            var existing = repo.find(client, key).orElseThrow();
            if (!existing.requestHash().equals(hash))
                throw new LedgerException("IDEMPOTENCY_KEY_REUSED", "Key already used with a different request");
            if (!"COMPLETED".equals(existing.status()))
                throw new LedgerException("REQUEST_IN_PROGRESS", "Request is still being processed");
            return ResponseEntity.status(existing.responseStatus())
                    .header("Idempotent-Replayed", "true")
                    .header("Content-Type", "application/json")
                    .body(existing.responseBody());
        }
        String body = mapper.writeValueAsString(action.get());
        repo.complete(client, key, 200, body);
        return ResponseEntity.ok().header("Content-Type", "application/json").body(body);
    }
}