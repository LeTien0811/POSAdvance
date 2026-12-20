package com.example.GateWayFintech.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;

/** Optional System Portal QA route. Django still enforces actor, source and revision scope. */
@Configuration
@ConditionalOnProperty(name = "app.machine.legal-qa.enabled", havingValue = "true")
public class MachineLegalQaRoutesConfig {
    @Bean
    public RouteLocator machineLegalQaRoutes(RouteLocatorBuilder builder,
            @Value("${gateway.machine-uri:}") String machineUri) {
        if (machineUri == null || machineUri.isBlank()) {
            throw new IllegalStateException("Missing gateway.machine-uri for legal QA route");
        }
        return builder.routes()
                .route("machine-legal-qa-question", r -> r.order(-51).method(HttpMethod.POST).and()
                        .path("/api/v1/legal-documents/{documentId}/revisions/{revisionId}/test-question")
                        .filters(f -> f.removeRequestHeader("Authorization").tokenRelay()
                                .removeRequestHeader("Cookie"))
                        .uri(machineUri))
                .build();
    }
}
