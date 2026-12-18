package com.example.GateWayFintech.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;

/**
 * Same-origin authenticated BFF CHAT allowlist; never expose internal worker or
 * Core delegation endpoints.
 */
@Configuration
@ConditionalOnProperty(name = "app.machine.chat.enabled", havingValue = "true")
public class MachineChatRoutesConfig {
        @Bean
        public RouteLocator machineChatRoutes(RouteLocatorBuilder builder,
                        @Value("${gateway.machine-uri:}") String machineUri) {
                if (machineUri == null || machineUri.isBlank()) {
                        throw new IllegalStateException("Missing gateway.machine-uri for CHAT routes");
                }
                return builder.routes()
                                .route("machine-chat-read", r -> r.order(-50).method(HttpMethod.GET).and().path(
                                                "/api/v1/runtime/availability", "/api/v1/conversations",
                                                "/api/v1/conversations/{id}", "/api/v1/conversations/{id}/messages",
                                                "/api/v1/ai/requests", "/api/v1/ai/requests/{id}",
                                                "/api/v1/ai/requests/{id}/result")
                                                .filters(f -> f.removeRequestHeader("Authorization").tokenRelay()
                                                                .removeRequestHeader("Cookie"))
                                                .uri(machineUri))
                                .route("machine-chat-write", r -> r.order(-50).method(HttpMethod.POST).and().path(
                                                "/api/v1/conversations", "/api/v1/ai/requests",
                                                "/api/v1/ai/requests/{id}/cancel")
                                                .filters(f -> f.removeRequestHeader("Authorization").tokenRelay()
                                                                .removeRequestHeader("Cookie"))
                                                .uri(machineUri))
                                .build();
        }
}
