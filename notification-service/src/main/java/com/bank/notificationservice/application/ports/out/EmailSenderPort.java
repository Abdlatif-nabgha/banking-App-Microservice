package com.bank.notificationservice.application.ports.out;

import com.bank.notificationservice.domain.model.Notification;

public interface EmailSenderPort {

    void sendEmail(Notification notification);
}
