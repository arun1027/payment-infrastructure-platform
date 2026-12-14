package com.payflow.payment_service.idempotency;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public class IdempotencyRepository {
    public record Record(String requestHash, String status, Integer responseStatus, String responseBody) {}

    private final JdbcTemplate jdbc;
    public IdempotencyRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /** Returns true if we claimed the key, false if it already existed. */
    public boolean tryInsert(String clientId, String key, String hash) {
        return jdbc.update("""
            INSERT INTO idempotency_keys (client_id, idem_key, request_hash, status)
            VALUES (?,?,?,'IN_PROGRESS')
            ON CONFLICT (client_id, idem_key) DO NOTHING""", clientId, key, hash) == 1;
    }

    public Optional<Record> find(String clientId, String key) {
        return jdbc.query("""
            SELECT request_hash, status, response_status, response_body::text AS body
            FROM idempotency_keys WHERE client_id = ? AND idem_key = ?""",
            (rs, i) -> new Record(rs.getString("request_hash"), rs.getString("status"),
                (Integer) rs.getObject("response_status"), rs.getString("body")),
            clientId, key).stream().findFirst();
    }

    public void complete(String clientId, String key, int status, String body) {
        jdbc.update("""
            UPDATE idempotency_keys SET status='COMPLETED', response_status=?, response_body=?::jsonb
            WHERE client_id=? AND idem_key=?""", status, body, clientId, key);
    }
}
