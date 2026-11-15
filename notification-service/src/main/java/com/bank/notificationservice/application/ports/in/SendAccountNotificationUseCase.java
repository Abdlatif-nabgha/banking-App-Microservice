package com.bank.notificationservice.application.ports.in;


public interface SendAccountNotificationUseCase {

    void sendAccountOpenedNotification(
            String customerFirstName,
            String customerLastName,
            String customerEmail,
            String accountNumber,
            String accountType
    );
}
