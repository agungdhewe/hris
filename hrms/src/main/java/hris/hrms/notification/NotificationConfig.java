package hris.hrms.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;

/**
 * Konfigurasi bean {@link NotificationDispatcher} agar selalu deterministik:
 * menggunakan {@link SmtpNotificationDispatcher} saat {@link JavaMailSender} tersedia dan aktif,
 * atau fallback ke {@link LoggingNotificationDispatcher}.
 */
@Configuration
public class NotificationConfig {

    private static final Logger log = LoggerFactory.getLogger(NotificationConfig.class);

    @Bean
    public NotificationDispatcher notificationDispatcher(
            ObjectProvider<JavaMailSender> mailSenderProvider,
            @Value("${app.notification.mail.enabled:true}") boolean mailEnabled,
            @Value("${spring.mail.host:}") String mailHost,
            @Value("${app.notification.mail.from-address:no-reply@hris.local}") String fromAddress,
            @Value("${app.notification.mail.from-name:HRIS Notification}") String fromName
    ) {
        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (mailEnabled && mailSender != null && mailHost != null && !mailHost.isBlank()) {
            log.info("Activating SmtpNotificationDispatcher host={}", mailHost);
            return new SmtpNotificationDispatcher(mailSender, fromAddress, fromName);
        }
        log.info("Activating LoggingNotificationDispatcher (SMTP disabled or host not configured)");
        return new LoggingNotificationDispatcher();
    }
}
