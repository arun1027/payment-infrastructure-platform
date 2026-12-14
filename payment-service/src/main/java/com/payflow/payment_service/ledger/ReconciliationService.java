package com.payflow.payment_service.ledger;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class ReconciliationService {
    public record Report(boolean healthy, long totalBalance, List<String> violations) {}

    private final JdbcTemplate jdbc;
    public ReconciliationService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public Report check() {
        List<String> violations = new ArrayList<>();

        // 1. Stored balance must equal credits minus debits
        violations.addAll(jdbc.query("""
            SELECT a.id, a.balance,
                   COALESCE(SUM(CASE WHEN e.direction = 'CREDIT' THEN e.amount ELSE -e.amount END), 0) AS computed
            FROM accounts a LEFT JOIN ledger_entries e ON e.account_id = a.id
            GROUP BY a.id, a.balance
            HAVING a.balance <> COALESCE(SUM(CASE WHEN e.direction = 'CREDIT' THEN e.amount ELSE -e.amount END), 0)
            """, (rs, i) -> "Account " + rs.getString("id") + " balance " + rs.getLong("balance")
                + " but entries sum to " + rs.getLong("computed")));

        // 2. Every transaction must have equal debits and credits
        violations.addAll(jdbc.query("""
            SELECT transaction_id,
                   SUM(CASE WHEN direction = 'DEBIT' THEN amount ELSE 0 END) AS debits,
                   SUM(CASE WHEN direction = 'CREDIT' THEN amount ELSE 0 END) AS credits
            FROM ledger_entries GROUP BY transaction_id
            HAVING SUM(CASE WHEN direction = 'DEBIT' THEN amount ELSE 0 END)
                <> SUM(CASE WHEN direction = 'CREDIT' THEN amount ELSE 0 END)
            """, (rs, i) -> "Transaction " + rs.getString("transaction_id") + " debits "
                + rs.getLong("debits") + " <> credits " + rs.getLong("credits")));

        // 3. All balances together must be zero
        Long total = jdbc.queryForObject("SELECT COALESCE(SUM(balance), 0) FROM accounts", Long.class);
        long totalBalance = total == null ? 0 : total;
        if (totalBalance != 0) violations.add("Sum of all balances is " + totalBalance + ", expected 0");

        return new Report(violations.isEmpty(), totalBalance, violations);
    }
}
