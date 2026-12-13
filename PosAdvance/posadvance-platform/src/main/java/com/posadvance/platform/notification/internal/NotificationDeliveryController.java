package com.posadvance.platform.notification.internal;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
@RestController @RequiredArgsConstructor @RequestMapping("/api/v1/notifications/deliveries")
class NotificationDeliveryController {
    private final NotificationDeliveryManagement service;
    @GetMapping("/{id}") public Map<String,Object> status(@PathVariable String id){return service.status(id);}
    @PostMapping("/{id}/retry") public void retry(@PathVariable String id,@RequestParam long version){service.retry(id,version);}
    @PostMapping("/{id}/observations") public void observe(@PathVariable String id,@RequestParam long version,@RequestParam String evidenceReference){service.recordObservation(id,version,evidenceReference);}
}
