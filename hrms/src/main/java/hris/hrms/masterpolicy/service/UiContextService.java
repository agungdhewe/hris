package hris.hrms.masterpolicy.service;

import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.config.HrisAppProperties;
import hris.hrms.masterpolicy.dto.MasterPolicyDtos.CompanySummary;
import hris.hrms.masterpolicy.dto.MasterPolicyDtos.UiContextResponse;
import hris.hrms.masterpolicy.dto.MasterPolicyDtos.UiUserSummary;
import hris.hrms.masterpolicy.repository.MasterPolicyRepository;
import hris.hrms.masterpolicy.repository.MasterPolicyRepository.UserUiInfo;
import hris.hrms.rbac.dto.RbacDtos.MenuPermissionFlags;
import hris.hrms.rbac.service.MenuPermissionService;
import hris.hrms.tenancy.TenantRlsService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.lang.Nullable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Layanan konteks UI shell (judul/versi dari env, profil ringkas user, dan company scoping anti-IDOR).
 */
@Service
public class UiContextService {

    private final MasterPolicyRepository repository;
    private final ModuleAccessService moduleAccessService;
    private final TenantRlsService tenantRlsService;
    private final HrisAppProperties properties;
    private final @Nullable MenuPermissionService menuPermissionService;

    public UiContextService(
            MasterPolicyRepository repository,
            ModuleAccessService moduleAccessService,
            TenantRlsService tenantRlsService,
            HrisAppProperties properties
    ) {
        this(repository, moduleAccessService, tenantRlsService, properties, null);
    }

    @Autowired
    public UiContextService(
            MasterPolicyRepository repository,
            ModuleAccessService moduleAccessService,
            TenantRlsService tenantRlsService,
            HrisAppProperties properties,
            @Nullable MenuPermissionService menuPermissionService
    ) {
        this.repository = Objects.requireNonNull(repository);
        this.moduleAccessService = Objects.requireNonNull(moduleAccessService);
        this.tenantRlsService = Objects.requireNonNull(tenantRlsService);
        this.properties = Objects.requireNonNull(properties);
        this.menuPermissionService = menuPermissionService;
    }

    public UiContextResponse getUiContext(HrisSessionPrincipal actor, Long requestedCompanyId) {
        return tenantRlsService.executeInTenantTransaction(actor.tenantId(), () -> {
            List<CompanySummary> allowedCompanies = repository.findAllowedCompaniesForUser(actor.tenantId(), actor.userId());
            Long activeCompanyId = resolveAndValidateActiveCompanyId(allowedCompanies, requestedCompanyId);
            UserUiInfo userInfo = repository.findUserUiInfo(actor.tenantId(), actor.userId());
            int siteCount = repository.countActiveSites(actor.tenantId());
            Map<String, Boolean> modules = moduleAccessService.getEnabledModules(actor.tenantId(), activeCompanyId);
            Map<String, MenuPermissionFlags> menuPermissions = menuPermissionService != null
                    ? menuPermissionService.getEffectiveMenuPermissions(actor.tenantId(), actor.roles())
                    : Map.of();

            return new UiContextResponse(
                    properties.info().title(),
                    properties.info().version(),
                    actor.tenantId(),
                    actor.tenantCode(),
                    new UiUserSummary(
                            userInfo.username(),
                            userInfo.fullName(),
                            userInfo.email(),
                            actor.roles(),
                            userInfo.mfaEnabled(),
                            userInfo.hasProfilePhoto()
                    ),
                    allowedCompanies,
                    allowedCompanies.size(),
                    activeCompanyId,
                    siteCount,
                    allowedCompanies.size() > 1,
                    siteCount > 1,
                    modules,
                    actor.roles(),
                    menuPermissions
            );
        });
    }

    public long validateCompanyAccess(long tenantId, long userId, long requestedCompanyId) {
        return tenantRlsService.executeInTenantTransaction(tenantId, () -> {
            List<CompanySummary> allowed = repository.findAllowedCompaniesForUser(tenantId, userId);
            return resolveAndValidateActiveCompanyId(allowed, requestedCompanyId);
        });
    }

    private static Long resolveAndValidateActiveCompanyId(List<CompanySummary> allowedCompanies, Long requestedCompanyId) {
        if (requestedCompanyId != null) {
            boolean permitted = allowedCompanies.stream().anyMatch(c -> c.id() == requestedCompanyId);
            if (!permitted) {
                throw new AccessDeniedException("Anda tidak memiliki akses ke companyId=" + requestedCompanyId);
            }
            return requestedCompanyId;
        }
        return allowedCompanies.isEmpty() ? null : allowedCompanies.getFirst().id();
    }
}
