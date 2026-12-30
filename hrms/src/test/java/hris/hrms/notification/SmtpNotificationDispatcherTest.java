package hris.hrms.notification;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSender;

import java.util.Map;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class SmtpNotificationDispatcherTest {

    @Test
    void shouldSendPasswordResetEmailViaJavaMailSender() throws Exception {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        MimeMessage mimeMessage = new MimeMessage(Session.getInstance(new Properties()));
        when(mailSender.createMimeMessage()).thenReturn(mimeMessage);

        SmtpNotificationDispatcher dispatcher = new SmtpNotificationDispatcher(
                mailSender, "no-reply@hris.local", "HRIS Dev");
        dispatcher.dispatch(
                1L,
                "PASSWORD_RESET_LINK",
                "EMAIL",
                "budi.hr@test.local",
                Map.of("resetUrl", "http://localhost:8080/reset-password?token=abc", "expiresAt", "2026-12-30T19:05:25Z"),
                "corr-1"
        );

        verify(mailSender, times(1)).send(any(MimeMessage.class));
        assertEquals("[HRIS] Permintaan Reset Password", mimeMessage.getSubject());
        assertTrue(mimeMessage.getContent().toString().contains("http://localhost:8080/reset-password?token=abc"));
    }
}
