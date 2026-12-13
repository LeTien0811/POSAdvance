package com.posadvance.platform.policy.internal.application;

import com.posadvance.platform.policy.internal.persistence.entity.PolicyDefinition;
import com.posadvance.platform.policy.internal.persistence.entity.PolicyVersion;
import com.posadvance.platform.policy.internal.persistence.entity.PolicyVersionParameterEntity;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/**
 * Tính toán mã hash ổn định (canonical SHA-256) cho nội dung của PolicyVersion.
 * Tuyệt đối không hash theo thứ tự ngẫu nhiên hoặc các timestamp vòng đời có thể thay đổi.
 */
@Component
public class PolicySnapshotHasher {

    public String sha256(PolicyDefinition d, PolicyVersion v, Collection<PolicyVersionParameterEntity> rows) {
        StringBuilder b = new StringBuilder("POLICY_SNAPSHOT_V2\n");
        add(b, d.getId());
        add(b, d.getPolicyCode());
        add(b, d.getRuleTypeCode());
        add(b, d.getPolicyKind());
        add(b, d.getMergeStrategy());
        add(b, d.isMandatory());
        add(b, d.getOwnerScope());
        add(b, d.getOwnerId());

        add(b, v.getPolicyId());
        add(b, v.getId());
        add(b, v.getVersionNo());
        add(b, v.getParameterSchemaVersion());
        add(b, v.getFormulaCode());
        add(b, v.getFormulaVersion());
        add(b, v.getEffectiveFrom());
        add(b, v.getEffectiveTo());
        add(b, v.getSourceReference());

        rows.stream()
                .sorted(Comparator.comparing(PolicyVersionParameterEntity::getParameterKey))
                .forEach(p -> {
                    add(b, p.getParameterKey());
                    if (p.getValueDecimal() != null) {
                        add(b, "DECIMAL");
                        add(b, p.getValueDecimal().stripTrailingZeros().toPlainString());
                    } else if (p.getValueBoolean() != null) {
                        add(b, "BOOLEAN");
                        add(b, p.getValueBoolean());
                    } else {
                        add(b, "TEXT");
                        add(b, p.getValueText());
                    }
                    add(b, p.getValueUnit());
                });

        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(b.toString().getBytes(StandardCharsets.UTF_8));
            return "sha256:" + HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Không tìm thấy thuật toán băm SHA-256", ex);
        }
    }

    private static void add(StringBuilder b, Object v) {
        String s = v == null ? "" : v.toString();
        b.append(s.length()).append(':').append(s).append('\n');
    }
}
