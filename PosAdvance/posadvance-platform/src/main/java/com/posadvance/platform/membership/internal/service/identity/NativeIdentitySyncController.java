package com.posadvance.platform.membership.internal.service.identity;

import com.posadvance.platform.common.security.TrustedMachineCaller;
import com.posadvance.platform.membership.api.identity.NativeIdentitySyncContracts.*;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/internal/identity/store")
@RequiredArgsConstructor
class NativeIdentitySyncController {
    private final NativeIdentityCoordinator coordinator;
    @Value("${identity.bridge.issuer:}")
    private String issuer;
    @Value("${identity.bridge.audience:}")
    private String audience;
    @Value("${identity.bridge.client-id:}")
    private String client;
    @Value("${identity.bridge.subject:}")
    private String subject;

    @ModelAttribute
    public void disableCaching(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
    }

    private void requireMachine() {
        TrustedMachineCaller.require(issuer, audience, client, subject, "identity.store.reconcile",
                "IDENTITY_MACHINE_AUTHORITY_REQUIRED");
    }

    @PostMapping("/claim")
    public Lease claim(@Valid @RequestBody Claim command) {
        requireMachine();
        return coordinator.claim(command.keycloakUserId());
    }

    @PostMapping("/dispatch")
    public Result dispatch(@Valid @RequestBody Attempt command) {
        requireMachine();
        return coordinator.dispatch(command);
    }

    @PostMapping("/complete")
    public Result complete(@Valid @RequestBody Completion command) {
        requireMachine();
        return coordinator.complete(command);
    }

    @PostMapping("/unknown")
    public Result unknown(@Valid @RequestBody Attempt command) {
        requireMachine();
        return coordinator.unknown(command);
    }

    @GetMapping("/candidates")
    public List<Snapshot> candidates(@RequestParam(defaultValue = "25") int size) {
        requireMachine();
        return coordinator.due(size);
    }

    @GetMapping("/state/{user}")
    public Snapshot state(@PathVariable String user) {
        requireMachine();
        return coordinator.snapshot(user);
    }
}
