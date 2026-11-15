package com.bank.notificationservice.infrastructure.out.email;

import com.bank.notificationservice.application.ports.out.EmailSenderPort;
import com.bank.notificationservice.domain.model.Notification;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

import java.nio.charset.StandardCharsets;

@Component
@RequiredArgsConstructor
@Slf4j
public class JavaMailEmailAdapter implements EmailSenderPort {

    private final JavaMailSender mailSender;
    private final TemplateEngine templateEngine;

    @Override
    public void sendEmail(Notification notification) {
        try {
            Context context = new Context();
            context.setVariable("firstName", notification.customerFirstName());
            context.setVariable("lastName", notification.customerLastName());
            context.setVariable("accountNumber", notification.accountNumber());
            context.setVariable("accountType", notification.accountType());

            String htmlContent = templateEngine.process("account-opened", context);

            MimeMessage mimeMessage = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(
                    mimeMessage,
                    MimeMessageHelper.MULTIPART_MODE_MIXED_RELATED,
                    StandardCharsets.UTF_8.name()
            );

            helper.setFrom("noreply@ebank.com");
            helper.setTo(notification.recipientEmail());
            helper.setSubject(notification.subject());
            helper.setText(htmlContent, true);

            mailSender.send(mimeMessage);
            log.info("HTML notification email sent to {}", notification.recipientEmail());
        } catch (MessagingException e) {
            log.error("Failed to send HTML email to {}", notification.recipientEmail(), e);
            throw new IllegalStateException("Failed to send notification email", e);
        }
    }
}
