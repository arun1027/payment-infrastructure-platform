package com.payflow.payment_service.ledger;

import com.payflow.payment_service.account.Account;
import com.payflow.payment_service.account.AccountRepository;
import com.payflow.payment_service.common.LedgerException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "spring.datasource.hikari.maximum-pool-size=20")
@Testcontainers
class ConcurrencyTest {
    @Container
    @ServiceConnection
    static PostgreSQLContainer pg = new PostgreSQLContainer("postgres:16");

    @Autowired LedgerService ledger;
    @Autowired AccountRepository accounts;
    @Autowired ReconciliationService reconciliation;

    /** Runs all tasks on a thread pool and waits for them. */
    private void runAll(int threads, List<Callable<Void>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            for (Future<Void> f : pool.invokeAll(tasks)) f.get(60, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void randomTransfersConserveMoneyAndNeverGoNegative() throws Exception {
        int accountCount = 10, startBalance = 1_000, transfers = 10_000;
        List<Account> accts = new ArrayList<>();
        for (int i = 0; i < accountCount; i++) {
            Account a = accounts.create("acct" + i, "USD");
            ledger.deposit(a.id(), startBalance);
            accts.add(a);
        }

        AtomicInteger ok = new AtomicInteger(), insufficient = new AtomicInteger(),
                      unexpected = new AtomicInteger();
        List<Callable<Void>> tasks = new ArrayList<>();
        for (int i = 0; i < transfers; i++) {
            tasks.add(() -> {
                ThreadLocalRandom r = ThreadLocalRandom.current();
                int from = r.nextInt(accountCount), to = r.nextInt(accountCount);
                if (from == to) to = (to + 1) % accountCount;
                try {
                    ledger.transfer(accts.get(from).id(), accts.get(to).id(), 1 + r.nextInt(300));
                    ok.incrementAndGet();
                } catch (LedgerException e) {
                    if (e.code().equals("INSUFFICIENT_FUNDS")) insufficient.incrementAndGet();
                    else unexpected.incrementAndGet();
                } catch (Exception e) {
                    unexpected.incrementAndGet();
                }
                return null;
            });
        }
        runAll(20, tasks);

        long total = 0;
        for (Account a : accts) {
            long balance = accounts.find(a.id()).get().balance();
            assertThat(balance).isGreaterThanOrEqualTo(0);
            total += balance;
        }
        assertThat(unexpected.get()).isZero();
        assertThat(ok.get() + insufficient.get()).isEqualTo(transfers);
        assertThat(total).isEqualTo((long) accountCount * startBalance);
        assertThat(reconciliation.check().violations()).isEmpty();
    }

    @Test
    void opposingTransfersDoNotDeadlock() throws Exception {
        Account a = accounts.create("A", "USD");
        Account b = accounts.create("B", "USD");
        ledger.deposit(a.id(), 100_000);
        ledger.deposit(b.id(), 100_000);

        AtomicInteger failures = new AtomicInteger();
        List<Callable<Void>> tasks = new ArrayList<>();
        for (int t = 0; t < 2; t++) {
            UUID from = t == 0 ? a.id() : b.id();
            UUID to = t == 0 ? b.id() : a.id();
            tasks.add(() -> {
                for (int i = 0; i < 2_000; i++) {
                    try { ledger.transfer(from, to, 1); }
                    catch (Exception e) { failures.incrementAndGet(); }
                }
                return null;
            });
        }
        runAll(2, tasks);

        assertThat(failures.get()).isZero();
        assertThat(accounts.find(a.id()).get().balance()
                 + accounts.find(b.id()).get().balance()).isEqualTo(200_000);
        assertThat(reconciliation.check().violations()).isEmpty();
    }

    @Test
    void concurrentWithdrawalsCannotOverdraw() throws Exception {
        Account a = accounts.create("A", "USD");
        ledger.deposit(a.id(), 100);

        AtomicInteger succeeded = new AtomicInteger(), rejected = new AtomicInteger();
        List<Callable<Void>> tasks = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            tasks.add(() -> {
                try { ledger.withdraw(a.id(), 10); succeeded.incrementAndGet(); }
                catch (LedgerException e) { rejected.incrementAndGet(); }
                return null;
            });
        }
        runAll(20, tasks);

        assertThat(succeeded.get()).isEqualTo(10);
        assertThat(rejected.get()).isEqualTo(40);
        assertThat(accounts.find(a.id()).get().balance()).isZero();
        assertThat(reconciliation.check().violations()).isEmpty();
    }
}
