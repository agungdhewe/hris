package hris.hrms.security;

import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.tenancy.TenantContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Mengisi {@link TenantContext} dari {@link HrisSessionPrincipal} pada setiap request terautentikasi.
 */
public class TenantSessionFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof HrisSessionPrincipal principal) {
            TenantContext.setTenantId(principal.tenantId());
        }
        filterChain.doFilter(request, response);
    }
}
