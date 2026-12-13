package com.posadvance.platform.policy.internal.trace;

import org.springframework.stereotype.Component;
import com.posadvance.platform.policy.api.dto.PolicyAuditChangeSummary;
import java.util.*;

/** Never returns raw audit JSON or runtime text facts. Free-text masking is defense in depth. */
@Component
public class PolicyTracePrivacy {
    private static final Set<String> FIELDS = Set.of("policyId", "versionId", "assignmentId", "merchantId", "ownerScope", "ownerId",
            "revision", "status", "bindingMode", "pinnedVersionId", "effectiveFrom", "effectiveTo", "targetScope", "targetStoreId",
            "revokedBy", "revokedAt", "contentHash", "computedContentHash", "storedContentHash", "actorMembershipId", "actorReferenceType",
            "sourceReferenceId", "verificationStatus", "domainOwner", "registrationAuthorityEvidenceHash");

    public com.posadvance.platform.policy.api.dto.RegulatoryProvenanceModels.SourceAuditDetails sourceProvenance(Map<String, Object> input) {
        if (input == null) return null;
        try {
            UUID id = UUID.fromString(Objects.toString(input.get("sourceReferenceId"), ""));
            String status = Objects.toString(input.get("verificationStatus"), "");
            String domain = Objects.toString(input.get("domainOwner"), "");
            if (!Set.of("UNVERIFIED", "VERIFIED").contains(status) || !domain.matches("[A-Z_]{1,64}")) return null;
            return new com.posadvance.platform.policy.api.dto.RegulatoryProvenanceModels.SourceAuditDetails(id, status, domain);
        } catch (IllegalArgumentException ex) { return null; }
    }

    public String redact(String value) {
        if (value == null) return null;
        String masked = value.replaceAll("(?i)(password|secret|token|authorization|cookie|credential|api[-_]?key)\\s*[:=]\\s*\\S+", "$1=[REDACTED]")
                .replaceAll("eyJ[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+", "[TOKEN]")
                .replaceAll("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}", "[EMAIL]")
                .replaceAll("(?<![A-Za-z0-9])\\+?\\d[\\d .-]{8,}\\d(?![A-Za-z0-9])", "[NUMBER]");
        return masked.length() <= 1000 ? masked : masked.substring(0, 1000) + "[TRUNCATED]";
    }

    public Map<String, Object> metadata(Map<String, Object> input) {
        Map<String, Object> safe = new LinkedHashMap<>();
        if (input == null) return safe;
        input.forEach((key, value) -> {
            if (FIELDS.contains(key) && (value == null || value instanceof Number || value instanceof UUID
                    || value instanceof Enum<?> || value instanceof java.time.Instant || value instanceof Boolean)) safe.put(key, value);
            else if (FIELDS.contains(key) && value instanceof String text && text.length() <= 128) {
                if (Set.of("effectiveFrom", "effectiveTo", "revokedAt").contains(key)) {
                    var parsed = instant(text);
                    if (parsed != null) safe.put(key, parsed.toString());
                } else if (key.endsWith("Id") || "revokedBy".equals(key)) {
                    try { safe.put(key, UUID.fromString(text)); }
                    catch (IllegalArgumentException ex) { safe.put(key, null); }
                } else if (key.endsWith("Hash")) {
                    if (text.matches("sha256:[a-f0-9]{64}")) safe.put(key, text);
                } else {
                    safe.put(key, redact(text));
                }
            }
        });
        // PM-02 maps changed parameter keys to values. Preserve keys only, never copy TEXT/value payloads.
        List<String> changed = input.entrySet().stream().filter(e -> e.getValue() instanceof Map<?, ?>)
                .map(Map.Entry::getKey).filter(k -> k.matches("[A-Za-z][A-Za-z0-9_]{0,127}")).sorted().toList();
        if (!changed.isEmpty()) safe.put("changedParameterKeys", changed);
        return safe;
    }

    public String hash(Map<String, Object> metadata, String field) {
        Object value = metadata == null ? null : metadata.get(field);
        return value instanceof String text && text.matches("sha256:[a-f0-9]{64}") ? text : null;
    }

    public PolicyAuditChangeSummary summary(Map<String, Object> metadata) {
        if (metadata == null) metadata = Map.of();
        String status = Objects.toString(metadata.get("status"), null);
        if (status != null && !Set.of("DRAFT", "PENDING_APPROVAL", "APPROVED", "REJECTED", "PUBLISHED", "RETIRED", "ENABLED", "DISABLED").contains(status)) status = null;
        String binding = Objects.toString(metadata.get("bindingMode"), null);
        if (binding != null && !Set.of("FOLLOW_PUBLISHED", "PINNED_VERSION").contains(binding)) binding = null;
        UUID pinned = null;
        try { if (metadata.get("pinnedVersionId") != null) pinned = UUID.fromString(metadata.get("pinnedVersionId").toString()); }
        catch (IllegalArgumentException ex) { pinned = null; }
        Object revision = metadata.get("revision");
        List<String> keys = metadata.get("changedParameterKeys") instanceof List<?> list ? list.stream()
                .filter(String.class::isInstance).map(String.class::cast)
                .filter(k -> k.matches("[A-Za-z][A-Za-z0-9_]{0,127}")).sorted().toList() : List.of();
        return new PolicyAuditChangeSummary(status, binding, pinned, instant(metadata.get("effectiveFrom")),
                instant(metadata.get("effectiveTo")), revision instanceof Number n ? n.longValue() : null,
                instant(metadata.get("revokedAt")), keys);
    }

    private java.time.Instant instant(Object value) {
        if (value == null) return null;
        try { return java.time.Instant.parse(value.toString()); }
        catch (java.time.format.DateTimeParseException ex) { return null; }
    }
}
