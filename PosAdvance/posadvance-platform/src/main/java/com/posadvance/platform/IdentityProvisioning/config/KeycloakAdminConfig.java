package com.posadvance.platform.IdentityProvisioning.config;

import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.KeycloakBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration("identityKeycloakConfiguration")
public class KeycloakAdminConfig {
    @Value("${keycloak.auth-server-url}")
    private String serverUrl;

    @Value("${keycloak.realm}")
    private String adminRealm;

    @Value("${identity.keycloak.client-id}")
    private String clientID;

    @Value("${identity.keycloak.client-secret}")
    private String clientSecret;

    @Bean
    public Keycloak identityKeycloakClient() {
        return KeycloakBuilder.builder()
                .serverUrl(serverUrl)
                .realm(adminRealm)
                .clientId(clientID)
                .clientSecret(clientSecret)
                .grantType("client_credentials")
                .build();
    }
}
