package com.payflow.payment_service.idempotency;

import com.payflow.payment_service.account.AccountRepository;
import com.payflow.payment_service.ledger.LedgerService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Testcontainers
class IdempotencyTest {
    @Container @ServiceConnection
    static PostgreSQLContainer pg = new PostgreSQLContainer("postgres:16");

    @Autowired IdempotencyService idem;
    @Autowired LedgerService ledger;
    @Autowired AccountRepository accounts;

    @Test
    void parallelDuplicatesCreateOneTransaction() throws Exception {
        var a = accounts.create("A", "USD");
        var b = accounts.create("B", "USD");
        ledger.deposit(a.id(), 10_000);

        String key = java.util.UUID.randomUUID().toString();
        var pool = java.util.concurrent.Executors.newFixedThreadPool(50);
        var futures = new java.util.ArrayList<java.util.concurrent.Future<String>>();
        for (int i = 0; i < 50; i++) {
            futures.add(pool.submit(() -> idem.execute("test-client", key, "hash1",
                () -> java.util.Map.of("transactionId", ledger.transfer(a.id(), b.id(), 100))).getBody()));
        }
        var results = new java.util.HashSet<String>();
        for (var f : futures) {
            try { results.add(f.get()); } catch (Exception ignored) {}
        }
        pool.shutdown();

        assertThat(accounts.find(a.id()).get().balance()).isEqualTo(9_900);
        assertThat(accounts.find(b.id()).get().balance()).isEqualTo(100);
    }
}
