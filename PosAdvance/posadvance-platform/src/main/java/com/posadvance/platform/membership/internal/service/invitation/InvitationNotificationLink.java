package com.posadvance.platform.membership.internal.service.invitation;

import java.net.URI;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.posadvance.platform.membership.api.invitation.InvitationTokens;

@Component
class InvitationNotificationLink {
    private final InvitationTokens tokens;
    private final String webUrl;

    InvitationNotificationLink(InvitationTokens tokens, @Value("${staff.invitation.web-url:}") String webUrl) {
        this.tokens = tokens;
        this.webUrl = webUrl;
    }

    String create(String route, String id, String generation, String tokenHash) {
        if (webUrl == null || webUrl.isBlank() || id == null || generation == null) throw invalid();
        URI origin;
        try {
            origin = URI.create(webUrl);
            java.util.UUID.fromString(id);
        } catch (IllegalArgumentException ex) {
            throw invalid();
        }
        boolean local = "http".equals(origin.getScheme()) && Set.of("localhost", "127.0.0.1").contains(origin.getHost());
        if (origin.getHost() == null || origin.getUserInfo() != null || origin.getQuery() != null
                || origin.getFragment() != null || !("https".equals(origin.getScheme()) || local)) throw invalid();
        String token = tokens.deliveryToken(id, generation);
        if (!tokens.matches(token, tokenHash)) throw invalid();
        return webUrl.replaceAll("/+$", "") + "/" + route + "/" + id + "#token=" + token;
    }

    private IllegalStateException invalid() {
        return new IllegalStateException("INVITATION_LINK_CONFIGURATION_INVALID");
    }
}
