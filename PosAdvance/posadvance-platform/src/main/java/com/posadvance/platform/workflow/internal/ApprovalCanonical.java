package com.posadvance.platform.workflow.internal;

import com.fasterxml.jackson.databind.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import java.util.*;

@Component
@RequiredArgsConstructor
class ApprovalCanonical {
    private final ObjectMapper mapper;

    String args(Object[] args) {
        List<Object> list = new ArrayList<>();
        for (var a : args)
            list.add(normalize(mapper.valueToTree(a), null));
        return json(list);
    }

    String json(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (java.io.IOException ex) {
            throw new IllegalArgumentException("INVALID_APPROVAL_PAYLOAD", ex);
        }
    }

    private Object normalize(JsonNode n, String field) {
        if (n.isObject()) {
            Map<String, Object> m = new TreeMap<>();
            n.fields().forEachRemaining(e -> m.put(e.getKey(), normalize(e.getValue(), e.getKey())));
            return m;
        }
        if (n.isArray()) {
            List<Object> a = new ArrayList<>();
            n.forEach(v -> a.add(normalize(v, null)));
            if (Set.of("roleIds", "storeIds", "permissionCodes").contains(field == null ? "" : field))
                a.sort(Comparator.comparing(this::json));
            return a;
        }
        return mapper.convertValue(n, Object.class);
    }

    static String hash(String input) {
        try {
            return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(input.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
