package com.posadvance.platform.admin.internal.application;

import com.posadvance.platform.admin.internal.persistence.repository.PlatformSettingRepository;
import org.springframework.stereotype.Service;

@Service
public class SupportPolicyService {
    private final PlatformSettingRepository settings;
    public SupportPolicyService(PlatformSettingRepository settings){this.settings=settings;}
    public int maxMinutes(){
        return settings.findById("SUPPORT_ACCESS_MAX_MINUTES")
             .map(x->Integer.parseInt(x.getValue())).orElse(60);
    }
}
