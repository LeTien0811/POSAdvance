package com.posadvance.platform.notification.internal;
import com.posadvance.platform.notification.api.*;
import com.posadvance.platform.common.security.RequirePermission;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
@RestController @RequiredArgsConstructor @RequestMapping("/api/v1/notifications/deliveries/invitations")
class MailDeliveryController {
    private final MailDeliveryApi service;
    @GetMapping("/{id}") @RequirePermission(action=MailPermissions.DELIVERY,resourceType="MAIL_DELIVERY")
    public Map<String,Object> status(@PathVariable String id){return service.invitationStatus(id);}
    @PostMapping("/{id}/retry") @RequirePermission(action=MailPermissions.DELIVERY,resourceType="MAIL_DELIVERY")
    public Map<String,Object> retry(@PathVariable String id,@RequestParam Long expectedVersion){return service.retryInvitation(id,expectedVersion);}
}
