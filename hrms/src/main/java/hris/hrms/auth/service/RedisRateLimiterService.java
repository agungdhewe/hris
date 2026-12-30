package hris.hrms.auth.service;

import hris.hrms.common.exception.RateLimitExceededException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Objects;

/**
 * Rate limiter dan lockout sementara berbasis Redis untuk endpoint login dan publik.
 */
@Service
public class RedisRateLimiterService {

    private final StringRedisTemplate redisTemplate;

    public RedisRateLimiterService(StringRedisTemplate redisTemplate) {
        this.redisTemplate = Objects.requireNonNull(redisTemplate);
    }

    public void checkRateLimit(String bucketKey, int maxRequests, Duration window) {
        String key = "hris:ratelimit:" + bucketKey;
        Long count = redisTemplate.opsForValue().increment(key);
        if (count != null && count == 1L) {
            redisTemplate.expire(key, window);
        }
        if (count != null && count > maxRequests) {
            Long ttl = redisTemplate.getExpire(key);
            long retryAfter = (ttl != null && ttl > 0) ? ttl : window.toSeconds();
            throw new RateLimitExceededException(
                    "Terlalu banyak permintaan. Silakan coba lagi nanti.",
                    retryAfter
            );
        }
    }

    public boolean isLoginLocked(String loginKey) {
        String lockKey = "hris:auth:lock:" + loginKey;
        return Boolean.TRUE.equals(redisTemplate.hasKey(lockKey));
    }

    public void recordLoginFailure(String loginKey, int maxAttempts, Duration lockoutDuration) {
        String attemptKey = "hris:auth:fail:" + loginKey;
        Long attempts = redisTemplate.opsForValue().increment(attemptKey);
        if (attempts != null && attempts == 1L) {
            redisTemplate.expire(attemptKey, lockoutDuration);
        }
        if (attempts != null && attempts >= maxAttempts) {
            redisTemplate.opsForValue().set("hris:auth:lock:" + loginKey, "1", lockoutDuration);
        }
    }

    public void clearLoginFailures(String loginKey) {
        redisTemplate.delete("hris:auth:fail:" + loginKey);
        redisTemplate.delete("hris:auth:lock:" + loginKey);
    }
}
