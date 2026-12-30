package hris.hrms.masterpolicy.service;

import hris.hrms.masterpolicy.domain.MasterPolicyModels.ModuleToggleRow;
import hris.hrms.masterpolicy.repository.MasterPolicyRepository;
import hris.hrms.tenancy.TenantRlsService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Layanan penegakan {@code module_toggle} di backend (BR-MP-05)
 * untuk mendukung 4 skenario implementasi termasuk mode Payroll Only.
 */
@Service
public class ModuleAccessService {

    public static final List<String> STANDARD_MODULES = List.of(
            "master-policy",
            "employee",
            "shift",
            "attendance",
            "leave",
            "disciplinary",
            "exit-clearance",
            "payroll",
            "ess",
            "audit-versioning"
    );

    private final MasterPolicyRepository repository;
    private final TenantRlsService tenantRlsService;

    public ModuleAccessService(MasterPolicyRepository repository, TenantRlsService tenantRlsService) {
        this.repository = Objects.requireNonNull(repository);
        this.tenantRlsService = Objects.requireNonNull(tenantRlsService);
    }

    public Map<String, Boolean> getEnabledModules(long tenantId, Long companyId) {
        return tenantRlsService.executeInTenantTransaction(tenantId, () -> {
            Map<String, Boolean> result = new LinkedHashMap<>();
            for (String code : STANDARD_MODULES) {
                result.put(code, true);
            }
            List<ModuleToggleRow> rows = repository.listModuleToggles(tenantId, companyId);
            for (ModuleToggleRow row : rows) {
                result.put(row.moduleCode().toLowerCase(Locale.ROOT), row.enabled());
            }
            return Map.copyOf(result);
        });
    }

    public boolean isModuleEnabled(long tenantId, Long companyId, String moduleCode) {
        String key = moduleCode.trim().toLowerCase(Locale.ROOT);
        return Boolean.TRUE.equals(getEnabledModules(tenantId, companyId).getOrDefault(key, true));
    }

    public void requireModuleEnabled(long tenantId, Long companyId, String moduleCode) {
        if (!isModuleEnabled(tenantId, companyId, moduleCode)) {
            throw new AccessDeniedException("Modul '" + moduleCode + "' dinonaktifkan oleh konfigurasi tenant.");
        }
    }
}
