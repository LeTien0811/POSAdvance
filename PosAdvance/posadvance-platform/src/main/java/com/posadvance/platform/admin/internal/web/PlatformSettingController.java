package com.posadvance.platform.admin.internal.web;

import com.posadvance.platform.admin.api.AdminContracts.*;
import com.posadvance.platform.admin.internal.application.*;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
@RequestMapping("/api/v1/admin/platform/settings")
public class PlatformSettingController {
    private final SystemAccessGuard guard;
    private final PlatformSettingService settings;

    public PlatformSettingController(SystemAccessGuard guard, PlatformSettingService settings) {
        this.guard = guard;
        this.settings = settings;
    }

    @GetMapping
    public List<SettingView> list(@RequestHeader("X-Admin-Scope") String s,
            @RequestHeader("X-System-Membership-Id") UUID m) {
        guard.require(s, m, "PLATFORM_CONFIG_MANAGE", "PLATFORM_SETTING", null);
        return settings.list();
    }

    @PutMapping("/{key}")
    public SettingView change(@RequestHeader("X-Admin-Scope") String s, @RequestHeader("X-System-Membership-Id") UUID m,
            @PathVariable String key, @RequestBody ChangeSetting input) {
        var actor = guard.require(s, m, "PLATFORM_CONFIG_MANAGE", "PLATFORM_SETTING", key);
        return settings.change(key, input, actor);
    }
}
