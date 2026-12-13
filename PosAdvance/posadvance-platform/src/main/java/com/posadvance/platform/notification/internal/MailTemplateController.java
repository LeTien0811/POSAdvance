package com.posadvance.platform.notification.internal;
import com.posadvance.platform.notification.api.MailContracts.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.*;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.notification.api.MailPermissions;
@RestController @RequiredArgsConstructor @RequestMapping("/api/v1/notifications")
class MailTemplateController {
    private final MailTemplateService service;
    @RequirePermission(action=MailPermissions.DIRECTORY,resourceType="MAIL_TEMPLATE")
    @GetMapping("/layouts") public Set<String> layouts(@RequestParam(required=false) String storeId) {return service.layouts(storeId);}
    @RequirePermission(action=MailPermissions.DIRECTORY,resourceType="MAIL_TEMPLATE")
    @GetMapping("/templates/library") public List<VersionView> library(@RequestParam(required=false) String storeId) {return service.library(storeId);}
    @RequirePermission(action=MailPermissions.DIRECTORY,resourceType="MAIL_TEMPLATE")
    @GetMapping("/templates") public List<TemplateView> list(@RequestParam(required=false) String storeId) {return service.list(storeId);}
    @RequirePermission(action=MailPermissions.MANAGEMENT,resourceType="MAIL_TEMPLATE")
    @PostMapping("/templates/clone") @ResponseStatus(org.springframework.http.HttpStatus.CREATED) public TemplateView cloneTemplate(@Valid @RequestBody Clone r) {return service.cloneTemplate(r);}
    @RequirePermission(action=MailPermissions.MANAGEMENT,resourceType="MAIL_TEMPLATE")
    @PostMapping("/templates/{id}/drafts") public VersionView draft(@PathVariable String id,@Valid @RequestBody NewDraft r) {return service.newDraft(id,r);}
    @RequirePermission(action=MailPermissions.MANAGEMENT,resourceType="MAIL_TEMPLATE")
    @PostMapping("/templates/preview") public Rendered preview(@RequestParam(required=false) String storeId,@Valid @RequestBody Preview r) {return service.preview(storeId,r);}
    @RequirePermission(action=MailPermissions.PUBLICATION,resourceType="MAIL_TEMPLATE")
    @PostMapping("/templates/{id}/publish") public TemplateView publish(@PathVariable String id,@Valid @RequestBody Publish r) {return service.publish(id,r);}
    @RequirePermission(action=MailPermissions.PUBLICATION,resourceType="MAIL_TEMPLATE")
    @PostMapping("/templates/{id}/retire") public TemplateView retire(@PathVariable String id,@RequestParam Long expectedVersion) {return service.retire(id,expectedVersion);}
    @RequirePermission(action=MailPermissions.DIRECTORY,resourceType="MAIL_TEMPLATE")
    @GetMapping("/templates/{id}/versions") public List<VersionView> history(@PathVariable String id) {return service.history(id);}
    @RequirePermission(action=MailPermissions.DIRECTORY,resourceType="MAIL_TEMPLATE")
    @GetMapping("/templates/{id}/audit") public List<Map<String,Object>> audit(@PathVariable String id) {return service.audit(id);}
}
