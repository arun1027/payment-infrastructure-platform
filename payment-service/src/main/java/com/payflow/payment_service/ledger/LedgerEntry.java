package com.payflow.payment_service.ledger;

import java.time.OffsetDateTime;
import java.util.UUID;

public record LedgerEntry(long id, UUID transactionId, UUID accountId,
                          String direction, long amount, long balanceAfter,
                          OffsetDateTime createdAt) {}
