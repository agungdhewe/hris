package hris.hrms.security;

import hris.hrms.auth.controller.AuthPageController;
import hris.hrms.auth.service.AuthService;
import hris.hrms.auth.service.SessionRegistryService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Verifikasi TC-SEC-05: Mutasi POST tanpa CSRF token valid ditolak 403 Forbidden.
 */
@WebMvcTest(controllers = AuthPageController.class)
@Import(SecurityConfig.class)
class SecurityCsrfTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private SessionRegistryService sessionRegistryService;

    @Test
    void postWithoutCsrfTokenShouldReturn403Forbidden() throws Exception {
        mockMvc.perform(post("/login")
                        .param("username", "admin")
                        .param("password", "secret"))
                .andExpect(status().isForbidden());
    }
}
