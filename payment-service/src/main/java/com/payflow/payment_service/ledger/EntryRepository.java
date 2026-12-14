package com.payflow.payment_service.ledger;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Repository
public class EntryRepository {
    private final JdbcTemplate jdbc;
    public EntryRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static final RowMapper<LedgerEntry> MAPPER = (rs, i) -> new LedgerEntry(
        rs.getLong("id"), rs.getObject("transaction_id", UUID.class),
        rs.getObject("account_id", UUID.class), rs.getString("direction"),
        rs.getLong("amount"), rs.getLong("balance_after"),
        rs.getObject("created_at", OffsetDateTime.class));

    /** Newest first. cursor = last id seen, or null for the first page. */
    public List<LedgerEntry> page(UUID accountId, Long cursor, int limit) {
        if (cursor == null) {
            return jdbc.query("""
                SELECT * FROM ledger_entries WHERE account_id = ?
                ORDER BY id DESC LIMIT ?""", MAPPER, accountId, limit);
        }
        return jdbc.query("""
            SELECT * FROM ledger_entries WHERE account_id = ? AND id < ?
            ORDER BY id DESC LIMIT ?""", MAPPER, accountId, cursor, limit);
    }
}
