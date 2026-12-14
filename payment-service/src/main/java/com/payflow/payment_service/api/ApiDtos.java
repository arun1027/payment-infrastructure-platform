package com.payflow.payment_service.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import java.util.UUID;

public final class ApiDtos {
    private ApiDtos() {}

    public record CreateAccountRequest(
        @NotBlank String ownerName,
        @NotNull @Pattern(regexp = "[A-Z]{3}") String currency) {}

    public record AmountRequest(@Positive long amount) {}

    public record TransferRequest(
        @NotNull UUID fromAccountId,
        @NotNull UUID toAccountId,
        @Positive long amount) {}

    public record EntryPage(java.util.List<com.payflow.payment_service.ledger.LedgerEntry> items, Long nextCursor) {}
}
