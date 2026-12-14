package com.payflow.payment_service.ledger;

import com.payflow.payment_service.account.AccountRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Testcontainers
class ReconciliationTest {
    @Container
    @ServiceConnection
    static PostgreSQLContainer pg = new PostgreSQLContainer("postgres:16");

    @Autowired LedgerService ledger;
    @Autowired AccountRepository accounts;
    @Autowired ReconciliationService reconciliation;
    @Autowired JdbcTemplate jdbc;

    @Test
    void healthyLedgerPassesReconciliation() {
        var a = accounts.create("A", "USD");
        var b = accounts.create("B", "USD");
        ledger.deposit(a.id(), 1000);
        ledger.transfer(a.id(), b.id(), 300);
        var report = reconciliation.check();
        assertThat(report.violations()).isEmpty();
        assertThat(report.totalBalance()).isZero();
    }

    @Test
    void corruptedBalanceIsDetected() {
        var a = accounts.create("A", "USD");
        ledger.deposit(a.id(), 500);
        jdbc.update("UPDATE accounts SET balance = balance + 1 WHERE id = ?", a.id());
        try {
            var report = reconciliation.check();
            assertThat(report.healthy()).isFalse();
            assertThat(report.violations()).anyMatch(v -> v.contains(a.id().toString()));
        } finally {
            jdbc.update("UPDATE accounts SET balance = balance - 1 WHERE id = ?", a.id());
        }
    }
}
