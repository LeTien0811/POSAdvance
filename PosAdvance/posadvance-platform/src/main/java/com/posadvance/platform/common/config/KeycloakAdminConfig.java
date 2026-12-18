package com.posadvance.platform.common.config;

import java.util.concurrent.TimeUnit;

import org.jboss.resteasy.client.jaxrs.ResteasyClient;
import org.jboss.resteasy.client.jaxrs.ResteasyClientBuilder;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.KeycloakBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import jakarta.ws.rs.client.ClientBuilder;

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
        // Timeout hữu hạn (MB-02): một request treo không khóa poller vô hạn.
        ResteasyClient httpClient = ((ResteasyClientBuilder) ClientBuilder.newBuilder())
                .connectTimeout(5, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .build();
        return KeycloakBuilder.builder()
                .serverUrl(serverUrl)
                .realm(adminRealm)
                .clientId(clientID)
                .clientSecret(clientSecret)
                .grantType("client_credentials")
                .resteasyClient(httpClient)
                .build();
    }
}
