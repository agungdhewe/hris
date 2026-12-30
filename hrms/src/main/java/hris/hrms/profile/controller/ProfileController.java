package hris.hrms.profile.controller;

import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.auth.dto.AuthDtos.MfaCodeRequest;
import hris.hrms.auth.dto.AuthDtos.MfaEnrollInitResponse;
import hris.hrms.auth.dto.AuthDtos.MfaVerifyResponse;
import hris.hrms.auth.dto.AuthDtos.NeutralMessageResponse;
import hris.hrms.auth.service.AuthService;
import hris.hrms.profile.dto.ProfileDtos.ChangePasswordRequest;
import hris.hrms.profile.dto.ProfileDtos.ProfilePhotoUploadResponse;
import hris.hrms.profile.dto.ProfileDtos.ProfileResponse;
import hris.hrms.profile.service.ProfileService;
import hris.hrms.profile.service.ProfileService.PhotoStream;
import hris.hrms.security.SecurityConfig;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Objects;
import java.util.UUID;

/**
 * Endpoint self-service Profil Saya ({@code /api/v1/profile/**}) khusus untuk user yang sedang login.
 */
@RestController
@RequestMapping("/api/v1/profile")
public class ProfileController {

    private static final String PENDING_SECRET_ATTR = "HRMS_PROFILE_PENDING_MFA_SECRET";

    private final ProfileService profileService;
    private final AuthService authService;

    public ProfileController(ProfileService profileService, AuthService authService) {
        this.profileService = Objects.requireNonNull(profileService);
        this.authService = Objects.requireNonNull(authService);
    }

    @GetMapping
    public ProfileResponse getProfile(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestParam(required = false) Long companyId
    ) {
        return profileService.getProfile(actor, companyId);
    }

    @PostMapping("/change-password")
    public NeutralMessageResponse changePassword(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody ChangePasswordRequest request,
            HttpServletRequest http
    ) {
        profileService.changePassword(actor, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
        return new NeutralMessageResponse("Password berhasil diperbarui.");
    }

    @PostMapping("/mfa/enroll/init")
    public MfaEnrollInitResponse initMfaEnroll(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            HttpSession session
    ) {
        MfaEnrollInitResponse response = authService.initMfaEnrollment(actor);
        session.setAttribute(PENDING_SECRET_ATTR, response.secretBase32());
        return response;
    }

    @PostMapping("/mfa/enroll/confirm")
    public MfaVerifyResponse confirmMfaEnroll(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @Valid @RequestBody MfaCodeRequest request,
            HttpServletRequest httpRequest
    ) {
        HttpSession session = httpRequest.getSession(false);
        String pendingSecret = session != null ? (String) session.getAttribute(PENDING_SECRET_ATTR) : null;
        HrisSessionPrincipal updated = authService.confirmMfaEnrollment(
                actor, pendingSecret, request.code(),
                httpRequest.getRemoteAddr(), httpRequest.getHeader("User-Agent")
        );
        if (session != null) {
            session.removeAttribute(PENDING_SECRET_ATTR);
            SecurityContext context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(new UsernamePasswordAuthenticationToken(
                    updated, null, SecurityConfig.toAuthorities(updated)));
            SecurityContextHolder.setContext(context);
            session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);
        }
        return new MfaVerifyResponse(true, "/");
    }

    @GetMapping("/photo")
    public ResponseEntity<InputStreamResource> streamPhoto(@AuthenticationPrincipal HrisSessionPrincipal actor) {
        PhotoStream photo = profileService.streamProfilePhoto(actor);
        MediaType mediaType = MediaType.parseMediaType(photo.mimeType());
        return ResponseEntity.ok()
                .contentType(mediaType)
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'; sandbox")
                .header(HttpHeaders.CACHE_CONTROL, "private, max-age=300")
                .body(new InputStreamResource(photo.stream()));
    }

    @PostMapping(value = "/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ProfilePhotoUploadResponse> uploadPhoto(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @RequestParam("file") MultipartFile file,
            HttpServletRequest http
    ) throws IOException {
        ProfilePhotoUploadResponse resp = profileService.uploadProfilePhoto(
                actor, file.getOriginalFilename(), file.getBytes(),
                idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent")
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(resp);
    }
}
