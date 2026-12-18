package com.posadvance.platform.IdentityProvisioning.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.IdentityProvisioning.dto.NativeIdentitySourceContracts.*;

import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Value;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;

/**
 * No redirects or cookie authentication. Calls occur outside local JPA
 * transactions.
 */
@Component
public class NativeIdentitySourceClient {
    private final ObjectMapper mapper;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    @Value("${identity.source.core-url:}")
    private String base;
    @Value("${identity.source.token-url:}")
    private String tokenUrl;
    @Value("${identity.source.client-id:}")
    private String clientId;
    @Value("${identity.source.client-secret:}")
    private String secret;
    @Value("${identity.source.loopback-http:false}")
    private boolean loopbackHttp;

    public NativeIdentitySourceClient(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    public Lease claim(String user) {
        return exchange("/claim", new Claim(user), Lease.class);
    }

    public Result dispatch(Attempt input) {
        return exchange("/dispatch", input, Result.class);
    }

    public Result complete(Completion input) {
        return exchange("/complete", input, Result.class);
    }

    public Result unknown(Attempt input) {
        return exchange("/unknown", input, Result.class);
    }

    public Snapshot state(String user) {
        UUID.fromString(user);
        return exchange("/state/" + user, null, Snapshot.class);
    }

    public List<Snapshot> candidates() {
        return java.util.Arrays.asList(exchange("/candidates?size=25", null, Snapshot[].class));
    }

    private URI trusted(String value) {
        var u = URI.create(value);
        if (u.getHost() == null || u.getUserInfo() != null || u.getFragment() != null
                || (!"https".equals(u.getScheme()) && !(loopbackHttp && "http".equals(u.getScheme())
                        && Set.of("127.0.0.1", "localhost", "::1").contains(u.getHost()))))
            throw new IllegalStateException("IDENTITY_SOURCE_ORIGIN_NOT_CONFIGURED");
        return u;
    }

    private String token() throws Exception {
        if (clientId.isBlank() || secret.isBlank())
            throw new IllegalStateException("IDENTITY_SOURCE_CLIENT_NOT_CONFIGURED");
        var body = "grant_type=client_credentials&scope=identity.store.reconcile&client_id=" + encode(clientId)
                + "&client_secret=" + encode(secret);
        var response = http.send(HttpRequest.newBuilder(trusted(tokenUrl)).timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200)
            throw new IllegalStateException("IDENTITY_SOURCE_TOKEN_FAILED");
        var node = mapper.readTree(response.body());
        if (!node.hasNonNull("access_token"))
            throw new IllegalStateException("IDENTITY_SOURCE_TOKEN_MISSING");
        return node.get("access_token").asText();
    }

    private <T> T exchange(String path, Object payload, Class<T> type) {
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalStateException("IDENTITY_NETWORK_INSIDE_TRANSACTION_FORBIDDEN");
        try {
            var request = HttpRequest
                    .newBuilder(trusted(base.replaceAll("/+$", "") + "/api/internal/identity/store" + path))
                    .timeout(Duration.ofSeconds(15)).header("Authorization", "Bearer " + token());
            if (payload == null)
                request.GET();
            else
                request.header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(payload)));
            var response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300)
                throw new IllegalStateException("IDENTITY_SOURCE_REJECTED");
            return mapper.readValue(response.body(), type);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("IDENTITY_SOURCE_INTERRUPTED");
        } catch (Exception ex) {
            throw new IllegalStateException("IDENTITY_SOURCE_UNAVAILABLE");
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
