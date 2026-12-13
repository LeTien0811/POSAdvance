package com.posadvance.platform.admin.internal.application;

import com.posadvance.platform.admin.api.AdminContracts.*;
import com.posadvance.platform.admin.internal.persistence.entity.PlatformSettingEntity;
import com.posadvance.platform.admin.internal.persistence.repository.PlatformSettingRepository;
import com.posadvance.platform.admin.internal.web.ApiProblem;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.*;

@Service
public class PlatformSettingService {
    private final PlatformSettingRepository repository;private final AdminAuditWriter audit;
    public PlatformSettingService(PlatformSettingRepository repository,AdminAuditWriter audit){this.repository=repository;this.audit=audit;}
    @Transactional(readOnly=true)
    public List<SettingView> list(){return repository.findAll().stream().map(this::view).toList();}
    private SettingView view(PlatformSettingEntity e){return new SettingView(e.getKey(),e.getType(),e.getValue(),e.getRevision());}
    @Transactional
    public SettingView change(String key,ChangeSetting input,SystemAccessGuard.SystemActor actor){
        if(input==null||input.value()==null||input.reason()==null||input.reason().isBlank())throw ApiProblem.bad("value and reason required");
        PlatformSettingEntity setting=repository.findById(key).orElseThrow(()->ApiProblem.notFound("Setting not registered"));
        if(setting.getRevision()!=input.expectedRevision())throw ApiProblem.conflict("Stale setting revision");
        String normalized=normalize(key,input.value());
        if(!setting.getValue().equals(normalized)) {
            setting.setValue(normalized);setting.setUpdatedAt(Instant.now());setting.setUpdatedBy(actor.keycloakUserId());
            repository.flush();
            audit.record(actor,"PLATFORM_SETTING_CHANGED","PLATFORM_SETTING",key,input.reason().trim());
        }
        return view(setting);
    }
    private String normalize(String key,String value) {
        return switch(key) {
            case "MERCHANT_SIGNUP_ENABLED" -> {
                if(!Set.of("true","false").contains(value))throw ApiProblem.bad("Expected true/false");
                yield value;
            }
            case "SUPPORT_ACCESS_MAX_MINUTES" -> {
                try { int n=Integer.parseInt(value); if(n<5||n>240)throw ApiProblem.bad("Allowed 5..240 minutes"); yield Integer.toString(n); }
                catch(NumberFormatException e){throw ApiProblem.bad("Invalid integer");}
            }
            case "MAINTENANCE_BANNER" -> {
                String clean=value.trim();if(clean.length()>300)throw ApiProblem.bad("Maximum 300 characters");yield clean;
            }
            default -> throw ApiProblem.bad("Unknown setting; arbitrary configuration keys are prohibited");
        };
    }
}
