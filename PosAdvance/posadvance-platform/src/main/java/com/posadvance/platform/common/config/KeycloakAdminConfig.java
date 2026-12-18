package com.posadvance.platform.common.config;

import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.KeycloakBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class KeycloakAdminConfig {
    @Value("${keycloak.auth-server-url}")
    private String serverUrl;

    @Value("${keycloak.realm}")
    private String adminRealm;

    @Value("${keycloak.client-id}")
    private String clientID;

    @Value("${keycloak.client-secret}")
    private String clientSecret;

    @org.springframework.context.annotation.Primary
    @Bean
    public Keycloak keycloakAdminClient() {
        return KeycloakBuilder.builder()
                .serverUrl(serverUrl)
                .realm(adminRealm)
                .clientId(clientID)
                .clientSecret(clientSecret)
                .grantType("client_credentials")
                .build();
    }
}
