package hris.hrms.security;

import hris.hrms.auth.domain.HrisSessionPrincipal;
import hris.hrms.auth.service.AuthService;
import hris.hrms.auth.service.SessionRegistryService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.ArrayList;
import java.util.List;

/**
 * Konfigurasi keamanan HRMS: stateful Redis session, Argon2id, MFA wajib untuk role berprivilese tinggi,
 * cookie HttpOnly+SameSite=Lax, CSRF aktif, dan security headers ketat.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private static final String CSP_POLICY =
            "default-src 'self'; "
                    + "script-src 'self'; "
                    + "style-src 'self'; "
                    + "img-src 'self' data:; "
                    + "font-src 'self'; "
                    + "object-src 'none'; "
                    + "frame-ancestors 'none'; "
                    + "base-uri 'self'; "
                    + "form-action 'self'";

    @Bean
    public PasswordEncoder passwordEncoder() {
        return Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();
    }

    @Bean
    public AuthenticationProvider hrisAuthenticationProvider(AuthService authService) {
        return new AuthenticationProvider() {
            @Override
            public Authentication authenticate(Authentication authentication) throws AuthenticationException {
                String username = authentication.getName();
                String rawPassword = authentication.getCredentials() != null
                        ? authentication.getCredentials().toString()
                        : "";

                HttpServletRequest request = currentRequest();
                String tenantCode = request != null ? request.getParameter("tenant_code") : null;
                String ip = request != null ? request.getRemoteAddr() : null;
                String userAgent = request != null ? request.getHeader("User-Agent") : null;

                HrisSessionPrincipal principal = authService.authenticate(
                        tenantCode, username, rawPassword, ip, userAgent
                );
                return new UsernamePasswordAuthenticationToken(
                        principal, null, toAuthorities(principal)
                );
            }

            @Override
            public boolean supports(Class<?> authentication) {
                return UsernamePasswordAuthenticationToken.class.isAssignableFrom(authentication);
            }
        };
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            AuthenticationProvider hrisAuthenticationProvider,
            SessionRegistryService sessionRegistryService
    ) throws Exception {
        return http
                .authenticationProvider(hrisAuthenticationProvider)
                .addFilterAfter(new TenantSessionFilter(), UsernamePasswordAuthenticationFilter.class)
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                "/login",
                                "/onboarding",
                                "/forgot-password",
                                "/reset-password",
                                "/api/v1/public/**",
                                "/error",
                                "/css/**",
                                "/js/**",
                                "/actuator/health/**"
                        ).permitAll()
                        .requestMatchers("/mfa/enroll", "/api/v1/auth/mfa/enroll/**").hasRole("MFA_ENROLL_REQUIRED")
                        .requestMatchers("/mfa/verify", "/api/v1/auth/mfa/verify").hasRole("MFA_VERIFY_REQUIRED")
                        .requestMatchers("/api/v1/admin/invitations/**").hasAnyRole("SYSTEM_ADMIN", "HR_ADMIN")
                        .anyRequest().hasRole("AUTHENTICATED")
                )
                .formLogin(form -> form
                        .loginPage("/login")
                        .successHandler((request, response, authentication) -> {
                            HttpSession session = request.getSession(false);
                            if (authentication.getPrincipal() instanceof HrisSessionPrincipal principal) {
                                if (session != null) {
                                    sessionRegistryService.registerSession(
                                            principal.tenantId(), principal.userId(), session.getId()
                                    );
                                }
                                if (principal.mfaEnrollmentRequired()) {
                                    response.sendRedirect("/mfa/enroll");
                                    return;
                                }
                                if (!principal.mfaVerified()) {
                                    response.sendRedirect("/mfa/verify");
                                    return;
                                }
                            }
                            response.sendRedirect("/");
                        })
                        .permitAll()
                )
                .logout(logout -> logout
                        .addLogoutHandler((request, response, authentication) -> {
                            HttpSession session = request.getSession(false);
                            if (session != null && authentication != null
                                    && authentication.getPrincipal() instanceof HrisSessionPrincipal principal) {
                                sessionRegistryService.unregisterSession(
                                        principal.tenantId(), principal.userId(), session.getId()
                                );
                            }
                        })
                        .logoutSuccessUrl("/login?logout")
                        .invalidateHttpSession(true)
                        .deleteCookies("HRMS_SESSION")
                )
                .csrf(Customizer.withDefaults())
                .headers(headers -> headers
                        .contentTypeOptions(Customizer.withDefaults())
                        .contentSecurityPolicy(csp -> csp.policyDirectives(CSP_POLICY))
                        .referrerPolicy(referrer -> referrer
                                .policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                        .frameOptions(frame -> frame.deny())
                )
                .build();
    }

    public static List<GrantedAuthority> toAuthorities(HrisSessionPrincipal principal) {
        if (principal.mfaEnrollmentRequired()) {
            return List.of(new SimpleGrantedAuthority("ROLE_MFA_ENROLL_REQUIRED"));
        }
        if (!principal.mfaVerified()) {
            return List.of(new SimpleGrantedAuthority("ROLE_MFA_VERIFY_REQUIRED"));
        }
        List<GrantedAuthority> authorities = new ArrayList<>();
        authorities.add(new SimpleGrantedAuthority("ROLE_AUTHENTICATED"));
        for (String role : principal.roles()) {
            authorities.add(new SimpleGrantedAuthority("ROLE_" + role));
        }
        return List.copyOf(authorities);
    }

    private static HttpServletRequest currentRequest() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            return attrs.getRequest();
        }
        return null;
    }
}
