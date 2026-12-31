package hris.hrms.security;

import hris.hrms.auth.domain.HrisSessionPrincipal;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextImpl;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifikasi serialisasi round-trip {@link HrisSessionPrincipal} di dalam {@link SecurityContextImpl}
 * untuk menjamin sesi Redis tetap terbaca setelah restart aplikasi.
 */
class RedisSessionPersistenceTest {

    @Test
    void securityContextWithHrisSessionPrincipal_shouldSerializeAndDeserializeRoundTrip() throws Exception {
        HrisSessionPrincipal principal = new HrisSessionPrincipal(
                42L,
                1L,
                "DEMO-CORP",
                "sysadmin",
                List.of("SYSTEM_ADMIN", "HR_ADMIN"),
                true,
                false
        );
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                principal,
                null,
                List.of(
                        new SimpleGrantedAuthority("ROLE_AUTHENTICATED"),
                        new SimpleGrantedAuthority("ROLE_SYSTEM_ADMIN"),
                        new SimpleGrantedAuthority("ROLE_HR_ADMIN")
                )
        );
        SecurityContextImpl context = new SecurityContextImpl(auth);

        byte[] bytes;
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             ObjectOutputStream oos = new ObjectOutputStream(baos)) {
            oos.writeObject(context);
            bytes = baos.toByteArray();
        }

        SecurityContextImpl restored;
        try (ByteArrayInputStream bais = new ByteArrayInputStream(bytes);
             ObjectInputStream ois = new ObjectInputStream(bais)) {
            restored = (SecurityContextImpl) ois.readObject();
        }

        assertNotNull(restored.getAuthentication());
        assertInstanceOf(HrisSessionPrincipal.class, restored.getAuthentication().getPrincipal());
        HrisSessionPrincipal restoredPrincipal = (HrisSessionPrincipal) restored.getAuthentication().getPrincipal();
        assertEquals(principal, restoredPrincipal);
        assertTrue(restoredPrincipal.isFullyAuthenticated());
        assertEquals(3, restored.getAuthentication().getAuthorities().size());
    }
}
