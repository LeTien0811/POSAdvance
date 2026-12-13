package com.posadvance.platform.accounting.internal.tax.service;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import java.util.HashSet;
import java.util.Set;

/** Rollout prerequisites only. Setting enabled is not legal approval and cannot activate tax execution. */
@Component
@Getter
@Setter
@ConfigurationProperties(prefix = "posadvance.tax.checkout")
public class TaxCheckoutProperties {
    private boolean enabled = false;
    private Set<String> merchantAllowlist = new HashSet<>();
}
