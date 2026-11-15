package com.bank.notificationservice.infrastructure.in.messaging;


import java.time.Instant;
import java.util.UUID;
public record AccountOpenedEvent(
        UUID eventId,
        UUID accountId,
        UUID customerId,
        String customerFirstName,
        String customerLastName,
        String customerEmail,
        String accountNumber,
        String accountType,
        Instant occurredAt
) {}