package com.bank.notificationservice.domain.model;

public record Notification(
        String recipientEmail,
        String subject,
        String customerFirstName,
        String customerLastName,
        String accountNumber,
        String accountType
) {
    public Notification {
        if (recipientEmail == null || recipientEmail.isBlank()) {
            throw new IllegalArgumentException("Recipient email cannot be blank");
        }
        if (subject == null || subject.isBlank()) {
            throw new IllegalArgumentException("Subject cannot be blank");
        }
        if (accountNumber == null || accountNumber.isBlank()) {
            throw new IllegalArgumentException("Account number cannot be blank");
        }
    }

    public static Notification forAccountOpened(
            String firstName,
            String lastName,
            String email,
            String accountNumber,
            String accountType
    ) {
        String subject = "Welcome to E-Bank - Your Account is Open!";
        return new Notification(email, subject, firstName, lastName, accountNumber, accountType);
    }
}
