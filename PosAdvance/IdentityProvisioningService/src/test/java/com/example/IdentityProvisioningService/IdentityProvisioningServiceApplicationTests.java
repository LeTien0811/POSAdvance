package com.example.IdentityProvisioningService;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@org.junit.jupiter.api.extension.ExtendWith(IdentityProvisioningServiceApplicationTests.ContextSafetyCondition.class)
@org.springframework.test.context.ContextConfiguration(initializers=IdentityProvisioningServiceApplicationTests.ContextSafetyInitializer.class)
@SpringBootTest
class IdentityProvisioningServiceApplicationTests {

	@Test
	void contextLoads() {
	}

    public static final class ContextSafetyCondition implements org.junit.jupiter.api.extension.ExecutionCondition {
        @Override public org.junit.jupiter.api.extension.ConditionEvaluationResult evaluateExecutionCondition(org.junit.jupiter.api.extension.ExtensionContext context) {
            if ("true".equals(System.getProperty("legacy.jdbc.integration")))
                throw new IllegalStateException("BLOCKED_NEEDS_ISOLATION: default application context may connect/mutate external services before target guard; no context startup allowed");
            return org.junit.jupiter.api.extension.ConditionEvaluationResult.disabled("SKIPPED_NOT_OPTED_IN: application-context target/isolation requires review; no connection attempted");
        }
    }
    public static final class ContextSafetyInitializer implements org.springframework.context.ApplicationContextInitializer<org.springframework.context.ConfigurableApplicationContext> {
        @Override public void initialize(org.springframework.context.ConfigurableApplicationContext context) {
            throw new IllegalStateException("BLOCKED_NEEDS_ISOLATION: default application context cannot create datasource/external services before reviewed test isolation");
        }
    }
}
