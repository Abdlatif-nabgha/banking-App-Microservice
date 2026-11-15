package com.bank.notificationservice.infrastructure.in.messaging;

import com.bank.notificationservice.application.ports.in.SendAccountNotificationUseCase;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class AccountEventsListener {

    private final SendAccountNotificationUseCase notificationUseCase;
    private final static String TOPIC = "account-events";
    private final static String GROUP_ID = "notification-group";

    @KafkaListener(topics = TOPIC, groupId = GROUP_ID)
    public void onAccountOpened(AccountOpenedEvent event) {
        log.info("Received AccountOpenedEvent from Kafka: eventId={}, accountNumber={}, email={}",
                event.eventId(), event.accountNumber(), event.customerEmail()
        );
        notificationUseCase.sendAccountOpenedNotification(
                event.customerFirstName(),
                event.customerLastName(),
                event.customerEmail(),
                event.accountNumber(),
                event.accountType()
        );
    }
}
