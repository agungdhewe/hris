package hris.hrms.auth.service;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Objects;
import java.util.Set;

/**
 * Pengelola index sekunder {@code user_sessions:{tenantId}:{userId}} di Redis
 * untuk mendukung instant revocation lintas namespace {@code hrms} dan {@code ess} (C-01).
 */
@Service
public class SessionRegistryService {

    private static final Duration SESSION_INDEX_TTL = Duration.ofHours(12);
    private static final String HRMS_SESSION_PREFIX = "hris:hrms:session:sessions:";
    private static final String ESS_SESSION_PREFIX = "hris:ess:session:sessions:";

    private final StringRedisTemplate redisTemplate;

    public SessionRegistryService(StringRedisTemplate redisTemplate) {
        this.redisTemplate = Objects.requireNonNull(redisTemplate);
    }

    /**
     * Mendaftarkan {@code sessionId} ke index sekunder Redis milik user agar pencabutan massal dapat dilakukan saat terminasi/reset password.
     *
     * @param tenantId  ID tenant user
     * @param userId    ID akun user
     * @param sessionId ID sesi Spring Session Redis
     */
    public void registerSession(long tenantId, long userId, String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        String key = userSessionsKey(tenantId, userId);
        redisTemplate.opsForSet().add(key, sessionId);
        redisTemplate.expire(key, SESSION_INDEX_TTL);
    }

    /**
     * Menghapus satu {@code sessionId} dari index sekunder Redis saat user logout normal.
     *
     * @param tenantId  ID tenant user
     * @param userId    ID akun user
     * @param sessionId ID sesi yang berakhir
     */
    public void unregisterSession(long tenantId, long userId, String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        redisTemplate.opsForSet().remove(userSessionsKey(tenantId, userId), sessionId);
    }

    /**
     * Mencabut seluruh sesi aktif user secara instan lintas namespace {@code hrms} dan {@code ess} (C-01),
     * dipanggil saat reset password, pembatalan onboarding, atau terminasi/exit karyawan.
     *
     * @param tenantId ID tenant user
     * @param userId   ID akun user
     */
    public void revokeAllUserSessions(long tenantId, long userId) {
        String key = userSessionsKey(tenantId, userId);
        Set<String> sessionIds = redisTemplate.opsForSet().members(key);
        if (sessionIds != null) {
            for (String sid : sessionIds) {
                // Hapus kunci sesi utama dan kunci expires pada kedua namespace agar efek pencabutan langsung berlaku pada request berikutnya
                redisTemplate.delete(HRMS_SESSION_PREFIX + sid);
                redisTemplate.delete(HRMS_SESSION_PREFIX + "expires:" + sid);
                redisTemplate.delete(ESS_SESSION_PREFIX + sid);
                redisTemplate.delete(ESS_SESSION_PREFIX + "expires:" + sid);
            }
        }
        redisTemplate.delete(key);
    }

    static String userSessionsKey(long tenantId, long userId) {
        return "user_sessions:" + tenantId + ":" + userId;
    }
}
