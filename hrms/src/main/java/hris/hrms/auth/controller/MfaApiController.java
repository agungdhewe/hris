package hris.hrms.auth.controller;

import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.auth.dto.AuthDtos.MfaCodeRequest;
import hris.hrms.auth.dto.AuthDtos.MfaEnrollInitResponse;
import hris.hrms.auth.dto.AuthDtos.MfaVerifyResponse;
import hris.hrms.auth.service.AuthService;
import hris.hrms.security.SecurityConfig;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;

/**
 * Endpoint API MFA TOTP (setup awal & verifikasi saat login).
 */
@RestController
@RequestMapping("/api/v1/auth/mfa")
public class MfaApiController {

    private static final String PENDING_SECRET_ATTR = "HRMS_PENDING_MFA_SECRET";

    private final AuthService authService;

    public MfaApiController(AuthService authService) {
        this.authService = Objects.requireNonNull(authService);
    }

    @PostMapping("/enroll/init")
    public MfaEnrollInitResponse initEnroll(
            @AuthenticationPrincipal HrisSessionPrincipal principal,
            HttpSession session
    ) {
        MfaEnrollInitResponse response = authService.initMfaEnrollment(principal);
        session.setAttribute(PENDING_SECRET_ATTR, response.secretBase32());
        return response;
    }

    @PostMapping("/enroll/confirm")
    public MfaVerifyResponse confirmEnroll(
            @AuthenticationPrincipal HrisSessionPrincipal principal,
            @Valid @RequestBody MfaCodeRequest request,
            HttpServletRequest httpRequest
    ) {
        HttpSession session = httpRequest.getSession(false);
        String pendingSecret = session != null ? (String) session.getAttribute(PENDING_SECRET_ATTR) : null;
        HrisSessionPrincipal updated = authService.confirmMfaEnrollment(
                principal, pendingSecret, request.code(),
                httpRequest.getRemoteAddr(), httpRequest.getHeader("User-Agent")
        );
        if (session != null) {
            session.removeAttribute(PENDING_SECRET_ATTR);
        }
        upgradeSecurityContext(updated, httpRequest);
        return new MfaVerifyResponse(true, "/");
    }

    @PostMapping("/verify")
    public MfaVerifyResponse verify(
            @AuthenticationPrincipal HrisSessionPrincipal principal,
            @Valid @RequestBody MfaCodeRequest request,
            HttpServletRequest httpRequest
    ) {
        HrisSessionPrincipal updated = authService.verifyMfaCode(
                principal, request.code(),
                httpRequest.getRemoteAddr(), httpRequest.getHeader("User-Agent")
        );
        upgradeSecurityContext(updated, httpRequest);
        return new MfaVerifyResponse(true, "/");
    }

    private static void upgradeSecurityContext(HrisSessionPrincipal updated, HttpServletRequest request) {
        UsernamePasswordAuthenticationToken newAuth = new UsernamePasswordAuthenticationToken(
                updated, null, SecurityConfig.toAuthorities(updated)
        );
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(newAuth);
        SecurityContextHolder.setContext(context);
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);
        }
    }
}
