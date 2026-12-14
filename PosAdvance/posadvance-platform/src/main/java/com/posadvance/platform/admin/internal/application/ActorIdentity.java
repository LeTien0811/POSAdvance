package com.posadvance.platform.admin.internal.application;

import com.posadvance.platform.admin.internal.web.ApiProblem;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

@Component
public class ActorIdentity {
    public String userId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (!(auth instanceof JwtAuthenticationToken jwt) || !auth.isAuthenticated()) throw ApiProblem.unauthenticated();
        String sub = jwt.getToken().getSubject();
        if (sub == null || sub.isBlank()) throw ApiProblem.unauthenticated();
        return sub;
    }
}
