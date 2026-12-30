package hris.hrms.auth.controller;

import hris.hrms.auth.service.AuthService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.util.Objects;

/**
 * Controller halaman Thymeleaf shell untuk autentikasi, onboarding, reset password, dan MFA.
 */
@Controller
public class AuthPageController {

    private final AuthService authService;

    public AuthPageController(AuthService authService) {
        this.authService = Objects.requireNonNull(authService);
    }

    @GetMapping("/login")
    public String login(Model model) {
        model.addAttribute("singleTenantMode", authService.isSingleTenantMode());
        return "login";
    }

    @GetMapping("/")
    public String index() {
        return "index";
    }

    @GetMapping("/onboarding")
    public String onboarding() {
        return "onboarding";
    }

    @GetMapping("/forgot-password")
    public String forgotPassword(Model model) {
        model.addAttribute("singleTenantMode", authService.isSingleTenantMode());
        return "forgot-password";
    }

    @GetMapping("/reset-password")
    public String resetPassword() {
        return "reset-password";
    }

    @GetMapping("/mfa/enroll")
    public String mfaEnroll() {
        return "mfa-enroll";
    }

    @GetMapping("/mfa/verify")
    public String mfaVerify() {
        return "mfa-verify";
    }
}
