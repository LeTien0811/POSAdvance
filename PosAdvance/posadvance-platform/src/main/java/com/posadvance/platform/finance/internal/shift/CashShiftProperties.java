package com.posadvance.platform.finance.internal.shift;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Enable only after reviewed V5.18 rollout and explicit business-boundary
 * decisions.
 */
@Component
@ConfigurationProperties(prefix = "posadvance.cash-shift")
@Getter
@Setter
public class CashShiftProperties {
    private boolean enabled = true;
}
