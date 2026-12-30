package hris.hrms.profile.service;

import hris.hrms.audit.AuditEventRequest;
import hris.hrms.audit.AuditEventRequest.ActorType;
import hris.hrms.audit.AuditLogService;
import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.auth.repository.AuthRepository;
import hris.hrms.auth.service.PasswordPolicyValidator;
import hris.hrms.common.exception.ResourceNotFoundException;
import hris.hrms.common.idempotency.IdempotencyScope;
import hris.hrms.common.idempotency.IdempotencyService;
import hris.hrms.common.idempotency.IdempotencyService.IdempotencyResult;
import hris.hrms.config.CorrelationIdFilter;
import hris.hrms.employee.port.DocumentStoragePort;
import hris.hrms.employee.port.MalwareScannerPort;
import hris.hrms.employee.repository.EmployeeRepository;
import hris.hrms.employee.service.FileValidationUtil;
import hris.hrms.masterpolicy.dto.MasterPolicyDtos.CompanySummary;
import hris.hrms.masterpolicy.dto.MasterPolicyDtos.UiContextResponse;
import hris.hrms.masterpolicy.service.UiContextService;
import hris.hrms.profile.dto.ProfileDtos.ChangePasswordRequest;
import hris.hrms.profile.dto.ProfileDtos.ProfilePhotoUploadResponse;
import hris.hrms.profile.dto.ProfileDtos.ProfileResponse;
import hris.hrms.profile.repository.ProfileRepository;
import hris.hrms.profile.repository.ProfileRepository.ProfilePhotoRow;
import hris.hrms.profile.repository.ProfileRepository.UserProfileAccount;
import hris.hrms.tenancy.TenantRlsService;
import org.slf4j.MDC;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.io.InputStream;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
public class ProfileService {

    private final ProfileRepository profileRepository;
    private final AuthRepository authRepository;
    private final EmployeeRepository employeeRepository;
    private final UiContextService uiContextService;
    private final PasswordPolicyValidator passwordPolicyValidator;
    private final PasswordEncoder passwordEncoder;
    private final DocumentStoragePort storagePort;
    private final MalwareScannerPort malwareScanner;
    private final TenantRlsService tenantRlsService;
    private final IdempotencyService idempotencyService;
    private final AuditLogService auditLogService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public ProfileService(
            ProfileRepository profileRepository,
            AuthRepository authRepository,
            EmployeeRepository employeeRepository,
            UiContextService uiContextService,
            PasswordPolicyValidator passwordPolicyValidator,
            PasswordEncoder passwordEncoder,
            DocumentStoragePort storagePort,
            MalwareScannerPort malwareScanner,
            TenantRlsService tenantRlsService,
            IdempotencyService idempotencyService,
            AuditLogService auditLogService,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.profileRepository = Objects.requireNonNull(profileRepository);
        this.authRepository = Objects.requireNonNull(authRepository);
        this.employeeRepository = Objects.requireNonNull(employeeRepository);
        this.uiContextService = Objects.requireNonNull(uiContextService);
        this.passwordPolicyValidator = Objects.requireNonNull(passwordPolicyValidator);
        this.passwordEncoder = Objects.requireNonNull(passwordEncoder);
        this.storagePort = Objects.requireNonNull(storagePort);
        this.malwareScanner = Objects.requireNonNull(malwareScanner);
        this.tenantRlsService = Objects.requireNonNull(tenantRlsService);
        this.idempotencyService = Objects.requireNonNull(idempotencyService);
        this.auditLogService = Objects.requireNonNull(auditLogService);
        this.objectMapper = Objects.requireNonNull(objectMapper);
        this.clock = Objects.requireNonNull(clock);
    }

    public record PhotoStream(String mimeType, String originalFilename, InputStream stream) {
    }

    public ProfileResponse getProfile(HrisSessionPrincipal actor, Long requestedCompanyId) {
        UiContextResponse ctx = uiContextService.getUiContext(actor, requestedCompanyId);
        String activeCompanyName = ctx.allowedCompanies().stream()
                .filter(c -> Objects.equals(c.id(), ctx.activeCompanyId()))
                .map(CompanySummary::name)
                .findFirst()
                .orElse("-");

        return new ProfileResponse(
                actor.userId(),
                ctx.user().username(),
                ctx.user().fullName(),
                ctx.user().email(),
                ctx.user().roles(),
                ctx.user().mfaEnabled(),
                ctx.user().hasProfilePhoto(),
                ctx.activeCompanyId(),
                activeCompanyName,
                ctx.allowedCompanies()
        );
    }

    public void changePassword(
            HrisSessionPrincipal actor,
            ChangePasswordRequest request,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        if (!request.newPassword().equals(request.confirmPassword())) {
            throw new IllegalArgumentException("Konfirmasi password baru tidak cocok.");
        }
        passwordPolicyValidator.validateForRoles(request.newPassword(), actor.roles());

        tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/profile/change-password",
                    actor.userId() + ":change-password",
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        UserProfileAccount user = profileRepository.findUserAccount(actor.tenantId(), actor.userId())
                                .orElseThrow(() -> new ResourceNotFoundException("Akun pengguna tidak ditemukan."));
                        if (!passwordEncoder.matches(request.currentPassword(), user.passwordHash())) {
                            throw new IllegalArgumentException("Password saat ini tidak sesuai.");
                        }
                        Instant now = Instant.now(clock);
                        String newHash = passwordEncoder.encode(request.newPassword());
                        authRepository.updatePasswordHash(actor.tenantId(), actor.userId(), newHash, now);

                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(), null, ActorType.USER, actor.userId(),
                                primaryRole(actor), null, "PASSWORD_CHANGED",
                                "user_account", String.valueOf(actor.userId()),
                                null, Map.of("username", actor.username()),
                                null, ipAddress, userAgent, correlationId()
                        ));
                        return new IdempotencyResult(200, "{\"changed\":true}", false);
                    }
            );
            return null;
        });
    }

    public ProfilePhotoUploadResponse uploadProfilePhoto(
            HrisSessionPrincipal actor,
            String originalFilename,
            byte[] bytes,
            UUID idempotencyKey,
            String ipAddress,
            String userAgent
    ) {
        FileValidationUtil.ValidatedFile validated = FileValidationUtil.validate("PROFILE_PHOTO", bytes);
        String safeFilename = (originalFilename != null && !originalFilename.isBlank())
                ? originalFilename.replaceAll("[^A-Za-z0-9._-]", "_")
                : "profile-photo";

        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            IdempotencyResult result = idempotencyService.execute(
                    idempotencyKey,
                    "POST /api/v1/profile/photo",
                    actor.userId() + "|" + safeFilename + "|" + validated.sizeBytes(),
                    IdempotencyScope.MASTER_MUTATION,
                    () -> {
                        UserProfileAccount user = profileRepository.findUserAccount(actor.tenantId(), actor.userId())
                                .orElseThrow(() -> new ResourceNotFoundException("Akun pengguna tidak ditemukan."));
                        long personId = profileRepository.ensurePersonForUser(
                                actor.tenantId(), actor.userId(), user.fullName(), user.email());

                        Instant now = Instant.now(clock);
                        profileRepository.softDeleteExistingProfilePhotos(actor.tenantId(), personId, actor.userId(), now);

                        MalwareScannerPort.ScanStatus scanStatus = malwareScanner.scan(bytes, validated.detectedMimeType());
                        String storageKey = actor.tenantId() + "/" + UUID.randomUUID();
                        storagePort.putObject(storageKey, bytes, validated.detectedMimeType());

                        long docId = employeeRepository.insertDocument(
                                actor.tenantId(), personId, null, "PROFILE_PHOTO", storageKey,
                                safeFilename, validated.detectedMimeType(), validated.sizeBytes(),
                                scanStatus.name(), false, actor.userId(), now
                        );

                        auditLogService.record(new AuditEventRequest(
                                actor.tenantId(), null, ActorType.USER, actor.userId(),
                                primaryRole(actor), null, "PROFILE_PHOTO_UPDATED",
                                "person_document", String.valueOf(docId),
                                null, Map.of("mimeType", validated.detectedMimeType(), "sizeBytes", validated.sizeBytes()),
                                null, ipAddress, userAgent, correlationId()
                        ));
                        ProfilePhotoUploadResponse resp = new ProfilePhotoUploadResponse(
                                docId, validated.detectedMimeType(), validated.sizeBytes(), scanStatus.name());
                        return new IdempotencyResult(201, toJson(resp), false);
                    }
            );
            return fromJson(result.responseBodyJson(), ProfilePhotoUploadResponse.class);
        });
    }

    public PhotoStream streamProfilePhoto(HrisSessionPrincipal actor) {
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            UserProfileAccount user = profileRepository.findUserAccount(actor.tenantId(), actor.userId())
                    .orElseThrow(() -> new ResourceNotFoundException("Akun pengguna tidak ditemukan."));
            if (user.personId() == null) {
                throw new ResourceNotFoundException("Foto profil belum tersedia.");
            }
            ProfilePhotoRow photo = profileRepository.findLatestProfilePhoto(actor.tenantId(), user.personId())
                    .orElseThrow(() -> new ResourceNotFoundException("Foto profil belum tersedia."));
            if (!"CLEAN".equals(photo.scanStatus())) {
                throw new ResourceNotFoundException("Foto profil belum lolos pemindaian keamanan.");
            }
            InputStream stream = storagePort.getObjectStream(photo.storageKey());
            return new PhotoStream(photo.mimeType(), photo.originalFilename(), stream);
        });
    }

    private static String primaryRole(HrisSessionPrincipal actor) {
        return actor.roles().isEmpty() ? "UNKNOWN" : actor.roles().getFirst();
    }

    private static String correlationId() {
        String id = MDC.get(CorrelationIdFilter.MDC_KEY);
        return id != null ? id : UUID.randomUUID().toString();
    }

    private String toJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception ex) {
            throw new IllegalStateException("Gagal serialisasi JSON.", ex);
        }
    }

    private <T> T fromJson(String json, Class<T> clazz) {
        try {
            return objectMapper.readValue(json, clazz);
        } catch (Exception ex) {
            throw new IllegalStateException("Gagal deserialisasi JSON.", ex);
        }
    }
}
