package com.posadvance.platform.policy.internal.application;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.policy.api.enums.PolicyLifecycleStatus;
import com.posadvance.platform.policy.internal.persistence.entity.PolicyVersion;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** PM-07's single baseline/temporary selection algorithm, shared by management and LIVE reads. */
@Component
public class PolicyPublishedVersionSelector {
    public PolicyVersion select(UUID policyId, Instant at, List<PolicyVersion> published) {
        var active = published.stream().filter(v -> policyId.equals(v.getPolicyId())
                && v.getStatus() == PolicyLifecycleStatus.PUBLISHED && v.getEffectiveFrom() != null
                && !at.isBefore(v.getEffectiveFrom())
                && (v.getEffectiveTo() == null || at.isBefore(v.getEffectiveTo()))).toList();
        var temporary = active.stream().filter(v -> v.getEffectiveTo() != null).toList();
        if (temporary.size() > 1) {
            throw new BusinessException("AMBIGUOUS_EFFECTIVE_VERSION: overlapping temporary versions", HttpStatus.CONFLICT);
        }
        if (temporary.size() == 1) return temporary.get(0);
        var baseline = active.stream().filter(v -> v.getEffectiveTo() == null).toList();
        if (baseline.size() > 1) {
            throw new BusinessException("AMBIGUOUS_EFFECTIVE_VERSION: multiple effective baselines", HttpStatus.CONFLICT);
        }
        if (baseline.size() == 1) return baseline.get(0);
        throw new BusinessException("EFFECTIVE_VERSION_NOT_FOUND", HttpStatus.NOT_FOUND);
    }
}
