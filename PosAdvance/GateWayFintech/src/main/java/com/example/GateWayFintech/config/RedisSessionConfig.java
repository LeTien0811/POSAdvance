package com.example.GateWayFintech.config;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.function.BiFunction;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.ReactiveRedisOperations;
import org.springframework.session.MapSession;
import org.springframework.session.config.ReactiveSessionRepositoryCustomizer;
import org.springframework.session.data.redis.ReactiveRedisIndexedSessionRepository;
import org.springframework.session.data.redis.RedisSessionMapper;
import org.springframework.session.data.redis.config.annotation.web.server.EnableRedisIndexedWebSession;
import org.springframework.web.server.session.CookieWebSessionIdResolver;
import org.springframework.web.server.session.WebSessionIdResolver;

import reactor.core.publisher.Mono;

/** Kích hoạt lưu WebSession của BFF Gateway vào Redis thay cho bộ nhớ cục bộ (Spring Boot 4.1). */
@Configuration
@EnableRedisIndexedWebSession
public class RedisSessionConfig {

    private static final Logger log = LoggerFactory.getLogger(RedisSessionConfig.class);

    @Bean
    public WebSessionIdResolver webSessionIdResolver(@Value("${app.cookies.secure:false}") boolean secure) {
        CookieWebSessionIdResolver resolver = new CookieWebSessionIdResolver();
        // Giữ SESSION ở cấp hostname để dùng chung trên localhost:4200, :4201 và :8080 với SameSite=Lax.
        resolver.addCookieInitializer(builder -> builder.httpOnly(true).sameSite("Lax").path("/"));
        if (secure) resolver.addCookieInitializer(builder -> builder.secure(true));
        return resolver;
    }

    /**
     * Session zombie (hash thiếu/sai kiểu creationTime do race
     * xóa-vs-save) làm RedisSessionMapper mặc định ném
     * IllegalStateException/ClassCastException và hỏng cả
     * findByPrincipalName của subject. Mapper an toàn bọc delegate
     * mặc định: gặp hash hỏng thì xóa trực tiếp key
     * &lt;namespace&gt;:sessions:&lt;id&gt; qua ReactiveRedisOperations
     * (không gọi deleteById của indexed repository để tránh vòng lặp
     * mapper), coi như không có session. Không bịa creationTime để
     * hồi sinh zombie, không log session id đầy đủ/token.
     * Chữ ký đã đối chiếu tài liệu/API Spring Session 4.x:
     * ReactiveRedisIndexedSessionRepository.setRedisSessionMapper(
     * BiFunction&lt;String, Map&lt;String, Object&gt;, Mono&lt;MapSession&gt;&gt;)
     * và getSessionRedisOperations() trả ReactiveRedisOperations.
     */
    @Bean
    public ReactiveSessionRepositoryCustomizer<ReactiveRedisIndexedSessionRepository>
            redisSessionRepositoryCustomizer(
                    @Value("${spring.session.redis.namespace:spring:session}") String namespace) {
        return repository -> repository.setRedisSessionMapper(
                new SafeRedisSessionMapper(repository.getSessionRedisOperations(), namespace));
    }

    static class SafeRedisSessionMapper
            implements BiFunction<String, Map<String, Object>, Mono<MapSession>> {

        private final RedisSessionMapper delegate = new RedisSessionMapper();
        private final ReactiveRedisOperations<String, Object> redisOperations;
        private final String namespace;

        SafeRedisSessionMapper(ReactiveRedisOperations<String, Object> redisOperations,
                String namespace) {
            this.redisOperations = redisOperations;
            this.namespace = namespace == null || namespace.isBlank()
                    ? "spring:session" : namespace.trim();
        }

        @Override
        public Mono<MapSession> apply(String sessionId, Map<String, Object> map) {
            return Mono.fromSupplier(() -> delegate.apply(sessionId, map))
                    .onErrorResume(ex -> {
                        if (!(ex instanceof IllegalStateException)
                                && !(ex instanceof ClassCastException)) {
                            return Mono.error(ex);
                        }
                        log.warn("corrupt-session-hash removed sessionHash={} type={}",
                                shortHash(sessionId), ex.getClass().getSimpleName());
                        return redisOperations
                                .delete(namespace + ":sessions:" + sessionId)
                                .then(Mono.<MapSession>empty())
                                .onErrorResume(deleteError -> {
                                    log.warn("corrupt-session-hash delete failed "
                                            + "sessionHash={} type={}",
                                            shortHash(sessionId),
                                            deleteError.getClass().getSimpleName());
                                    return Mono.empty();
                                });
                    });
        }

        private static String shortHash(String sessionId) {
            try {
                byte[] digest = MessageDigest.getInstance("SHA-256")
                        .digest(String.valueOf(sessionId)
                                .getBytes(StandardCharsets.UTF_8));
                return HexFormat.of().formatHex(digest).substring(0, 8);
            } catch (Exception ex) {
                return "unknown";
            }
        }
    }
}
