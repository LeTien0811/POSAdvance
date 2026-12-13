package com.posadvance.platform.workflow.internal;

import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.context.request.*;
import org.springframework.http.HttpStatus;
import java.util.*;

/** Transport identity only; never a substitute for source-owner authorization at apply. */
@Component
public class WorkflowMachineGuard {
    @Value("${workflow.bridge.issuer:}") private String issuer;
    @Value("${workflow.bridge.audience:}") private String audience;
    @Value("${workflow.bridge.client-id:}") private String clientId;
    @Value("${workflow.bridge.subject:}") private String subject;
    public void require() {
        com.posadvance.platform.common.security.TrustedMachineCaller.require(issuer,audience,clientId,subject,"workflow.bridge","WORKFLOW_BRIDGE_IDENTITY_REQUIRED");
    }
}
