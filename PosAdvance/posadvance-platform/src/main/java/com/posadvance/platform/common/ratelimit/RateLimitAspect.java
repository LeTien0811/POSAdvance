package com.posadvance.platform.common.ratelimit;

import com.posadvance.platform.common.exception.RateLimitException;
import com.posadvance.platform.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Instant;
import java.util.Collections;
import java.util.Optional;
import java.util.UUID;

@Aspect
@Component
@Slf4j
@RequiredArgsConstructor
public class RateLimitAspect {

    private final Optional<StringRedisTemplate> redisTemplate;

    private static final String LUA_SCRIPT =
            "local key = KEYS[1]\n" +
            "local limit = tonumber(ARGV[1])\n" +
            "local period = tonumber(ARGV[2])\n" +
            "local now = tonumber(ARGV[3])\n" +
            "local clearBefore = now - period\n" +
            "\n" +
            "redis.call('ZREMRANGEBYSCORE', key, 0, clearBefore)\n" +
            "local currentRequests = redis.call('ZCARD', key)\n" +
            "\n" +
            "if currentRequests < limit then\n" +
            "    redis.call('ZADD', key, now, ARGV[4])\n" +
            "    redis.call('EXPIRE', key, period)\n" +
            "    return 1\n" +
            "else\n" +
            "    return 0\n" +
            "end";

    private final RedisScript<Long> rateLimitScript = new DefaultRedisScript<>(LUA_SCRIPT, Long.class);

    @Before("@annotation(rateLimit)")
    public void checkRateLimit(JoinPoint joinPoint, RateLimit rateLimit) {
        if (redisTemplate.isEmpty()) {
            throw new BusinessException("RATE_LIMIT_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
        }

        String identifier = getClientIdentifier();
        String key = String.format("rate:limit:posadvance:%s:%s", rateLimit.value(), identifier);

        long limit = rateLimit.limit();
        long period = rateLimit.period();
        long now = Instant.now().getEpochSecond();

        try {
            Long result = redisTemplate.get().execute(
                    rateLimitScript,
                    Collections.singletonList(key),
                    String.valueOf(limit),
                    String.valueOf(period),
                    String.valueOf(now),
                    UUID.randomUUID().toString()
            );

            if (result == null || (result != 0 && result != 1)) {
                throw new BusinessException("RATE_LIMIT_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
            }
            if (result == 0) {
                log.warn("Rate limit exceeded for action: {}", rateLimit.value());
                throw new RateLimitException(
                        String.format("Bạn đã vượt quá giới hạn lượt gọi hành động này (tối đa %d lần trong %d giây). Vui lòng thử lại sau.", limit, period)
                );
            }
        } catch (RateLimitException rle) {
            throw rle;
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("Rate limit Redis indisponible: {}", ex.getClass().getSimpleName());
            throw new BusinessException("RATE_LIMIT_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
        }
    }

    private String getClientIdentifier() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken jwtAuth && jwtAuth.isAuthenticated()) {
            return jwtAuth.getToken().getSubject();
        }

        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            return attributes.getRequest().getRemoteAddr();
        }

        return "anonymous";
    }
}
