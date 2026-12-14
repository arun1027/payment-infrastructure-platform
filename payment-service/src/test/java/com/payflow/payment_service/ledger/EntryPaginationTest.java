package com.payflow.payment_service.ledger;

import com.payflow.payment_service.account.AccountRepository;
import com.payflow.payment_service.api.LedgerController;
import com.payflow.payment_service.auth.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.security.oauth2.jwt.Jwt;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.ArrayList;
import java.util.HashSet;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Testcontainers
class EntryPaginationTest {
    @Container @ServiceConnection
    static PostgreSQLContainer pg = new PostgreSQLContainer("postgres:16");

    @Autowired AccountRepository accounts;
    @Autowired LedgerService ledger;
    @Autowired LedgerController controller;
    @Autowired UserRepository users;

    @Test
    void keysetPaginationReturns120UniqueIdsInDescendingOrder() {
        var user = users.create("pager@example.com", "hash");
        var jwt = Jwt.withTokenValue("tok").header("alg", "none").subject(user.id().toString()).build();
        var acc = accounts.create("Paginated", "USD", user.id());
        for (int i = 0; i < 120; i++) {
            ledger.deposit(acc.id(), 10);
        }

        var allIds = new ArrayList<Long>();
        Long cursor = null;
        do {
            var page = controller.entries(jwt, acc.id(), 50, cursor);
            for (var entry : page.items()) {
                allIds.add(entry.id());
            }
            cursor = page.nextCursor();
        } while (cursor != null);

        assertThat(allIds).hasSize(120);
        assertThat(new HashSet<>(allIds)).hasSize(120);
        for (int i = 1; i < allIds.size(); i++) {
            assertThat(allIds.get(i)).isLessThan(allIds.get(i - 1));
        }
    }
}
