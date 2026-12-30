package hris.hrms.auth.controller;

import hris.hrms.auth.dto.AuthDtos.ForgotPasswordRequest;
import hris.hrms.auth.dto.AuthDtos.NeutralMessageResponse;
import hris.hrms.auth.dto.AuthDtos.OnboardingCompleteResponse;
import hris.hrms.auth.dto.AuthDtos.OnboardingTokenValidationResponse;
import hris.hrms.auth.dto.AuthDtos.ResetPasswordRequest;
import hris.hrms.auth.dto.OnboardingCompleteRequest;
import hris.hrms.auth.service.PasswordResetService;
import hris.hrms.auth.service.RedisRateLimiterService;
import hris.hrms.auth.service.UserInvitationService;
import hris.hrms.config.HrisAppProperties;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.Objects;
import java.util.UUID;

/**
 * Endpoint publik terproteksi rate-limit Redis untuk aktivasi undangan dan lupa/reset password.
 */
@RestController
@RequestMapping("/api/v1/public")
public class PublicAuthController {

    private final UserInvitationService invitationService;
    private final PasswordResetService passwordResetService;
    private final RedisRateLimiterService rateLimiter;
    private final HrisAppProperties properties;

    public PublicAuthController(
            UserInvitationService invitationService,
            PasswordResetService passwordResetService,
            RedisRateLimiterService rateLimiter,
            HrisAppProperties properties
    ) {
        this.invitationService = Objects.requireNonNull(invitationService);
        this.passwordResetService = Objects.requireNonNull(passwordResetService);
        this.rateLimiter = Objects.requireNonNull(rateLimiter);
        this.properties = Objects.requireNonNull(properties);
    }

    @GetMapping("/onboarding/validate")
    public OnboardingTokenValidationResponse validateOnboardingToken(
            @RequestParam("token") String token,
            HttpServletRequest httpRequest
    ) {
        enforcePublicRateLimit("onboarding_validate", httpRequest);
        return invitationService.validateOnboardingToken(token);
    }

    @PostMapping("/onboarding/complete")
    public ResponseEntity<OnboardingCompleteResponse> completeOnboarding(
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody OnboardingCompleteRequest request,
            HttpServletRequest httpRequest
    ) {
        enforcePublicRateLimit("onboarding_complete", httpRequest);
        OnboardingCompleteResponse response = invitationService.completeOnboarding(
                request, idempotencyKey,
                httpRequest.getRemoteAddr(), httpRequest.getHeader("User-Agent")
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/password-reset/request")
    public NeutralMessageResponse requestPasswordReset(
            @Valid @RequestBody ForgotPasswordRequest request,
            HttpServletRequest httpRequest
    ) {
        enforcePublicRateLimit("password_reset_request", httpRequest);
        return passwordResetService.requestReset(
                request, httpRequest.getRemoteAddr(), httpRequest.getHeader("User-Agent")
        );
    }

    @PostMapping("/password-reset/confirm")
    public NeutralMessageResponse confirmPasswordReset(
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody ResetPasswordRequest request,
            HttpServletRequest httpRequest
    ) {
        enforcePublicRateLimit("password_reset_confirm", httpRequest);
        passwordResetService.confirmReset(
                request, idempotencyKey,
                httpRequest.getRemoteAddr(), httpRequest.getHeader("User-Agent")
        );
        return new NeutralMessageResponse("Password berhasil diperbarui.");
    }

    private void enforcePublicRateLimit(String bucket, HttpServletRequest request) {
        int max = properties.security().publicRateLimitMaxRequests();
        Duration window = Duration.ofSeconds(properties.security().publicRateLimitWindowSeconds());
        rateLimiter.checkRateLimit(bucket + ":" + request.getRemoteAddr(), max, window);
    }
}
