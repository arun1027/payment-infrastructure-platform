package com.payflow.payment_service.api;

import com.payflow.payment_service.account.Account;
import com.payflow.payment_service.account.AccountRepository;
import com.payflow.payment_service.api.ApiDtos.*;
import com.payflow.payment_service.common.LedgerException;
import com.payflow.payment_service.idempotency.IdempotencyService;
import com.payflow.payment_service.idempotency.RequestHasher;
import com.payflow.payment_service.ledger.EntryRepository;
import com.payflow.payment_service.ledger.LedgerService;
import com.payflow.payment_service.ledger.ReconciliationService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/v1")
public class LedgerController {
    private final LedgerService ledger;
    private final AccountRepository accounts;
    private final IdempotencyService idempotency;
    private final RequestHasher hasher;
    private final EntryRepository entries;
    private final ReconciliationService reconciliation;

    public LedgerController(
            LedgerService ledger,
            AccountRepository accounts,
            IdempotencyService idempotency,
            RequestHasher hasher,
            EntryRepository entries,
            ReconciliationService reconciliation) {
        this.ledger = ledger;
        this.accounts = accounts;
        this.idempotency = idempotency;
        this.hasher = hasher;
        this.entries = entries;
        this.reconciliation = reconciliation;
    }

    private UUID userId(Jwt jwt) { return UUID.fromString(jwt.getSubject()); }

    private Account owned(UUID id, UUID me) {
        return accounts.findOwned(id, me)
            .orElseThrow(() -> new LedgerException("ACCOUNT_NOT_FOUND", "Account not found"));
    }

    @PostMapping("/accounts")
    public ResponseEntity<Account> create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateAccountRequest r) {
        return ResponseEntity.status(201).body(accounts.create(r.ownerName(), r.currency(), userId(jwt)));
    }

    @GetMapping("/accounts")
    public List<Account> mine(@AuthenticationPrincipal Jwt jwt) { return accounts.listByOwner(userId(jwt)); }

    @GetMapping("/accounts/{id}")
    public Account get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return owned(id, userId(jwt)); }

    @PostMapping("/accounts/{id}/deposits")
    public ResponseEntity<String> deposit(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @RequestHeader("Idempotency-Key") String key,
            @Valid @RequestBody AmountRequest r) {
        UUID me = userId(jwt);
        owned(id, me);
        String hash = hasher.hash("POST", "/v1/accounts/" + id + "/deposits", r);
        return idempotency.execute(me.toString(), key, hash, () -> Map.of("transactionId", ledger.deposit(id, r.amount())));
    }

    @PostMapping("/accounts/{id}/withdrawals")
    public ResponseEntity<String> withdraw(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @RequestHeader("Idempotency-Key") String key,
            @Valid @RequestBody AmountRequest r) {
        UUID me = userId(jwt);
        owned(id, me);
        String hash = hasher.hash("POST", "/v1/accounts/" + id + "/withdrawals", r);
        return idempotency.execute(me.toString(), key, hash, () -> Map.of("transactionId", ledger.withdraw(id, r.amount())));
    }

    @PostMapping("/transfers")
    public ResponseEntity<String> transfer(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader("Idempotency-Key") String key,
            @Valid @RequestBody TransferRequest r) {
        UUID me = userId(jwt);
        owned(r.fromAccountId(), me);
        String hash = hasher.hash("POST", "/v1/transfers", r);
        return idempotency.execute(me.toString(), key, hash,
            () -> Map.of("transactionId", ledger.transfer(r.fromAccountId(), r.toAccountId(), r.amount())));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/transactions/{id}/reversals")
    public ResponseEntity<String> reverse(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @RequestHeader("Idempotency-Key") String key) {
        String hash = hasher.hash("POST", "/v1/transactions/" + id + "/reversals", java.util.Map.of());
        return idempotency.execute(userId(jwt).toString(), key, hash, () -> Map.of("transactionId", ledger.reverse(id)));
    }

    @GetMapping("/accounts/{id}/entries")
    public EntryPage entries(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
            @RequestParam(defaultValue = "50") int limit,
            @RequestParam(required = false) Long cursor) {
        owned(id, userId(jwt));
        int size = Math.max(1, Math.min(limit, 100));
        var rows = entries.page(id, cursor, size + 1);
        boolean more = rows.size() > size;
        var items = more ? rows.subList(0, size) : rows;
        return new EntryPage(items, more ? items.get(items.size() - 1).id() : null);
    }

    @GetMapping("/admin/reconciliation")
    public ReconciliationService.Report reconcile() {
        return reconciliation.check();
    }
}
