package com.posadvance.platform.policy.internal.runtime;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import java.util.concurrent.TimeUnit;

/** Best-effort operational telemetry; never part of calculation, hashes or business commit evidence. */
@Component
@RequiredArgsConstructor
@Slf4j
public class PolicyRuntimeTelemetry {
    private final ObjectProvider<MeterRegistry> registries;

    public void completed(String stage, long started, String outcome) {
        try {
            var registry = registries.getIfAvailable();
            if (registry == null) return;
            Timer.builder("policy.runtime.latency").tag("stage", stage).tag("outcome", outcome).register(registry)
                    .record(Math.max(0L, System.nanoTime() - started), TimeUnit.NANOSECONDS);
            registry.counter("policy.runtime.calls", "stage", stage, "outcome", outcome).increment();
            if ("resolver".equals(stage)) registry.counter("policy.runtime.cache.requests", "kind", "resolution", "outcome", "bypass").increment();
            if ("parameter_load".equals(stage)) registry.counter("policy.runtime.cache.requests", "kind", "parameter_set", "outcome", "bypass").increment();
        } catch (RuntimeException ignored) { /* Instrumentation failure must not change a business outcome. */ }
    }

    public void diagnostic(String code) {
        String category = code == null ? "other" : code.contains("MISSING_REQUIRED") ? "missing_required"
                : code.contains("CONFLICT") || code.contains("AMBIGUOUS") ? "conflict"
                : code.contains("FORMULA") ? "formula_not_ready"
                : code.contains("CONTENT_HASH") ? "content_integrity"
                : code.contains("PARAMETER") || code.contains("SCHEMA") ? "invalid_parameters" : "other";
        try {
            var registry = registries.getIfAvailable();
            if (registry != null) registry.counter("policy.runtime.diagnostics", "category", category).increment();
        } catch (RuntimeException ignored) { /* No raw code, tenant or request tags. */ }
    }

    public String correlationId() {
        try {
            for (String key : new String[]{"correlationId", "traceId", "policyCorrelationId"}) {
                String value = MDC.get(key);
                if (value != null && (value.matches("[a-fA-F0-9]{16,32}")
                        || value.matches("[a-fA-F0-9]{8}-[a-fA-F0-9]{4}-[a-fA-F0-9]{4}-[a-fA-F0-9]{4}-[a-fA-F0-9]{12}"))) return value;
            }
        } catch (RuntimeException ignored) { /* Correlation is optional, never request authority. */ }
        return null;
    }

    /** Local correlation when no safe upstream trace exists; restored on every return/exception path. */
    public CorrelationScope openCorrelation() {
        try {
            if (correlationId() != null) return new CorrelationScope(null, false);
            String previous = MDC.get("policyCorrelationId");
            MDC.put("policyCorrelationId", java.util.UUID.randomUUID().toString());
            return new CorrelationScope(previous, true);
        } catch (RuntimeException ignored) { return new CorrelationScope(null, false); }
    }

    public static final class CorrelationScope implements AutoCloseable {
        private final String previous;
        private final boolean owned;
        private boolean closed;
        private CorrelationScope(String previous, boolean owned) { this.previous = previous; this.owned = owned; }
        @Override
        public void close() {
            if (!owned || closed) return;
            closed = true;
            try {
                if (previous == null) MDC.remove("policyCorrelationId");
                else MDC.put("policyCorrelationId", previous);
            } catch (RuntimeException ignored) { /* Telemetry cannot change evaluation or commit semantics. */ }
        }
    }

    public void runtimeFailure() {
        try { log.warn("Policy runtime failed closed; correlationId={}", correlationId()); }
        catch (RuntimeException ignored) { /* Logging must not turn UNRESOLVED into an exception or ALLOW. */ }
    }
}
