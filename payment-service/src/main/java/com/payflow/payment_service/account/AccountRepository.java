package com.payflow.payment_service.account;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class AccountRepository {
    private final JdbcTemplate jdbc;

    public AccountRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static final RowMapper<Account> MAPPER = (rs, i) -> new Account(
        rs.getObject("id", UUID.class), rs.getString("owner_name"),
        rs.getString("currency"), rs.getString("type"), rs.getLong("balance"),
        rs.getObject("owner_id", UUID.class));

    public Account create(String owner, String currency) { return create(owner, currency, null); }

    public Account create(String owner, String currency, UUID ownerId) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO accounts (id, owner_name, currency, type, owner_id) VALUES (?,?,?,'CUSTOMER',?)",
            id, owner, currency, ownerId);
        return new Account(id, owner, currency, "CUSTOMER", 0, ownerId);
    }

    public Optional<Account> findOwned(UUID id, UUID ownerId) {
        return jdbc.query("SELECT * FROM accounts WHERE id = ? AND owner_id = ?", MAPPER, id, ownerId)
            .stream().findFirst();
    }

    public List<Account> listByOwner(UUID ownerId) {
        return jdbc.query("SELECT * FROM accounts WHERE owner_id = ? ORDER BY created_at", MAPPER, ownerId);
    }

    public Optional<Account> find(UUID id) {
        return jdbc.query("SELECT * FROM accounts WHERE id = ?", MAPPER, id).stream().findFirst();
    }

    /** Locks in ID order so opposing transfers cannot deadlock. */
    public List<Account> lockByIds(UUID a, UUID b) {
        return jdbc.query("SELECT * FROM accounts WHERE id IN (?,?) ORDER BY id FOR UPDATE", MAPPER, a, b);
    }

    public void updateBalance(UUID id, long balance) {
        jdbc.update("UPDATE accounts SET balance = ? WHERE id = ?", balance, id);
    }
}
