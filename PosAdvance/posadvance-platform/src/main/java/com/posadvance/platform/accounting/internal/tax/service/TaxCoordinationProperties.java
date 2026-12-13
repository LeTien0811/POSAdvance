package com.posadvance.platform.accounting.internal.tax.service;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component @Getter @Setter
@ConfigurationProperties(prefix="posadvance.tax.coordination")
public class TaxCoordinationProperties {
    private int lockTimeoutMs=2000;
    private int transactionTimeoutSeconds=5;
    private int operationDeadlineMs=8000;
    private int maxRetries=1;
    private int backoffMinMs=50;
    private int backoffMaxMs=150;
    public void validate() {
        if (lockTimeoutMs<1 || transactionTimeoutSeconds<1 || operationDeadlineMs<lockTimeoutMs ||
                maxRetries<0 || maxRetries>1 || backoffMinMs<0 || backoffMaxMs<backoffMinMs ||
                lockTimeoutMs>transactionTimeoutSeconds*1000L) throw new IllegalStateException("Invalid Tax coordination limits");
    }
}
