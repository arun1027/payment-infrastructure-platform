package com.payflow.payment_service.ledger;

import com.payflow.payment_service.account.AccountRepository;
import com.payflow.payment_service.common.LedgerException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Testcontainers
class LedgerServiceTest {
    @Container
    @ServiceConnection
    static PostgreSQLContainer pg = new PostgreSQLContainer("postgres:16");

    @Autowired LedgerService ledger;
    @Autowired AccountRepository accounts;

    @Test
    void transferMovesMoney() {
        var a = accounts.create("A", "USD");
        var b = accounts.create("B", "USD");
        ledger.deposit(a.id(), 1000);
        ledger.transfer(a.id(), b.id(), 400);
        assertThat(accounts.find(a.id()).get().balance()).isEqualTo(600);
        assertThat(accounts.find(b.id()).get().balance()).isEqualTo(400);
    }

    @Test
    void insufficientFundsChangesNothing() {
        var a = accounts.create("A", "USD");
        var b = accounts.create("B", "USD");
        ledger.deposit(a.id(), 100);
        assertThatThrownBy(() -> ledger.transfer(a.id(), b.id(), 500))
            .isInstanceOf(LedgerException.class);
        assertThat(accounts.find(a.id()).get().balance()).isEqualTo(100);
        assertThat(accounts.find(b.id()).get().balance()).isEqualTo(0);
    }

    @Test
    void unknownAccountIsRejected() {
        var a = accounts.create("A", "USD");
        assertThatThrownBy(() -> ledger.transfer(a.id(), java.util.UUID.randomUUID(), 100))
            .isInstanceOf(LedgerException.class)
            .hasMessageContaining("not found");
    }

    @Test
    void currencyMismatchIsRejected() {
        var usd = accounts.create("A", "USD");
        var eur = accounts.create("B", "EUR");
        ledger.deposit(usd.id(), 1000);
        assertThatThrownBy(() -> ledger.transfer(usd.id(), eur.id(), 100))
            .isInstanceOf(LedgerException.class);
    }

    @Test
    void zeroAmountIsRejected() {
        var a = accounts.create("A", "USD");
        var b = accounts.create("B", "USD");
        assertThatThrownBy(() -> ledger.transfer(a.id(), b.id(), 0))
            .isInstanceOf(LedgerException.class);
    }

    @Test
    void withdrawMoreThanBalanceIsRejected() {
        var a = accounts.create("A", "USD");
        ledger.deposit(a.id(), 100);
        assertThatThrownBy(() -> ledger.withdraw(a.id(), 500))
            .isInstanceOf(LedgerException.class);
        assertThat(accounts.find(a.id()).get().balance()).isEqualTo(100);
    }

    @Test
    void reversalRestoresBalances() {
        var a = accounts.create("A", "USD");
        var b = accounts.create("B", "USD");
        ledger.deposit(a.id(), 1000);
        java.util.UUID tx = ledger.transfer(a.id(), b.id(), 400);
        ledger.reverse(tx);
        assertThat(accounts.find(a.id()).get().balance()).isEqualTo(1000);
        assertThat(accounts.find(b.id()).get().balance()).isEqualTo(0);
    }

    @Test
    void secondReversalIsRejected() {
        var a = accounts.create("A", "USD");
        var b = accounts.create("B", "USD");
        ledger.deposit(a.id(), 1000);
        java.util.UUID tx = ledger.transfer(a.id(), b.id(), 400);
        ledger.reverse(tx);
        assertThatThrownBy(() -> ledger.reverse(tx)).isInstanceOf(LedgerException.class);
    }

    @Test
    void reversalFailsIfReceiverSpentTheMoney() {
        var a = accounts.create("A", "USD");
        var b = accounts.create("B", "USD");
        var c = accounts.create("C", "USD");
        ledger.deposit(a.id(), 1000);
        java.util.UUID tx = ledger.transfer(a.id(), b.id(), 400);
        ledger.transfer(b.id(), c.id(), 400);
        assertThatThrownBy(() -> ledger.reverse(tx)).isInstanceOf(LedgerException.class);
        assertThat(accounts.find(a.id()).get().balance()).isEqualTo(600);
    }
}
