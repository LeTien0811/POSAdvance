package com.example.GateWayFintech.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.session.data.redis.config.annotation.web.server.EnableRedisIndexedWebSession;
import org.springframework.web.server.session.CookieWebSessionIdResolver;
import org.springframework.web.server.session.WebSessionIdResolver;

/** Kích hoạt lưu WebSession của BFF Gateway vào Redis thay cho bộ nhớ cục bộ (Spring Boot 4.1). */
@Configuration
@EnableRedisIndexedWebSession
public class RedisSessionConfig {

    @Bean
    public WebSessionIdResolver webSessionIdResolver(@Value("${app.cookies.secure:false}") boolean secure) {
        CookieWebSessionIdResolver resolver = new CookieWebSessionIdResolver();
        // Giữ SESSION ở cấp hostname để dùng chung trên localhost:4200, :4201 và :8080 với SameSite=Lax.
        resolver.addCookieInitializer(builder -> builder.httpOnly(true).sameSite("Lax").path("/"));
        if (secure) resolver.addCookieInitializer(builder -> builder.secure(true));
        return resolver;
    }
}
