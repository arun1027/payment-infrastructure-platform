package com.payflow.payment_service.ledger;

import com.payflow.payment_service.account.Account;
import com.payflow.payment_service.account.AccountRepository;
import com.payflow.payment_service.common.LedgerException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Sign convention: balance = credits - debits.
 * A DEBIT lowers an account's balance, a CREDIT raises it.
 * Every transaction has equal debits and credits, so all balances sum to 0.
 */
@Service
public class LedgerService {
    public static final UUID EXTERNAL_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private final AccountRepository accounts;
    private final JdbcTemplate jdbc;

    public LedgerService(AccountRepository accounts, JdbcTemplate jdbc) {
        this.accounts = accounts;
        this.jdbc = jdbc;
    }

    @Transactional
    public UUID deposit(UUID accountId, long amount) {
        return move("DEPOSIT", EXTERNAL_ID, accountId, amount);
    }

    @Transactional
    public UUID withdraw(UUID accountId, long amount) {
        return move("WITHDRAWAL", accountId, EXTERNAL_ID, amount);
    }

    @Transactional
    public UUID transfer(UUID from, UUID to, long amount) {
        return move("TRANSFER", from, to, amount);
    }

    @Transactional
    public UUID reverse(UUID originalId) {
        var type = jdbc.query("SELECT type FROM transactions WHERE id = ?",
            (rs, i) -> rs.getString("type"), originalId);
        if (type.isEmpty())
            throw new LedgerException("TRANSACTION_NOT_FOUND", "Transaction not found");
        if (type.get(0).equals("REVERSAL"))
            throw new LedgerException("VALIDATION_ERROR", "A reversal cannot be reversed");

        Boolean done = jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM transactions WHERE reverses_id = ?)", Boolean.class, originalId);
        if (Boolean.TRUE.equals(done))
            throw new LedgerException("ALREADY_REVERSED", "Transaction already reversed");

        var debit = jdbc.queryForMap(
            "SELECT account_id, amount FROM ledger_entries WHERE transaction_id = ? AND direction = 'DEBIT'", originalId);
        var credit = jdbc.queryForMap(
            "SELECT account_id FROM ledger_entries WHERE transaction_id = ? AND direction = 'CREDIT'", originalId);

        UUID originalFrom = (UUID) debit.get("account_id");
        UUID originalTo = (UUID) credit.get("account_id");
        long amount = ((Number) debit.get("amount")).longValue();

        try {
            // Opposite direction: the old receiver pays the old sender back.
            return move("REVERSAL", originalTo, originalFrom, amount, originalId);
        } catch (org.springframework.dao.DuplicateKeyException e) {
            throw new LedgerException("ALREADY_REVERSED", "Transaction already reversed");
        }
    }

    private UUID move(String type, UUID fromId, UUID toId, long amount) {
        return move(type, fromId, toId, amount, null);
    }

    private UUID move(String type, UUID fromId, UUID toId, long amount, UUID reversesId) {
        if (amount <= 0) throw new LedgerException("VALIDATION_ERROR", "Amount must be positive");
        if (fromId.equals(toId)) throw new LedgerException("VALIDATION_ERROR", "Accounts must differ");

        Map<UUID, Account> locked = accounts.lockByIds(fromId, toId).stream()
            .collect(Collectors.toMap(Account::id, a -> a));
        Account from = locked.get(fromId);
        Account to = locked.get(toId);

        if (from == null || to == null)
            throw new LedgerException("ACCOUNT_NOT_FOUND", "Account not found");
        if (!from.currency().equals(to.currency()))
            throw new LedgerException("CURRENCY_MISMATCH", "Currencies differ");
        if (from.type().equals("CUSTOMER") && from.balance() < amount)
            throw new LedgerException("INSUFFICIENT_FUNDS", "Insufficient funds");

        long newFrom = from.balance() - amount;
        long newTo = to.balance() + amount;

        UUID txId = UUID.randomUUID();
        jdbc.update("INSERT INTO transactions (id, type, reverses_id) VALUES (?,?,?)", txId, type, reversesId);
        insertEntry(txId, fromId, "DEBIT", amount, newFrom);
        insertEntry(txId, toId, "CREDIT", amount, newTo);
        accounts.updateBalance(fromId, newFrom);
        accounts.updateBalance(toId, newTo);
        return txId;
    }

    private void insertEntry(UUID txId, UUID account, String direction, long amount, long balanceAfter) {
        jdbc.update("""
            INSERT INTO ledger_entries (transaction_id, account_id, direction, amount, balance_after)
            VALUES (?,?,?,?,?)""", txId, account, direction, amount, balanceAfter);
    }
}
