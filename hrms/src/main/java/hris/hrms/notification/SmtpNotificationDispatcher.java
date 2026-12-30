package hris.hrms.notification;

import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;

/**
 * Adapter SMTP nyata untuk {@link NotificationDispatcher} menggunakan {@link JavaMailSender}.
 */
public class SmtpNotificationDispatcher implements NotificationDispatcher {

    private static final Logger log = LoggerFactory.getLogger(SmtpNotificationDispatcher.class);

    private final JavaMailSender mailSender;
    private final String fromAddress;
    private final String fromName;

    public SmtpNotificationDispatcher(
            JavaMailSender mailSender,
            String fromAddress,
            String fromName
    ) {
        this.mailSender = Objects.requireNonNull(mailSender);
        this.fromAddress = Objects.requireNonNull(fromAddress);
        this.fromName = Objects.requireNonNull(fromName);
    }

    @Override
    public void dispatch(
            Long tenantId,
            String eventType,
            String channel,
            String recipientRef,
            Map<String, Object> payload,
            String correlationId
    ) {
        if (!"EMAIL".equalsIgnoreCase(channel)) {
            log.info("Skipping non-EMAIL outbox notification tenant_id={} event_type={} channel={} correlation_id={}",
                    tenantId, eventType, channel, correlationId);
            return;
        }
        if (recipientRef == null || !recipientRef.contains("@")) {
            log.warn("Invalid email recipient_ref for outbox notification tenant_id={} event_type={} correlation_id={}",
                    tenantId, eventType, correlationId);
            return;
        }

        EmailContent content = buildEmailContent(eventType, payload);
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, false, StandardCharsets.UTF_8.name());
            helper.setFrom(new InternetAddress(fromAddress, fromName, StandardCharsets.UTF_8.name()));
            helper.setTo(recipientRef.trim());
            helper.setSubject(content.subject());
            helper.setText(content.body(), false);
            mailSender.send(message);
            log.info("Sent SMTP email tenant_id={} event_type={} correlation_id={}", tenantId, eventType, correlationId);
        } catch (Exception ex) {
            throw new IllegalStateException("Gagal mengirim email SMTP untuk event " + eventType, ex);
        }
    }

    private EmailContent buildEmailContent(String eventType, Map<String, Object> payload) {
        return switch (eventType) {
            case "PASSWORD_RESET_LINK" -> {
                String resetUrl = String.valueOf(payload.getOrDefault("resetUrl", ""));
                String expiresAt = String.valueOf(payload.getOrDefault("expiresAt", ""));
                yield new EmailContent(
                        "[HRIS] Permintaan Reset Password",
                        "Halo,\n\nKami menerima permintaan reset password untuk akun HRIS Anda.\n"
                                + "Silakan buka tautan berikut untuk membuat password baru:\n"
                                + resetUrl + "\n\n"
                                + "Tautan ini berlaku sampai: " + expiresAt + "\n"
                                + "Jika Anda tidak merasa meminta reset password, abaikan email ini.\n"
                );
            }
            case "USER_INVITATION" -> {
                String onboardingUrl = String.valueOf(payload.getOrDefault("onboardingUrl", ""));
                String expiresAt = String.valueOf(payload.getOrDefault("expiresAt", ""));
                yield new EmailContent(
                        "[HRIS] Undangan Aktivasi Akun",
                        "Halo,\n\nAnda diundang untuk mengaktifkan akun HRIS Anda.\n"
                                + "Silakan buka tautan berikut untuk menyelesaikan onboarding:\n"
                                + onboardingUrl + "\n\n"
                                + "Undangan berlaku sampai: " + expiresAt + "\n"
                );
            }
            case "PAYSLIP_PUBLISHED" -> {
                String runCode = String.valueOf(payload.getOrDefault("runCode", ""));
                String essPath = String.valueOf(payload.getOrDefault("essPath", "/ess"));
                yield new EmailContent(
                        "[HRIS] Slip Gaji Tersedia",
                        "Halo,\n\nSlip gaji Anda untuk periode " + runCode + " sudah tersedia.\n"
                                + "Silakan login ke aplikasi ESS (" + essPath + ") untuk melihat detailnya.\n"
                );
            }
            default -> new EmailContent(
                    "[HRIS] Notifikasi Sistem (" + eventType + ")",
                    "Halo,\n\nTerdapat pembaruan notifikasi pada akun HRIS Anda (" + eventType + ").\n"
            );
        };
    }

    private record EmailContent(String subject, String body) {
    }
}
