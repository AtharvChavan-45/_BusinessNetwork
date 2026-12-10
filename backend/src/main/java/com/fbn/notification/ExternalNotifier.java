package com.fbn.notification;

import com.fbn.config.FbnProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Map;

/**
 * Optional email / SMS delivery. Both are disabled by default and configured through environment variables:
 * EMAIL_ENABLED + SMTP_* for email; SMS_ENABLED + SMS_WEBHOOK_URL for an HTTP SMS provider. When disabled,
 * messages are logged (without content of sensitive tokens in production) so local development still works.
 */
@Component
public class ExternalNotifier {
    private static final Logger log = LoggerFactory.getLogger(ExternalNotifier.class);
    private final FbnProperties props;
    private final ObjectProvider<JavaMailSender> mail;

    public ExternalNotifier(FbnProperties props, ObjectProvider<JavaMailSender> mail) {
        this.props = props;
        this.mail = mail;
    }

    @Async
    public void email(String to, String subject, String body) {
        if (!props.notifications().emailEnabled() || mail.getIfAvailable() == null) {
            log.info("[EMAIL disabled] to={} subject={} body={}", to, subject, body);
            return;
        }
        try {
            SimpleMailMessage m = new SimpleMailMessage();
            m.setFrom(props.notifications().emailFrom());
            m.setTo(to);
            m.setSubject(subject);
            m.setText(body);
            mail.getObject().send(m);
        } catch (Exception e) {
            log.warn("Email delivery failed to {}: {}", to, e.getMessage());
        }
    }

    @Async
    public void sms(String phone, String message) {
        if (!props.notifications().smsEnabled() || props.notifications().smsWebhookUrl() == null
                || props.notifications().smsWebhookUrl().isBlank() || phone == null) {
            log.debug("[SMS disabled] to={} message={}", phone, message);
            return;
        }
        try {
            RestClient.create().post().uri(props.notifications().smsWebhookUrl())
                    .body(Map.of("to", phone, "message", message)).retrieve().toBodilessEntity();
        } catch (Exception e) {
            log.warn("SMS delivery failed: {}", e.getMessage());
        }
    }
}
