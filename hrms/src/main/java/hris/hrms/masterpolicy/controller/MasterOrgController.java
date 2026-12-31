package hris.hrms.masterpolicy.controller;

import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.masterpolicy.domain.MasterPolicyModels.*;
import hris.hrms.masterpolicy.dto.MasterPolicyDtos.*;
import hris.hrms.masterpolicy.service.MasterOrgService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Controller REST untuk master organisasi (`company`, `tax_office`, `site`, `org_unit`, `job_position`).
 */
@RestController
@RequestMapping("/api/v1/master")
public class MasterOrgController {

    private final MasterOrgService orgService;

    public MasterOrgController(MasterOrgService orgService) {
        this.orgService = Objects.requireNonNull(orgService);
    }

    @GetMapping("/companies")
    public List<CompanyRow> listCompanies(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return orgService.listCompanies(actor, sortBy, sortDir, page, size);
    }

    @GetMapping("/companies/{id}")
    public CompanyDetailResponse getCompany(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("id") long id
    ) {
        return orgService.getCompanyDetail(actor, id);
    }

    @PostMapping("/companies")
    public ResponseEntity<CompanyRow> createCompany(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CreateCompanyRequest request,
            HttpServletRequest http
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(orgService.createCompany(actor, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent")));
    }

    @PutMapping("/companies/{id}")
    public CompanyRow updateCompany(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("id") long id,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody UpdateCompanyRequest request,
            HttpServletRequest http
    ) {
        return orgService.updateCompany(actor, id, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
    }

    @PostMapping("/companies/{id}/deactivate")
    public ResponseEntity<Void> deactivateCompany(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("id") long id,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody DeactivateRequest request,
            HttpServletRequest http
    ) {
        orgService.deactivateCompany(actor, id, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/tax-offices")
    public List<TaxOfficeRow> listTaxOffices(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestParam(required = false) Long companyId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return orgService.listTaxOffices(actor, companyId, page, size);
    }

    @PostMapping("/tax-offices")
    public ResponseEntity<TaxOfficeRow> createTaxOffice(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CreateTaxOfficeRequest request,
            HttpServletRequest http
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(orgService.createTaxOffice(actor, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent")));
    }

    @GetMapping("/sites")
    public List<SiteRow> listSites(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestParam(required = false) Long companyId,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return orgService.listSites(actor, companyId, sortBy, sortDir, page, size);
    }

    @PostMapping("/sites")
    public ResponseEntity<SiteRow> createSite(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CreateSiteRequest request,
            HttpServletRequest http
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(orgService.createSite(actor, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent")));
    }

    @PutMapping("/sites/{id}")
    public SiteRow updateSite(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("id") long id,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody UpdateSiteRequest request,
            HttpServletRequest http
    ) {
        return orgService.updateSite(actor, id, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
    }

    @PostMapping("/sites/{id}/deactivate")
    public ResponseEntity<Void> deactivateSite(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("id") long id,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody DeactivateRequest request,
            HttpServletRequest http
    ) {
        orgService.deactivateSite(actor, id, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/sites/{id}/effective-tax-office")
    public TaxOfficeRow resolveEffectiveTaxOffice(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("id") long siteId
    ) {
        return orgService.resolveEffectiveTaxOffice(actor, siteId);
    }

    @GetMapping("/sites/{id}/umk")
    public List<SiteUmkRow> listSiteUmk(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("id") long siteId
    ) {
        return orgService.listSiteUmk(actor, siteId);
    }

    @PostMapping("/sites/{id}/umk")
    public ResponseEntity<SiteUmkRow> addSiteUmk(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("id") long siteId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CreateSiteUmkRequest request,
            HttpServletRequest http
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(orgService.addSiteUmk(actor, siteId, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent")));
    }

    @GetMapping("/org-units")
    public List<OrgUnitRow> listOrgUnits(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestParam(required = false) Long companyId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return orgService.listOrgUnits(actor, companyId, page, size);
    }

    @PostMapping("/org-units")
    public ResponseEntity<OrgUnitRow> createOrgUnit(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CreateOrgUnitRequest request,
            HttpServletRequest http
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(orgService.createOrgUnit(actor, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent")));
    }

    @PutMapping("/org-units/{id}")
    public OrgUnitRow updateOrgUnit(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("id") long id,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody UpdateOrgUnitRequest request,
            HttpServletRequest http
    ) {
        return orgService.updateOrgUnit(actor, id, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
    }

    @PostMapping("/org-units/{id}/deactivate")
    public ResponseEntity<Void> deactivateOrgUnit(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("id") long id,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody DeactivateRequest request,
            HttpServletRequest http
    ) {
        orgService.deactivateOrgUnit(actor, id, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/job-positions")
    public List<JobPositionRow> listJobPositions(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestParam(required = false) Long companyId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return orgService.listJobPositions(actor, companyId, page, size);
    }

    @PostMapping("/job-positions")
    public ResponseEntity<JobPositionRow> createJobPosition(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CreateJobPositionRequest request,
            HttpServletRequest http
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(orgService.createJobPosition(actor, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent")));
    }

    @PutMapping("/job-positions/{id}")
    public JobPositionRow updateJobPosition(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("id") long id,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody UpdateJobPositionRequest request,
            HttpServletRequest http
    ) {
        return orgService.updateJobPosition(actor, id, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
    }

    @PostMapping("/job-positions/{id}/deactivate")
    public ResponseEntity<Void> deactivateJobPosition(
            @AuthenticationPrincipal HrisSessionPrincipal actor,
            @PathVariable("id") long id,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody DeactivateRequest request,
            HttpServletRequest http
    ) {
        orgService.deactivateJobPosition(actor, id, request, idempotencyKey, http.getRemoteAddr(), http.getHeader("User-Agent"));
        return ResponseEntity.noContent().build();
    }
}
