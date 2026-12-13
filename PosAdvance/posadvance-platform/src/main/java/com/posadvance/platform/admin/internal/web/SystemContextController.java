package com.posadvance.platform.admin.internal.web;

import com.posadvance.platform.admin.api.AdminContracts.*;
import com.posadvance.platform.admin.internal.application.AdminContextService;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin")
public class SystemContextController {
     private final AdminContextService contexts;

     public SystemContextController(AdminContextService contexts) {
          this.contexts = contexts;
     }

     @GetMapping("/context")
     public CurrentContext current(
               @RequestHeader("X-Admin-Scope") String scope, @RequestHeader("X-System-Membership-Id") UUID id) {
          return contexts.current(scope, id);
     }

     @GetMapping("/available-contexts")
     public AvailableContexts available() {
          return contexts.available();
     }

     /**
      * Validates a user-selected SYSTEM context; does not grant permission or create
      * a server session.
      */
     @PostMapping("/context/validate-system")
     public Context validate(
               @RequestHeader("X-Admin-Scope") String scope, @RequestHeader("X-System-Membership-Id") UUID id) {
          return contexts.validateSelectedSystem(scope, id);
     }
}
