package com.bank.notificationservice.application.service;

import com.bank.notificationservice.application.ports.in.SendAccountNotificationUseCase;
import com.bank.notificationservice.application.ports.out.EmailSenderPort;
import com.bank.notificationservice.domain.model.Notification;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class NotificationService implements SendAccountNotificationUseCase {

    private final EmailSenderPort emailSenderPort;

    @Override
    public void sendAccountOpenedNotification(
            String customerFirstName,
            String customerLastName,
            String customerEmail,
            String accountNumber,
            String accountType
    ) {
        Notification notification = Notification.forAccountOpened(
                customerFirstName,
                customerLastName,
                customerEmail,
                accountNumber,
                accountType
        );
        emailSenderPort.sendEmail(notification);
    }
}
