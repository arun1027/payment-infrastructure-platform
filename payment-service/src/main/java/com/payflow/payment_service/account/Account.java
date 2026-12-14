package com.payflow.payment_service.account;

import java.util.UUID;

public record Account(UUID id, String ownerName, String currency, String type, long balance, UUID ownerId) {}
